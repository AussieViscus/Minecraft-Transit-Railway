package org.mtr.mod.item;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockItemExtension;
import org.mtr.mod.block.BlockPIDSBase;

import javax.annotation.Nullable;

/** Clicking a ceiling sets the top of a two-block PID. Its placement origin stays at the bottom. */
public final class ItemTallPid extends BlockItemExtension {
	public ItemTallPid(Block block, ItemSettings settings) {
		super(block, settings);
	}

	@Nullable
	@Override
	public ItemPlacementContext getPlacementContext2(ItemPlacementContext ctx) {
		if (ctx.getSide() != Direction.DOWN || !BlockPIDSBase.fullBlock(BlockView.cast(ctx.getWorld()), ctx.getBlockPos().up())) {
			return super.getPlacementContext2(ctx);
		}
		final BlockPos base = ctx.getBlockPos().down();
		final ItemPlacementContext shifted = ItemPlacementContext.offset(ctx, base, Direction.DOWN);
		if (!shifted.canPlace() || shifted.getBlockPos().asLong() != base.asLong()) return null;
		final PlayerEntity player = ctx.getPlayer();
		if (player != null && (!ctx.getWorld().canPlayerModifyAt(player, base) || !player.canPlaceOn(base, Direction.DOWN, ctx.getStack()))) return null;
		return shifted;
	}
}
