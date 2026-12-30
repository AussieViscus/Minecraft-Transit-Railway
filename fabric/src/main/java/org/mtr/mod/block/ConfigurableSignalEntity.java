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
	private final CbtcSignals.Face frontFace = new CbtcSignals.Face();
	private final CbtcSignals.Face backFace = new CbtcSignals.Face();
	private int cbtcFaces;
	private int frontRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private int backRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private boolean samplePending;
	private static final String KEY_DISTANCES = "signal_distances";
	private static final String KEY_CBTC = "signal_cbtc";
	private static final String KEY_REDSTONE_DISTANCES = "signal_redstone_distances";
	private static final String KEY_ROUTE_COLORS = "signal_route_colors";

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

	private SignalAppearance activeAppearance(int face) {
		return profiles[face].get(getRouteColor(face == 1));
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
		return (distances >> (face * 2)) & 3;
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
		final int cbtc = packDistances(frontFace.indication().code, backFace.indication().code);
		if (cbtcFaces != cbtc) {
			cbtcFaces = cbtc;
			markDirty2();
		}
		if (samplePending) return;
		final BlockPos pos = getPos2();
		if ((world.getTime() + Long.hashCode(pos.asLong())) % 10 != 0) return;
		final SignalNetwork network = Init.getSignalNetwork(world);
		final MinecraftServer server = world.getServer();
		if (network == null || server == null) return;

		final float angle = BlockSignalBase.getAngle(world.getBlockState(pos)) + 90;
		final Position front = node(world, pos, angle);
		final Position back = isDoubleSided ? node(world, pos, angle + 180) : null;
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
				server.execute(() -> {
					samplePending = false;
					if (isRemoved2()) return;
					// A brush edit while the simulator was sampling invalidates only the route indication.
					final boolean validFront = frontLink == getRouteSource(false) && frontExits == exits(labels, frontLink) && frontFilter.equals(getSignalColors(false));
					final boolean validBack = isDoubleSided && backLink == getRouteSource(true) && backExits == exits(labels, backLink) && backFilter.equals(getSignalColors(true));
					final int frontColor = validFront ? sampledFrontColor : SignalNetwork.NO_ROUTE_COLOR;
					final int backColor = validBack ? sampledBackColor : SignalNetwork.NO_ROUTE_COLOR;
					if (distances != visual || redstoneDistances != redstone || frontRouteColor != frontColor || backRouteColor != backColor) {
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

	public static Position node(World world, BlockPos pos, float angle) {
		final BlockPos node = BlockSignalBase.getNodePos(world, pos, Direction.fromRotation(angle));
		return node == null ? null : Init.blockPosToPosition(node);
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
		final int[] routeColors = tag.getIntArray(KEY_ROUTE_COLORS);
		frontRouteColor = routeColors.length == 2 ? routeColors[0] : SignalNetwork.NO_ROUTE_COLOR;
		backRouteColor = routeColors.length == 2 ? routeColors[1] : SignalNetwork.NO_ROUTE_COLOR;
		// Latch Stop on receipt. Lamp blackouts advance on client ticks so they stay visible for a full tick.
		for (int face = 0; face < displays.length; face++) {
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
		if (cbtcFaces == 0) tag.remove(KEY_CBTC);
		else tag.putInt(KEY_CBTC, cbtcFaces);
		if (frontRouteColor == SignalNetwork.NO_ROUTE_COLOR && backRouteColor == SignalNetwork.NO_ROUTE_COLOR) tag.remove(KEY_ROUTE_COLORS);
		else tag.putIntArray(KEY_ROUTE_COLORS, new int[]{frontRouteColor, backRouteColor});
		if (redstoneDistances == distances) tag.remove(KEY_REDSTONE_DISTANCES);
		else tag.putInt(KEY_REDSTONE_DISTANCES, redstoneDistances);
	}
}
