package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mod.Blocks;
import org.mtr.mod.block.IBlock.EnumSide;
import org.mtr.mod.structure.PlatformPlan;
import org.mtr.mod.structure.PlatformSettings.Finish;
import org.mtr.mod.structure.PlatformSettings.Screens;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Server-side placement of paired VR platform halves. Only the two
 * explicitly clicked markers may replace ordinary solid blocks. */
public final class PlatformConstruction {
	public enum Result { BUILT, OBSTRUCTED, OCCUPIED, PROTECTED, CHANGED }

	// Notify clients but defer neighbour updates until every half has its mate.
	private static final int FLAGS = 2 | 16 | 32;
	private final World world;
	private final PlayerEntity player;
	private final List<Change> changes = new ArrayList<>();
	private BlockPos conflict;

	public PlatformConstruction(World world, PlayerEntity player) {
		this.world = world;
		this.player = player;
	}

	public String conflict() {
		return conflict == null ? "" : conflict.toShortString();
	}

	public static boolean marker(World world, BlockPos pos, BlockState state) {
		final BlockView view = new BlockView(world.data);
		if (state.getBlock().data instanceof BlockVictorianPlatform) return !BlockVictorianPlatform.upper(state);
		return !(state.getBlock().data instanceof BlockExtension) && state.isFullCube(view, pos) &&
				state.getHardness(view, pos) >= 0 && world.getBlockEntity(pos) == null;
	}

	public Result build(PlatformPlan plan, BlockPos first, int firstState, BlockPos second, int secondState) {
		if (world.isClient() || player.isSpectator() || !player.isCreative() || plan.failure != null) return Result.PROTECTED;
		final Finish finish = plan.settings.finish;
		final BlockState infill = (finish == Finish.METRO_TUNNEL ? Blocks.VR_TUNNEL_PLATFORM : Blocks.VR_PLATFORM).get().getDefaultState();
		final BlockState edge = (finish == Finish.METRO_TUNNEL ? Blocks.VR_TUNNEL_EDGE :
				finish == Finish.REGIONAL ? Blocks.VR_PLATFORM_REGIONAL : Blocks.VR_PLATFORM_METRO).get().getDefaultState();
		for (int x = plan.minX; x <= plan.maxX; x++) {
			for (int z = plan.minZ; z <= plan.maxZ; z++) {
				final BlockPos pos = new BlockPos(x, plan.y, z);
				final Direction facing = plan.edgeFacing(x, z);
				final BlockState lower = facing == null ? infill : edge.with(new Property<>(DirectionHelper.FACING.data), facing.data);
				for (int i = 0; i < 2; i++) {
					final boolean upper = i == 1;
					conflict = upper ? pos.up() : pos;
					if (!world.canPlayerModifyAt(player, conflict)) return Result.PROTECTED;
					final BlockState before = world.getBlockState(conflict);
					if (before.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped()) || world.getBlockEntity(conflict) != null) return Result.OBSTRUCTED;
					if (!upper && (pos.equals(first) || pos.equals(second))) {
						if (Block.getRawIdFromState(before) != (pos.equals(first) ? firstState : secondState) || !marker(world, pos, before)) return Result.CHANGED;
					} else if (before.getBlock().data instanceof BlockVictorianPlatform) {
						if (BlockVictorianPlatform.upper(before) != upper) return Result.OBSTRUCTED;
					} else if (!before.isAir() && !StructureConstruction.cover(before)) return Result.OBSTRUCTED;
					final BlockState after = BlockVictorianPlatform.half(lower, upper);
					if (before.data == after.data) continue;
					if (!world.canPlace(after, conflict, ShapeContext.absent())) return Result.OCCUPIED;
					changes.add(new Change(conflict, before, after));
				}
				final BlockPos base = pos.up(2);
				if (facing != null && plan.settings.screens != Screens.NONE) {
					final Direction right = facing.rotateYClockwise();
					final Integer shift = plan.doorShift(facing, x, z);
					final EnumSide side;
					if (shift != null) side = EnumSide.MIDDLE;
					else if (plan.doorShift(facing, x + right.getOffsetX(), z + right.getOffsetZ()) != null) side = EnumSide.LEFT;
					else if (plan.doorShift(facing, x - right.getOffsetX(), z - right.getOffsetZ()) != null) side = EnumSide.RIGHT;
					else side = EnumSide.SINGLE;
					final Result issue = screen(base, facing, side, shift == null ? 0 : shift);
					if (issue != null) return issue;
				} else if (world.getBlockState(base).getBlock().data instanceof BlockMetroScreen &&
						(facing == null || IBlock.getStatePropertySafe(world.getBlockState(base), DirectionHelper.FACING) != facing)) {
					conflict = base;
					return Result.OBSTRUCTED;
				}
			}
		}
		return commit();
	}

	/** The hand-held screen items use exactly the same blocks and checks. */
	public Result install(BlockPos centre, boolean door) {
		if (world.isClient() || player.isSpectator()) return Result.PROTECTED;
		conflict = centre;
		final BlockState support = world.getBlockState(centre);
		if (!(support.getBlock().data instanceof BlockVictorianPlatform.Edge) || !BlockVictorianPlatform.upper(support)) return Result.OBSTRUCTED;
		final Direction facing = IBlock.getStatePropertySafe(support, DirectionHelper.FACING);
		final int radius = door ? 1 : 0;
		for (int i = -radius; i <= radius; i++) {
			conflict = centre.offset(facing.rotateYClockwise(), i);
			final BlockState below = world.getBlockState(conflict);
			if (!(below.getBlock().data instanceof BlockVictorianPlatform.Edge) || !BlockVictorianPlatform.upper(below) ||
					IBlock.getStatePropertySafe(below, DirectionHelper.FACING) != facing) return Result.OBSTRUCTED;
			final EnumSide side = !door ? EnumSide.SINGLE : i == 0 ? EnumSide.MIDDLE : i < 0 ? EnumSide.LEFT : EnumSide.RIGHT;
			final Result issue = screen(conflict.up(), facing, side, 0);
			if (issue != null) return issue;
		}
		return changes.isEmpty() ? Result.OBSTRUCTED : commit();
	}

	@Nullable
	private Result screen(BlockPos base, Direction facing, EnumSide side, int shift) {
		for (int row = 0; row < 3; row++) {
			conflict = base.up(row);
			if (!world.canPlayerModifyAt(player, conflict)) return Result.PROTECTED;
			final BlockState before = world.getBlockState(conflict);
			final BlockState after = BlockMetroScreen.state(facing, side, row, shift);
			if (before.data == after.data) continue;
			if (before.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped()) || !before.isAir() || world.getBlockEntity(conflict) != null) return Result.OBSTRUCTED;
			if (!world.canPlace(after, conflict, ShapeContext.absent())) return Result.OCCUPIED;
			changes.add(new Change(conflict, before, after));
		}
		return null;
	}

	private Result commit() {
		int written = 0;
		try {
			for (final Change change : changes) {
				conflict = change.pos;
				if (world.getBlockState(change.pos).data != change.before.data || !world.setBlockState(change.pos, change.after, FLAGS)) return Result.OBSTRUCTED;
				written++;
			}
		} finally {
			if (written < changes.size()) {
				for (int i = written - 1; i >= 0; i--) {
					final Change change = changes.get(i);
					world.setBlockState(change.pos, change.before, FLAGS);
				}
			}
		}
		final WorldAccess access = new WorldAccess(world.data);
		for (final Change change : changes) {
			world.updateNeighbors(change.pos, change.before.getBlock());
			change.after.updateNeighbors(access, change.pos, 2);
		}
		return Result.BUILT;
	}

	private static final class Change {
		final BlockPos pos;
		final BlockState before, after;

		Change(BlockPos pos, BlockState before, BlockState after) {
			this.pos = pos;
			this.before = before;
			this.after = after;
		}
	}
}
