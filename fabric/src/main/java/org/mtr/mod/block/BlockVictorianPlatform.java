package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Blocks;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** The two halves reserve the actual volume of a platform. Only the coping
 * blocks are MTR door targets, so an island's infill cannot open doors. */
public class BlockVictorianPlatform extends BlockDirectionalDoubleBlockBase {

	// Median of the five VicTrains doorway planes. Measured from the node,
	// including the height of the 3D rail head. See tools/victrains/platforms.py.
	public static final double HEIGHT = 1.42878;
	static final double TOP = (HEIGHT - 1) * 16;

	public BlockVictorianPlatform() {
		super(Blocks.createDefaultBlockSettings(true).nonOpaque());
		setDefaultState2(getDefaultState2().with(new Property<>(HALF.data), DoubleBlockHalf.LOWER));
	}

	public static boolean upper(BlockState state) {
		return IBlock.getStatePropertySafe(state, HALF) == DoubleBlockHalf.UPPER;
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(FACING);
		properties.add(HALF);
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext ctx) {
		final World world = ctx.getWorld();
		final BlockPos pos = ctx.getBlockPos();
		final Direction side = ctx.getSide();
		final BlockState clicked = world.getBlockState(pos.offset(side.getOpposite()));
		final boolean alongside = side != Direction.UP && side != Direction.DOWN && clicked.getBlock().data instanceof BlockVictorianPlatform;
		// Extending a deck by clicking the thin upper face should not put
		// each new section one block higher than its neighbour.
		final boolean topFirst = alongside && upper(clicked);
		final Direction other = topFirst ? Direction.DOWN : Direction.UP;
		final BlockPos mate = pos.offset(other);
		final BlockState existing = world.getBlockState(mate);
		if (existing.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped()) || !existing.canReplace(ItemPlacementContext.offset(ctx, mate, other)) ||
				ctx.getPlayer() != null && !world.canPlayerModifyAt(ctx.getPlayer(), mate)) return null;
		Direction facing = ctx.getPlayerFacing();
		if (alongside && this instanceof Edge && clicked.getBlock().data instanceof Edge) {
			final Direction row = IBlock.getStatePropertySafe(clicked, FACING);
			if (side != row && side != row.getOpposite()) facing = row;
		}
		final BlockState state = getDefaultState2().with(new Property<>(FACING.data), facing.data);
		return world.canPlace(half(state, !topFirst), mate, ShapeContext.absent()) ? half(state, topFirst) : null;
	}

	private static BlockState half(BlockState state, boolean top) {
		return state.with(new Property<>(HALF.data), top ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
		if (world.isClient()) return;
		final BlockPos mate = upper(state) ? pos.down() : pos.up();
		if (!world.setBlockState(mate, half(state, !upper(state)), 3)) world.removeBlock(pos, false);
		else world.updateNeighbors(pos, new Block(this));
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return upper(state) ? Block.createCuboidShape(0, 0, 0, 16, TOP, 16) : VoxelShapes.fullCube();
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable(this instanceof Edge ? "tooltip.mtr.vr_platform_edge" : "tooltip.mtr.vr_platform_body").formatted(TextFormatting.GRAY));
	}

	public static final class Edge extends BlockVictorianPlatform implements PlatformHelper {

		@Nonnull
		@Override
		public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
			final Direction facing = IBlock.getStatePropertySafe(state, FACING);
			// Set the coping back from the plug doors, with a recessed fascia.
			return upper(state) ? VoxelShapes.union(IBlock.getVoxelShapeByDirection(0, 0, 5, 16, TOP - 3, 16, facing),
					IBlock.getVoxelShapeByDirection(0, TOP - 3, 3, 16, TOP, 16, facing)) :
					IBlock.getVoxelShapeByDirection(0, 0, 5, 16, 16, 16, facing);
		}
	}
}
