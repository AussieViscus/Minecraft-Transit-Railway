package org.mtr.mod.item;

import org.mtr.core.data.Rail;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ItemExtension;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.BlockVictorianSignalExtension;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.SignalBrush;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketUpdateLastRailStyles;

import javax.annotation.Nonnull;

public class ItemBrush extends ItemExtension {

	public ItemBrush(ItemSettings itemSettings) {
		super(itemSettings.maxCount(1));
	}

	@Override
	public void useWithoutResult(World world, PlayerEntity user, Hand hand) {
		if (world.isClient() && user.isSneaking()) org.mtr.mod.screen.SignalPresetScreen.openQuick();
	}

	/**
	 * Behaviour for shift-clicking on a block can't be defined in the {@link Block#onUse(BlockState, World, BlockPos, PlayerEntity, Hand, BlockHitResult)} method, so that behaviour is defined here instead.
	 */
	@Nonnull
	@Override
	public ActionResult useOnBlock2(ItemUsageContext context) {
		final World world = context.getWorld();
		final PlayerEntity playerEntity = context.getPlayer();
		if (playerEntity != null && playerEntity.isSneaking()) {
			final BlockEntity target = world.getBlockEntity(BlockVictorianSignalExtension.getRootPos(world, context.getBlockPos()));
			if (target != null && target.data instanceof ConfigurableSignalEntity) {
				final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) target.data;
				final BlockPos pos = signal.getPos2();
				final boolean back = signal.isDoubleSided && BlockSignalBase.isViewingBack(signal.getCachedState2(), pos, playerEntity);
				final CompoundTag tag = context.getStack().getTag();
				if (SignalBrush.bulkActive(tag)) {
					if (world.isClient()) org.mtr.mod.screen.SignalBrushScreen.confirm(pos, back, context.getStack().data == playerEntity.getOffHandStack().data);
				} else if (!world.isClient() && !playerEntity.isSpectator() && !signal.isRemoved2() && world.canPlayerModifyAt(playerEntity, pos) &&
						playerEntity.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) <= 12) {
					final SignalBrush preset = SignalBrush.readPath(tag, signal.getProfiles(back).get(SignalProfiles.DEFAULT_ROUTE).layout);
					if (preset == null) {
						playerEntity.sendMessage(TranslationProvider.GUI_MTR_NO_BRUSH_APPEARANCE.getText(), true);
					} else {
						preset.pasteAppearances(signal.getProfiles(back));
						signal.markDirty2();
						playerEntity.sendMessage(TranslationProvider.GUI_MTR_APPLIED_BRUSH_APPEARANCE.getText(), true);
					}
				}
				return ActionResult.SUCCESS;
			}
		}
		if (world.isClient() && playerEntity != null && world.getBlockState(context.getBlockPos()).getBlock().data instanceof BlockNode) {
			final ObjectObjectImmutablePair<Rail, BlockPos> railAndBlockPos = MinecraftClientData.getInstance().getFacingRailAndBlockPos(false);
			if (railAndBlockPos != null) {
				return PacketUpdateLastRailStyles.CLIENT_CACHE.canApplyStylesToRail(playerEntity.getUuid(), railAndBlockPos.left(), true) ? ActionResult.SUCCESS : ActionResult.FAIL;
			}
		}
		return super.useOnBlock2(context);
	}
}
