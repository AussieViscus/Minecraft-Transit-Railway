package org.mtr.mod.item;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ItemExtension;
import org.mtr.mod.block.BlockVictorianPlatform;
import org.mtr.mod.block.PlatformConstruction;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** Right-click the coping itself. Facing and sill height come from the edge. */
public final class ItemMetroScreen extends ItemExtension {
	private final boolean door;

	public ItemMetroScreen(ItemSettings settings, boolean door) {
		super(settings);
		this.door = door;
	}

	@Nonnull
	@Override
	public ActionResult useOnBlock2(ItemUsageContext context) {
		final World world = context.getWorld();
		final PlayerEntity player = context.getPlayer();
		if (player == null || player.isSpectator()) return ActionResult.FAIL;
		if (world.isClient()) return ActionResult.SUCCESS;
		final BlockPos clicked = context.getBlockPos();
		final BlockState state = world.getBlockState(clicked);
		final BlockPos edge = state.getBlock().data instanceof BlockVictorianPlatform.Edge && !BlockVictorianPlatform.upper(state) ? clicked.up() : clicked;
		final PlatformConstruction construction = new PlatformConstruction(world, player);
		final PlatformConstruction.Result result = construction.install(edge, door);
		if (result == PlatformConstruction.Result.BUILT) {
			if (!player.isCreative()) context.getStack().decrement(1);
		} else {
			player.sendMessage(new Text(ItemPlatformBuilder.text(result == PlatformConstruction.Result.PROTECTED ? "protected" :
					door ? "door_space" : "glass_space", construction.conflict()).data), true);
		}
		return ActionResult.SUCCESS;
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable World world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(ItemPlatformBuilder.text(door ? "door_hint" : "glass_hint").formatted(TextFormatting.GRAY));
	}
}
