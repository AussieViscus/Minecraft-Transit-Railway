package org.mtr.mod.block;

import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.tool.HolderBase;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** A two-block sign with a common facing for its post and panel. */
public abstract class BlockTracksideBoard extends BlockExtension implements IBlock {
	protected static final IntegerProperty ROTATION = IntegerProperty.of("rotation", 0, 15);

	protected BlockTracksideBoard(BlockSettings settings) {
		super(settings.nonOpaque());
		setDefaultState2(half(getDefaultState2(), DoubleBlockHalf.LOWER));
	}

	protected static VoxelShape span(double angle, double offset, double halfWidth, double halfDepth) {
		final double cos = Math.cos(angle);
		final double sin = Math.sin(angle);
		final double x = 8 + offset * cos;
		final double z = 8 + offset * sin;
		final double dx = halfWidth * Math.abs(cos) + halfDepth * Math.abs(sin);
		final double dz = halfWidth * Math.abs(sin) + halfDepth * Math.abs(cos);
		return Block.createCuboidShape(x - dx, 0, z - dz, x + dx, 16, z + dz);
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(HALF);
		properties.add(ROTATION);
	}

	protected static boolean upper(BlockState state) {
		return IBlock.getStatePropertySafe(state, HALF) == DoubleBlockHalf.UPPER;
	}

	protected static BlockState half(BlockState state, DoubleBlockHalf half) {
		return state.with(new Property<>(HALF.data), half);
	}

	public static float getAngle(BlockState state) {
		return IBlock.getStatePropertySafe(state, ROTATION) * 22.5F;
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext context) {
		final World world = context.getWorld();
		final BlockPos top = context.getBlockPos().up();
		final BlockState existing = world.getBlockState(top);
		if (existing.isOf(Blocks.getVoidAirMapped()) || !existing.canReplace(ItemPlacementContext.offset(context, top, Direction.UP)) ||
				context.getPlayer() != null && !world.canPlayerModifyAt(context.getPlayer(), top)) return null;
		final BlockState state = getDefaultState2().with(new Property<>(ROTATION.data), Angle.getQuadrant(context.getPlayerYaw(), true));
		return world.canPlace(half(state, DoubleBlockHalf.UPPER), top, ShapeContext.absent()) ? state : null;
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		if (!world.isClient() && !world.setBlockState(pos.up(), half(state, DoubleBlockHalf.UPPER), 3)) world.removeBlock(pos, false);
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		final BlockState partner = half(state, upper(state) ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
		return DoubleVerticalBlock.getStateForNeighborUpdate(state, direction, neighbor.data == partner.data, state);
	}

	@Override
	public void onBreak2(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		// Only the lower half drops an item. A standalone panel must never clear unrelated blocks.
		if (upper(state) && world.getBlockState(pos.down()).data == half(state, DoubleBlockHalf.LOWER).data) {
			IBlock.onBreakCreative(world, player, pos.down());
		}
		super.onBreak2(world, pos, state, player);
	}
}
