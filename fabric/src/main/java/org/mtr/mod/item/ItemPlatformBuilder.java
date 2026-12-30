package org.mtr.mod.item;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ItemExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockVictorianPlatform;
import org.mtr.mod.block.PlatformConstruction;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.structure.PlatformPlan;
import org.mtr.mod.structure.PlatformSettings;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

public final class ItemPlatformBuilder extends ItemExtension {
	private static final String FIRST = ItemBlockClickingBase.TAG_POS;
	private static final String DIMENSION = "vr_platform_dimension";
	private static final String MARKER = "vr_platform_marker";
	private static final String SETTINGS = "vr_platform_settings";

	public ItemPlatformBuilder(ItemSettings settings) {
		super(settings.maxCount(1));
	}

	public static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.vr_builder_" + key, args);
	}

	public static MutableText label(Enum<?> value) {
		return text(value.name().toLowerCase(Locale.ROOT));
	}

	private static MutableText summary(PlatformSettings settings) {
		return text("choice", text(settings.singleSided ? "single" : "island").data, label(settings.finish).data, label(settings.screens).data);
	}

	private static void message(PlayerEntity player, MutableText text) {
		player.sendMessage(new Text(text.data), true);
	}

	private static PlatformSettings settings(@Nullable CompoundTag tag) {
		final PlatformSettings value = tag == null ? null : PlatformSettings.decode(tag.getInt(SETTINGS));
		return value == null ? PlatformSettings.DEFAULT : value;
	}

	private static void clear(CompoundTag tag) {
		tag.remove(FIRST);
		tag.remove(DIMENSION);
		tag.remove(MARKER);
	}

	public static void choose(PlayerEntity player, ItemStack stack, PlatformSettings settings) {
		if (player.isSpectator() || !(stack.getItem().data instanceof ItemPlatformBuilder)) return;
		final CompoundTag tag = stack.getOrCreateTag();
		clear(tag);
		tag.putInt(SETTINGS, settings.encode());
		message(player, summary(settings));
	}

	@Override
	public void useWithoutResult(World world, PlayerEntity user, Hand hand) {
		final ItemStack stack = user.getStackInHand(hand);
		if (user.isSneaking()) {
			if (!world.isClient()) {
				clear(stack.getOrCreateTag());
				message(user, text("cleared"));
			}
		} else if (world.isClient()) {
			org.mtr.mod.screen.PlatformBuilderScreen.open(hand == Hand.OFF_HAND, settings(stack.getTag()));
		}
	}

	@Nonnull
	@Override
	public ActionResult useOnBlock2(ItemUsageContext context) {
		final PlayerEntity player = context.getPlayer();
		if (player == null || player.isSpectator()) return ActionResult.FAIL;
		final World world = context.getWorld();
		if (world.isClient()) return ActionResult.SUCCESS;
		final CompoundTag tag = context.getStack().getOrCreateTag();
		final BlockPos clicked = context.getBlockPos();
		final BlockState state = world.getBlockState(clicked);
		// Clicking an existing VR surface selects the column at rail height.
		final BlockPos pos = state.getBlock().data instanceof BlockVictorianPlatform && BlockVictorianPlatform.upper(state) ? clicked.down() : clicked;
		final String dimension = Init.getWorldId(world);
		if (!dimension.equals(tag.getString(DIMENSION))) clear(tag);
		if (player.isSneaking() || tag.contains(FIRST) && tag.getLong(FIRST) == pos.asLong()) {
			clear(tag);
			message(player, text("cleared"));
		} else if (!player.isCreative() || !world.canPlayerModifyAt(player, pos) || !world.canPlayerModifyAt(player, pos.up())) {
			message(player, text("creative"));
		} else if (!PlatformConstruction.marker(world, pos, world.getBlockState(pos))) {
			message(player, text("marker"));
		} else if (tag.contains(FIRST)) {
			build(world, player, context.getStack(), pos, Block.getRawIdFromState(world.getBlockState(pos)));
		} else {
			tag.putLong(FIRST, pos.asLong());
			tag.putString(DIMENSION, dimension);
			tag.putInt(MARKER, Block.getRawIdFromState(world.getBlockState(pos)));
			message(player, text("first", pos.toShortString()));
		}
		return ActionResult.SUCCESS;
	}

	private static void build(World world, PlayerEntity player, ItemStack tool, BlockPos second, int secondState) {
		final CompoundTag tag = tool.getOrCreateTag();
		final BlockPos first = BlockPos.fromLong(tag.getLong(FIRST));
		final int firstState = tag.getInt(MARKER);
		final PlatformSettings settings = settings(tag);
		final SignalNetwork network = Init.getSignalNetwork(world);
		final MinecraftServer server = world.getServer();
		if (server == null || network == null) {
			clear(tag);
			message(player, text("no_rail"));
			return;
		}
		final Position a = Init.blockPosToPosition(first), b = Init.blockPosToPosition(second);
		network.run(() -> {
			final PlatformPlan plan = network.planPlatform(a, b, settings);
			server.execute(() -> {
				if (!player.isAlive() || player.getEntityWorld().data != world.data || player.isSpectator() || !player.isCreative()) return;
				// The survey runs asynchronously. A cancelled or superseded
				// selection must not write blocks or clear a newer selection.
				final CompoundTag current = tool.getTag();
				if (current == null || !current.contains(FIRST) || current.getLong(FIRST) != first.asLong() ||
						(player.getMainHandStack().data != tool.data && player.getOffHandStack().data != tool.data)) return;
				if (plan.failure != null) {
					clear(current);
					message(player, label(plan.failure));
					return;
				}
				final PlatformConstruction construction = new PlatformConstruction(world, player);
				final PlatformConstruction.Result result = construction.build(plan, first, firstState, second, secondState);
				// Let the player step out of the footprint and retry at this end.
				if (result != PlatformConstruction.Result.OCCUPIED) clear(current);
				if (result == PlatformConstruction.Result.BUILT) {
					message(player, text(plan.doorCount() == 0 ? "built" : "built_doors", plan.length(), plan.width(), plan.doorCount()));
				} else {
					message(player, text(result.name().toLowerCase(Locale.ROOT), construction.conflict()));
				}
			});
		});
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable World world, List<MutableText> tooltip, TooltipContext options) {
		final CompoundTag tag = stack.getTag();
		tooltip.add(summary(settings(tag)).formatted(TextFormatting.AQUA));
		if (tag != null && tag.contains(FIRST)) tooltip.add(text("first", BlockPos.fromLong(tag.getLong(FIRST)).toShortString()).formatted(TextFormatting.GOLD));
		for (String key : new String[]{"configure", "corners", "offset", "cancel"}) tooltip.add(text(key).formatted(TextFormatting.GRAY));
	}
}
