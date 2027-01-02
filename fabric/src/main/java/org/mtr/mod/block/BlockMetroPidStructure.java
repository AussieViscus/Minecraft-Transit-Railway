package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.DirectionHelper;

import javax.annotation.Nullable;

/** A display or a support is placed, collected and removed as a single item. */
abstract class BlockMetroPidStructure extends BlockExtension implements DirectionHelper {
	private final IntegerProperty partProperty;
	private final int root;
	final int parts;

	BlockMetroPidStructure(BlockSettings settings, IntegerProperty partProperty, int root, int parts) {
		super(settings);
		this.partProperty = partProperty;
		this.root = root;
		this.parts = parts;
	}

	/** A step of -1 inverts the offset to find the original placement cell. */
	abstract BlockPos offset(BlockPos pos, Direction facing, int part, int step);

	/** Old parts can still be recognised and removed without placing them in new builds. */
	boolean placesPart(int part) {
		return true;
	}

	final BlockPos origin(BlockPos pos, BlockState state) {
		return offset(pos, IBlock.getStatePropertySafe(state, FACING), IBlock.getStatePropertySafe(state, partProperty), -1);
	}

	final boolean matches(BlockState state, Direction facing, int part) {
		return state.getBlock().data == this && IBlock.getStatePropertySafe(state, partProperty) == part && IBlock.getStatePropertySafe(state, FACING) == facing;
	}

	BlockState partState(World world, BlockPos pos, BlockState state, int part) {
		return state.with(new Property<>(partProperty.data), part);
	}

	@Nullable
	final BlockState checkPlacement(ItemPlacementContext ctx, BlockState state) {
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		final World world = ctx.getWorld();
		final PlayerEntity player = ctx.getPlayer();
		for (int part = 0; part < parts; part++) {
			if (!placesPart(part)) continue;
			final BlockPos pos = offset(ctx.getBlockPos(), facing, part, 1);
			final BlockState existing = world.getBlockState(pos);
			if (existing.isOf(Blocks.getVoidAirMapped()) ||
					!existing.canReplace(part == root ? ctx : ItemPlacementContext.offset(ctx, pos, Direction.UP)) ||
					player != null && !world.canPlayerModifyAt(player, pos) ||
					!world.canPlace(partState(world, pos, state, part), pos, ShapeContext.absent())) return null;
		}
		return partState(world, ctx.getBlockPos(), state, root);
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		if (world.isClient()) return;
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		for (int i = 0; i < parts; i++) {
			if (i == root || !placesPart(i)) continue;
			final BlockPos other = offset(pos, facing, i, 1);
			if (!world.setBlockState(other, partState(world, other, state, i), 3)) {
				world.breakBlock(pos, true);
				return;
			}
		}
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		if (!world.isClient() && replacement.getBlock().data != this) {
			final Direction facing = IBlock.getStatePropertySafe(state, FACING);
			final BlockPos base = origin(pos, state);
			final boolean removingRoot = IBlock.getStatePropertySafe(state, partProperty) == root;
			// Breaking any part removes the root. Only the root removes its remaining parts.
			for (int i = 0; i < parts; i++) {
				if (removingRoot == (i == root)) continue;
				final BlockPos other = offset(base, facing, i, 1);
				if (matches(world.getBlockState(other), facing, i)) world.removeBlock(other, false);
			}
		}
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}
}
