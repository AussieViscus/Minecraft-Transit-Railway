package org.mtr.mod.data;

import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.Block;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.holder.World;
import org.mtr.mod.block.BlockNode;

import javax.annotation.Nullable;

/** The local detection node is independent of the junction used to choose a route. */
public final class SignalNodeConnection {

	public static final int LIMIT = 20;
	private static final String BRUSH_NODE = "mtr_signal_node";
	private static final String BRUSH_WORLD = "mtr_signal_node_world";
	private static final String FRONT = "front_signal_node";
	private static final String BACK = "back_signal_node";

	private SignalNodeConnection() {
	}

	/** Optional node blocks that support train signals without MTR's block state properties. */
	public interface UniversalNode {
	}

	public static boolean isNode(Object block) {
		return block instanceof BlockNode || block instanceof UniversalNode;
	}

	/** Measure from the signal block itself, even when a mount adjusts the automatic search height. */
	public static boolean inRange(BlockPos signal, BlockPos node) {
		final long dx = (long) signal.getX() - node.getX();
		final long dz = (long) signal.getZ() - node.getZ();
		return Math.abs((long) signal.getY() - node.getY()) <= LIMIT && dx * dx + dz * dz <= LIMIT * LIMIT;
	}

	public static boolean available(World world, BlockPos node) {
		if (!world.isChunkLoaded(node.getX() >> 4, node.getZ() >> 4)) return false;
		final Block block = world.getBlockState(node).getBlock();
		return block.data instanceof UniversalNode || block.data instanceof BlockNode && ((BlockNode) block.data).transportMode == TransportMode.TRAIN;
	}

	public static void select(CompoundTag brush, String dimension, BlockPos node) {
		brush.putString(BRUSH_WORLD, dimension);
		brush.putLong(BRUSH_NODE, node.asLong());
	}

	@Nullable
	public static BlockPos selected(@Nullable CompoundTag brush, String dimension) {
		return brush != null && brush.contains(BRUSH_NODE, 4) && !dimension.isEmpty() && dimension.equals(brush.getString(BRUSH_WORLD)) ?
				BlockPos.fromLong(brush.getLong(BRUSH_NODE)) : null;
	}

	@Nullable
	public static BlockPos read(CompoundTag tag, boolean back, BlockPos signal) {
		final String key = back ? BACK : FRONT;
		if (!tag.contains(key, 4)) return null;
		final BlockPos node = BlockPos.fromLong(tag.getLong(key));
		// A copied block entity may have been placed far from the original node.
		return inRange(signal, node) ? node : null;
	}

	public static void write(CompoundTag tag, boolean back, @Nullable BlockPos node) {
		final String key = back ? BACK : FRONT;
		if (node == null) tag.remove(key);
		else tag.putLong(key, node.asLong());
	}
}
