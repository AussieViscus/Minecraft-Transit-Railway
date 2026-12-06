package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLightDisplay;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalProfiles;

import javax.annotation.Nullable;

public abstract class ConfigurableSignalEntity extends BlockSignalBase.BlockEntityBase {

	private final SignalAppearance.Layout layout;
	private final SignalProfiles[] profiles;
	private final SignalLightDisplay[] displays;
	// Two bits per face: local Stop, one ahead, two ahead, clear.
	private int distances;
	private int redstoneDistances;
	private int frontRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private int backRouteColor = SignalNetwork.NO_ROUTE_COLOR;
	private boolean samplePending;
	private static final String KEY_DISTANCES = "signal_distances";
	private static final String KEY_REDSTONE_DISTANCES = "signal_redstone_distances";
	private static final String KEY_ROUTE_COLORS = "signal_route_colors";

	protected ConfigurableSignalEntity(BlockEntityType<?> type, boolean doubleSided, SignalAppearance.Layout layout, BlockPos pos, BlockState state) {
		super(type, doubleSided, pos, state);
		this.layout = layout;
		displays = new SignalLightDisplay[doubleSided ? 2 : 1];
		profiles = new SignalProfiles[displays.length];
		for (int face = 0; face < profiles.length; face++) profiles[face] = new SignalProfiles(layout.defaults);
	}

	public SignalProfiles getProfiles(boolean back) {
		return profiles[back ? 1 : 0];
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
		if (displays[face] == null) displays[face] = new SignalLightDisplay(activeAppearance(face), distanceForFace(face));
		return displays[face];
	}

	private int distanceForFace(int face) {
		return (distances >> (face * 2)) & 3;
	}

	public int getRouteColor(boolean isBackSide) {
		return isBackSide ? backRouteColor : frontRouteColor;
	}

	@Override
	public int getActualAspect(boolean occupied, boolean isBackSide) {
		return 1 + distanceForFace(isBackSide ? 1 : 0);
	}

	@Override
	public int getRedstoneAspect(int displayedAspect, boolean isBackSide) {
		return 1 + ((redstoneDistances >> (isBackSide ? 2 : 0)) & 3);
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
		samplePending = true;
		network.run(() -> {
			SignalNetwork.FaceSample frontSample = SignalNetwork.FaceSample.STOP;
			SignalNetwork.FaceSample backSample = SignalNetwork.FaceSample.STOP;
			try {
				if (front != null) frontSample = network.sampleFaceWithRoute(front, angle, frontFilter, outputRedstone);
				if (back != null) backSample = network.sampleFaceWithRoute(back, angle + 180, backFilter, outputRedstone);
			} finally {
				final int visual = packDistances(frontSample.distance, backSample.distance);
				final int redstone = packDistances(frontSample.redstoneDistance, backSample.redstoneDistance);
				final int frontColor = frontSample.routeColor;
				final int backColor = backSample.routeColor;
				server.execute(() -> {
					samplePending = false;
					if (!isRemoved2() && (distances != visual || redstoneDistances != redstone || frontRouteColor != frontColor || backRouteColor != backColor)) {
						distances = visual;
						redstoneDistances = redstone;
						frontRouteColor = frontColor;
						backRouteColor = backColor;
						markDirty2();
					}
				});
			}
		});
	}

	private static int packDistances(int front, int back) {
		return (front & 3) | ((back & 3) << 2);
	}

	private static Position node(World world, BlockPos pos, float angle) {
		final BlockPos node = BlockSignalBase.getNodePos(world, pos, Direction.fromRotation(angle));
		return node == null ? null : Init.blockPosToPosition(node);
	}

	@Override
	public void readCompoundTag(CompoundTag tag) {
		super.readCompoundTag(tag);
		for (int face = 0; face < profiles.length; face++) profiles[face] = SignalProfiles.read(tag, layout, face == 1);
		distances = tag.getInt(KEY_DISTANCES) & 15;
		final int[] routeColors = tag.getIntArray(KEY_ROUTE_COLORS);
		frontRouteColor = routeColors.length == 2 ? routeColors[0] : SignalNetwork.NO_ROUTE_COLOR;
		backRouteColor = routeColors.length == 2 ? routeColors[1] : SignalNetwork.NO_ROUTE_COLOR;
		// Latch Stop on receipt. Lamp blackouts advance on client ticks so they stay visible for a full tick.
		for (int face = 0; face < displays.length; face++) {
			if (displays[face] != null && distanceForFace(face) == 0) displays[face].requestStop();
		}
		redstoneDistances = tag.contains(KEY_REDSTONE_DISTANCES) ? tag.getInt(KEY_REDSTONE_DISTANCES) & 15 : distances;
	}

	@Override
	public void writeCompoundTag(CompoundTag tag) {
		super.writeCompoundTag(tag);
		for (int face = 0; face < profiles.length; face++) profiles[face].write(tag, face == 1);
		tag.putInt(KEY_DISTANCES, distances);
		if (frontRouteColor == SignalNetwork.NO_ROUTE_COLOR && backRouteColor == SignalNetwork.NO_ROUTE_COLOR) tag.remove(KEY_ROUTE_COLORS);
		else tag.putIntArray(KEY_ROUTE_COLORS, new int[]{frontRouteColor, backRouteColor});
		if (redstoneDistances == distances) tag.remove(KEY_REDSTONE_DISTANCES);
		else tag.putInt(KEY_REDSTONE_DISTANCES, redstoneDistances);
	}
}
