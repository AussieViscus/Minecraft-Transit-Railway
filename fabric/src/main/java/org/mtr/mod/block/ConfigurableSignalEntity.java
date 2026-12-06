package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLightDisplay;
import org.mtr.mod.data.SignalNetwork;

public abstract class ConfigurableSignalEntity extends BlockSignalBase.BlockEntityBase {

	private SignalAppearance appearance;
	private final SignalLightDisplay[] displays;
	// Two bits per face: local Stop, one ahead, two ahead, clear.
	private int distances;
	private int redstoneDistances;
	private boolean samplePending;
	private static final String KEY_DISTANCES = "signal_distances";
	private static final String KEY_REDSTONE_DISTANCES = "signal_redstone_distances";

	protected ConfigurableSignalEntity(BlockEntityType<?> type, boolean doubleSided, SignalAppearance.Layout layout, BlockPos pos, BlockState state) {
		super(type, doubleSided, pos, state);
		appearance = layout.defaults;
		displays = new SignalLightDisplay[doubleSided ? 2 : 1];
	}

	public SignalAppearance getAppearance() {
		return appearance;
	}

	public void setAppearance(SignalAppearance appearance) {
		this.appearance = appearance;
		markDirty2();
	}

	/** A face first seen by this client starts at its current signal state. */
	public SignalLightDisplay getLightDisplay(boolean isBackSide) {
		final int face = isBackSide ? 1 : 0;
		if (displays[face] == null) displays[face] = new SignalLightDisplay(appearance, distanceForFace(face));
		return displays[face];
	}

	private int distanceForFace(int face) {
		return (distances >> (face * 2)) & 3;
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
				if (displays[face] != null) displays[face].tick(appearance, distanceForFace(face));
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
			int frontSample = 0;
			int backSample = 0;
			try {
				if (front != null) frontSample = network.sampleFace(front, angle, frontFilter, outputRedstone);
				if (back != null) backSample = network.sampleFace(back, angle + 180, backFilter, outputRedstone);
			} finally {
				final int visual = packDistances(frontSample, backSample);
				final int redstone = outputRedstone ? packDistances(frontSample >> 2, backSample >> 2) : visual;
				server.execute(() -> {
					samplePending = false;
					if (!isRemoved2() && (distances != visual || redstoneDistances != redstone)) {
						distances = visual;
						redstoneDistances = redstone;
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
		appearance = appearance.layout.read(tag);
		distances = tag.getInt(KEY_DISTANCES) & 15;
		// Latch Stop on receipt. Lamp blackouts advance on client ticks so they stay visible for a full tick.
		for (int face = 0; face < displays.length; face++) {
			if (displays[face] != null && distanceForFace(face) == 0) displays[face].requestStop();
		}
		redstoneDistances = tag.contains(KEY_REDSTONE_DISTANCES) ? tag.getInt(KEY_REDSTONE_DISTANCES) & 15 : distances;
	}

	@Override
	public void writeCompoundTag(CompoundTag tag) {
		super.writeCompoundTag(tag);
		appearance.write(tag);
		tag.putInt(KEY_DISTANCES, distances);
		if (redstoneDistances == distances) tag.remove(KEY_REDSTONE_DISTANCES);
		else tag.putInt(KEY_REDSTONE_DISTANCES, redstoneDistances);
	}
}
