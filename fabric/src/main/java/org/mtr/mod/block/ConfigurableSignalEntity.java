package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.data.CbtcSignals;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalLightDisplay;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiConsumer;

public abstract class ConfigurableSignalEntity extends BlockSignalBase.BlockEntityBase {

	private final SignalAppearance.Layout layout;
	private final SignalProfiles[] profiles;
	private final SignalLightDisplay[] displays;
	private final SignalRouteSource[] routeSources;
	private final long[] junctionEditGenerations;
	@Nullable private Inspection frontInspection, backInspection;
	// Two bits per face: local Stop, one ahead, two ahead, clear.
	private int distances;
	private int redstoneDistances;
	// One bit per face. The idle Stop is a display override, never a redstone or reservation input.
	private int stopWithoutPath, trainPaths;
	private final CbtcSignals.Face frontFace = new CbtcSignals.Face();
	private final CbtcSignals.Face backFace = new CbtcSignals.Face();
	private int cbtcFaces;
	private int frontRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private int backRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private boolean samplePending;
	private int changedNodes;
	private static final String KEY_DISTANCES = "signal_distances";
	private static final String KEY_CBTC = "signal_cbtc";
	private static final String KEY_REDSTONE_DISTANCES = "signal_redstone_distances";
	private static final String KEY_ROUTE_COLORS = "signal_route_colors";
	private static final String KEY_STOP_WITHOUT_PATH = "signal_stop_without_path";
	private static final String KEY_TRAIN_PATHS = "signal_train_paths";

	protected ConfigurableSignalEntity(BlockEntityType<?> type, boolean doubleSided, SignalAppearance.Layout layout, BlockPos pos, BlockState state) {
		super(type, doubleSided, pos, state);
		this.layout = layout;
		displays = new SignalLightDisplay[doubleSided ? 2 : 1];
		profiles = new SignalProfiles[displays.length];
		routeSources = new SignalRouteSource[displays.length];
		junctionEditGenerations = new long[displays.length];
		for (int face = 0; face < profiles.length; face++) {
			profiles[face] = new SignalProfiles(layout.defaults);
			routeSources[face] = SignalRouteSource.LOCAL;
		}
	}

	public SignalProfiles getProfiles(boolean back) {
		return profiles[back ? 1 : 0];
	}

	/** Coalesce editors into the next normal sample. There is no subscription or extra simulator job. */
	public void inspectNextSample(boolean back, UUID editor, BiConsumer<Position, SignalNetwork.Trace> reply) {
		if (back) {
			if (backInspection == null) backInspection = new Inspection();
			backInspection.replies.put(editor, reply);
		} else {
			if (frontInspection == null) frontInspection = new Inspection();
			frontInspection.replies.put(editor, reply);
		}
	}

	private static final class Inspection {
		final SignalNetwork.Trace trace = new SignalNetwork.Trace();
		final Map<UUID, BiConsumer<Position, SignalNetwork.Trace>> replies = new HashMap<>();

		void send(@Nullable Position node) {
			replies.values().forEach(reply -> reply.accept(node, trace));
		}
	}

	@Nullable
	public BlockPos getRouteJunction(boolean back) {
		return getRouteSource(back).junction;
	}

	public SignalRouteSource getRouteSource(boolean back) {
		return routeSources[back ? 1 : 0];
	}

	public long beginRouteJunctionEdit(boolean back) {
		return ++junctionEditGenerations[back ? 1 : 0];
	}

	public boolean isCurrentRouteJunctionEdit(boolean back, long generation) {
		return junctionEditGenerations[back ? 1 : 0] == generation;
	}

	public void setRouteSource(boolean back, SignalRouteSource source) {
		if (source.equals(getRouteSource(back))) return;
		routeSources[back ? 1 : 0] = source;
		if (back) backRouteColor = SignalNetwork.NO_ROUTE_COLOR;
		else frontRouteColor = SignalNetwork.NO_ROUTE_COLOR;
		markDirty2();
	}

	public void setAppearance(boolean back, int routeColor, @Nullable SignalAppearance appearance) {
		getProfiles(back).set(routeColor, appearance);
		markDirty2();
	}

	public boolean getStopWithoutPath(boolean back) {
		return (stopWithoutPath & (back ? 2 : 1)) != 0;
	}

	public boolean isWaitingForPath(boolean back) {
		return (stopWithoutPath & ~trainPaths & (back ? 2 : 1)) != 0;
	}

	public void setData(boolean accept, boolean output, IntAVLTreeSet colors, boolean back, boolean stop) {
		final int bit = back ? 2 : 1;
		stopWithoutPath = stop ? stopWithoutPath | bit : stopWithoutPath & ~bit;
		if (!getSignalColors(back).equals(colors)) trainPaths &= ~bit;
		super.setData(accept, output, colors, back);
	}

	@Override
	protected void onNodeChanged(boolean back) {
		// Hold the edited face at Stop until the simulator has sampled the new local track.
		final int mask = back ? 12 : 3;
		changedNodes |= mask;
		distances &= ~mask;
		redstoneDistances &= ~mask;
		cbtcFaces &= ~mask;
		trainPaths &= ~(back ? 2 : 1);
		if (back) backRouteColor = SignalNetwork.NO_ROUTE_COLOR;
		else frontRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	}

	private SignalAppearance activeAppearance(int face) {
		return profiles[face].forDisplay(getRouteColor(face == 1), isWaitingForPath(face == 1));
	}

	/** A face first seen by this client starts at its current signal state. */
	public SignalLightDisplay getLightDisplay(boolean isBackSide) {
		final int face = isBackSide ? 1 : 0;
		if (displays[face] == null) {
			displays[face] = new SignalLightDisplay(activeAppearance(face), distanceForFace(face));
			displays[face].setCbtc(cbtcForFace(face));
		}
		return displays[face];
	}

	private CbtcSignals.Indication cbtcForFace(int face) {
		return CbtcSignals.Indication.decode(cbtcFaces >> (face * 2) & 3);
	}

	private int distanceForFace(int face) {
		return isWaitingForPath(face == 1) ? 0 : (distances >> (face * 2)) & 3;
	}

	public int getRouteColor(boolean isBackSide) {
		return isBackSide ? backRouteColor : frontRouteColor;
	}

	@Override
	public int getActualAspect(boolean occupied, boolean isBackSide) {
		final int face = isBackSide ? 1 : 0;
		return cbtcForFace(face) == CbtcSignals.Indication.STOP ? 1 : 1 + distanceForFace(face);
	}

	@Override
	public int getRedstoneAspect(int displayedAspect, boolean isBackSide) {
		return 1 + ((redstoneDistances >> (isBackSide ? 2 : 0)) & 3);
	}

	@Override
	public void markRemoved2() {
		final World world = getWorld2();
		final SignalNetwork network = world == null || world.isClient() ? null : Init.getSignalNetwork(world);
		if (network != null) network.run(() -> {
			network.cbtc.remove(frontFace);
			network.cbtc.remove(backFace);
		});
		super.markRemoved2();
	}

	@Override
	public void blockEntityTick() {
		final World world = getWorld2();
		if (world == null) return;
		if (world.isClient()) {
			for (int face = 0; face < displays.length; face++) {
				if (displays[face] != null) displays[face].tick(activeAppearance(face), distanceForFace(face));
			}
			return;
		}
		final int cbtc = packDistances(frontFace.indication().code, backFace.indication().code) & ~changedNodes;
		if (cbtcFaces != cbtc) {
			cbtcFaces = cbtc;
			markDirty2();
		}
		if (samplePending) return;
		final BlockPos pos = getPos2();
		if (changedNodes == 0 && (world.getTime() + Long.hashCode(pos.asLong())) % 10 != 0) return;
		final SignalNetwork network = Init.getSignalNetwork(world);
		final MinecraftServer server = world.getServer();
		if (network == null || server == null) return;

		final float angle = angle(world) + 90;
		final BlockPos frontOverride = getNodeOverride(false), backOverride = getNodeOverride(true);
		final Position front = node(world, false, angle);
		final Position back = isDoubleSided ? node(world, true, angle + 180) : null;
		final IntAVLTreeSet frontFilter = new IntAVLTreeSet(getSignalColors(false));
		final IntAVLTreeSet backFilter = new IntAVLTreeSet(getSignalColors(true));
		final boolean outputRedstone = getOutputRedstone();
		final SignalRouteSource frontLink = getRouteSource(false);
		final SignalRouteSource backLink = isDoubleSided ? getRouteSource(true) : SignalRouteSource.LOCAL;
		final SignalJunctions labels = frontLink.manual || backLink.manual ? SignalJunctions.get(ServerWorld.cast(world)) : null;
		final Map<Position, Integer> frontExits = exits(labels, frontLink);
		final Map<Position, Integer> backExits = exits(labels, backLink);
		final Inspection inspectFront = frontInspection, inspectBack = backInspection;
		frontInspection = backInspection = null;
		samplePending = true;
		network.run(() -> {
			SignalNetwork.FaceSample frontSample = SignalNetwork.FaceSample.STOP;
			SignalNetwork.FaceSample backSample = SignalNetwork.FaceSample.STOP;
			try {
				network.cbtc.observe(frontFace, front, angle, frontFilter);
				if (isDoubleSided) network.cbtc.observe(backFace, back, angle + 180, backFilter);
				if (front != null) frontSample = network.sampleFaceWithRoute(front, angle, frontFilter, outputRedstone, position(frontLink.junction), position(frontLink.approach), frontLink.manual, frontExits, inspectFront == null ? null : inspectFront.trace);
				if (back != null) backSample = network.sampleFaceWithRoute(back, angle + 180, backFilter, outputRedstone, position(backLink.junction), position(backLink.approach), backLink.manual, backExits, inspectBack == null ? null : inspectBack.trace);
			} finally {
				final int visual = packDistances(frontSample.distance, backSample.distance);
				final int redstone = packDistances(frontSample.redstoneDistance, backSample.redstoneDistance);
				final int sampledFrontColor = frontSample.routeColor;
				final int sampledBackColor = backSample.routeColor;
				final int paths = (frontSample.hasTrainPath ? 1 : 0) | (backSample.hasTrainPath ? 2 : 0);
				server.execute(() -> {
					samplePending = false;
					if (isRemoved2() || !Objects.equals(frontOverride, getNodeOverride(false)) || !Objects.equals(backOverride, getNodeOverride(true))) return;
					changedNodes = 0;
					final int validFilters = (frontFilter.equals(getSignalColors(false)) ? 1 : 0) | (isDoubleSided && backFilter.equals(getSignalColors(true)) ? 2 : 0);
					final boolean validFront = (validFilters & 1) != 0 && frontLink == getRouteSource(false) && frontExits == exits(labels, frontLink);
					final boolean validBack = (validFilters & 2) != 0 && backLink == getRouteSource(true) && backExits == exits(labels, backLink);
					final int frontColor = validFront ? sampledFrontColor : SignalNetwork.NO_ROUTE_COLOR;
					final int backColor = validBack ? sampledBackColor : SignalNetwork.NO_ROUTE_COLOR;
					final int previousPaths = trainPaths;
					trainPaths = paths & validFilters;
					if (distances != visual || redstoneDistances != redstone || frontRouteColor != frontColor || backRouteColor != backColor ||
							((previousPaths ^ trainPaths) & stopWithoutPath) != 0) {
						distances = visual;
						redstoneDistances = redstone;
						frontRouteColor = frontColor;
						backRouteColor = backColor;
						markDirty2();
					}
					if (outputRedstone == getOutputRedstone()) {
						if (inspectFront != null && validFront) inspectFront.send(front);
						if (inspectBack != null && validBack) inspectBack.send(back);
					}
				});
			}
		});
	}

	private static int packDistances(int front, int back) {
		return (front & 3) | ((back & 3) << 2);
	}

	private static Map<Position, Integer> exits(@Nullable SignalJunctions labels, SignalRouteSource source) {
		return source.manual && labels != null ? labels.getExits(source.junction) : source.choices;
	}

	@Nullable
	private static Position position(@Nullable BlockPos pos) {
		return pos == null ? null : Init.blockPosToPosition(pos);
	}

	@Nullable
	public Position node(World world, boolean back, float angle) {
		return position(resolveNode(world, back, Direction.fromRotation(angle)));
	}

	@Nullable
	public static Position node(World world, BlockPos pos, float angle) {
		return position(BlockSignalBase.getNodePos(world, pos, Direction.fromRotation(angle)));
	}

	@Override
	public void readCompoundTag(CompoundTag tag) {
		super.readCompoundTag(tag);
		for (int face = 0; face < profiles.length; face++) {
			profiles[face] = SignalProfiles.read(tag, layout, face == 1);
			routeSources[face] = SignalRouteSource.read(tag, face == 1);
		}
		distances = tag.getInt(KEY_DISTANCES) & 15;
		cbtcFaces = tag.getInt(KEY_CBTC) & 15;
		final int previouslyWaiting = stopWithoutPath & ~trainPaths;
		stopWithoutPath = tag.getInt(KEY_STOP_WITHOUT_PATH) & (isDoubleSided ? 3 : 1);
		trainPaths = tag.getInt(KEY_TRAIN_PATHS) & stopWithoutPath;
		final int changedWaiting = previouslyWaiting ^ (stopWithoutPath & ~trainPaths);
		final int[] routeColors = tag.getIntArray(KEY_ROUTE_COLORS);
		frontRouteColor = routeColors.length == 2 ? routeColors[0] : SignalNetwork.NO_ROUTE_COLOR;
		backRouteColor = routeColors.length == 2 ? routeColors[1] : SignalNetwork.NO_ROUTE_COLOR;
		// Latch Stop on receipt. Lamp blackouts advance on client ticks so they stay visible for a full tick.
		for (int face = 0; face < displays.length; face++) {
			// A newly routed face keeps its visible Stop lamps so client ticks can
			// step through the route's aspects. Entering or disabling idle Stop is immediate.
			if ((changedWaiting & ~trainPaths & (1 << face)) != 0) displays[face] = null;
			if (displays[face] != null) {
				displays[face].setCbtc(cbtcForFace(face));
				if (distanceForFace(face) == 0) displays[face].requestStop();
			}
		}
		redstoneDistances = tag.contains(KEY_REDSTONE_DISTANCES) ? tag.getInt(KEY_REDSTONE_DISTANCES) & 15 : distances;
	}

	@Override
	public void writeCompoundTag(CompoundTag tag) {
		super.writeCompoundTag(tag);
		for (int face = 0; face < profiles.length; face++) {
			profiles[face].write(tag, face == 1);
			routeSources[face].write(tag, face == 1);
		}
		tag.putInt(KEY_DISTANCES, distances);
		if (stopWithoutPath == 0) tag.remove(KEY_STOP_WITHOUT_PATH);
		else tag.putInt(KEY_STOP_WITHOUT_PATH, stopWithoutPath);
		if ((trainPaths & stopWithoutPath) == 0) tag.remove(KEY_TRAIN_PATHS);
		else tag.putInt(KEY_TRAIN_PATHS, trainPaths & stopWithoutPath);
		if (cbtcFaces == 0) tag.remove(KEY_CBTC);
		else tag.putInt(KEY_CBTC, cbtcFaces);
		if (frontRouteColor == SignalNetwork.NO_ROUTE_COLOR && backRouteColor == SignalNetwork.NO_ROUTE_COLOR) tag.remove(KEY_ROUTE_COLORS);
		else tag.putIntArray(KEY_ROUTE_COLORS, new int[]{frontRouteColor, backRouteColor});
		if (redstoneDistances == distances) tag.remove(KEY_REDSTONE_DISTANCES);
		else tag.putInt(KEY_REDSTONE_DISTANCES, redstoneDistances);
	}
}
