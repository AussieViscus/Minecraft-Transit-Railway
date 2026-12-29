package org.mtr.mod.item;

import org.mtr.core.data.Position;
import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ItemExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockStructurePart;
import org.mtr.mod.block.StructureConstruction;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.overhead.StructureSurvey;
import org.mtr.mod.structure.StructureFootprint;
import org.mtr.mod.structure.StructureSettings;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/** Creative two-click civil works tool. The simulation owns the survey.
 * Only the Minecraft server touches blocks or approves removal. */
public final class ItemStructureTool extends ItemExtension {
	private static final String FIRST = ItemBlockClickingBase.TAG_POS;
	private static final String DIMENSION = "vr_works_dimension";
	private static final String SETTINGS = "vr_works_options";
	private static final String REMOVE = "vr_works_lift";
	private static final String UNTIL = "vr_works_expiry";

	public ItemStructureTool(ItemSettings settings) {
		super(settings.maxCount(1));
	}

	public static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.works_" + key, args);
	}

	public static MutableText title(Enum<?> value) {
		return text((value instanceof StructureSettings.Kind ? "kind_" : "") + value.name().toLowerCase(Locale.ROOT));
	}

	private static void message(PlayerEntity player, String key, Object... args) {
		player.sendMessage(new Text(text(key, args).data), true);
	}

	private static StructureSettings settings(@Nullable CompoundTag tag) {
		final StructureSettings saved = tag == null ? null : StructureSettings.decode(tag.getInt(SETTINGS));
		return saved == null ? StructureSettings.DEFAULT : saved;
	}

	private static void clear(CompoundTag tag) {
		tag.remove(FIRST);
		tag.remove(DIMENSION);
		tag.remove(REMOVE);
		tag.remove(UNTIL);
	}

	public static void choose(PlayerEntity player, ItemStack stack, StructureSettings value) {
		if (player.isSpectator() || !(stack.getItem().data instanceof ItemStructureTool)) return;
		final CompoundTag tag = stack.getOrCreateTag();
		clear(tag);
		tag.putInt(SETTINGS, value.encode());
		message(player, "choice", title(value.kind).data, title(value.tracks).data, title(value.bed).data);
	}

	@Override
	public void useWithoutResult(World world, PlayerEntity user, Hand hand) {
		final ItemStack stack = user.getStackInHand(hand);
		if (user.isSneaking()) {
			if (!world.isClient()) {
				clear(stack.getOrCreateTag());
				message(user, "cleared");
			}
		} else if (world.isClient()) {
			org.mtr.mod.screen.StructureScreen.open(hand == Hand.OFF_HAND, settings(stack.getTag()));
		}
	}

	private static boolean node(World world, BlockPos pos) {
		final Block block = world.getBlockState(pos).getBlock();
		return block.data instanceof BlockNode && ((BlockNode) block.data).transportMode == TransportMode.TRAIN;
	}

	@Nonnull
	@Override
	public ActionResult useOnBlock2(ItemUsageContext context) {
		final World world = context.getWorld();
		final BlockPos pos = context.getBlockPos();
		final PlayerEntity player = context.getPlayer();
		if (player == null || player.isSpectator()) return ActionResult.FAIL;
		final boolean lifting = player.isSneaking() && world.getBlockState(pos).getBlock().data instanceof BlockStructurePart;
		if (!lifting && !node(world, pos)) return ActionResult.PASS;
		if (world.isClient()) return ActionResult.SUCCESS;
		if (!player.isCreative() || !world.canPlayerModifyAt(player, pos)) {
			message(player, "creative");
			return ActionResult.SUCCESS;
		}
		final CompoundTag tag = context.getStack().getOrCreateTag();
		final String dimension = Init.getWorldId(world);
		if (!dimension.equals(tag.getString(DIMENSION))) clear(tag);
		if (lifting) {
			final long run = StructureConstruction.run(world, pos);
			final boolean confirmed = run != 0 && tag.getLong(REMOVE) == run && tag.getLong(UNTIL) >= world.getTime();
			clear(tag);
			if (confirmed) {
				final StructureConstruction works = new StructureConstruction(world, player);
				report(player, works, works.remove(pos, run));
			} else if (run != 0) {
				tag.putString(DIMENSION, dimension);
				tag.putLong(REMOVE, run);
				tag.putLong(UNTIL, world.getTime() + 140);
				message(player, "confirm");
			} else message(player, "invalid");
		} else if (tag.contains(FIRST)) {
			final BlockPos first = BlockPos.fromLong(tag.getLong(FIRST));
			clear(tag);
			if (first.asLong() == pos.asLong()) message(player, "cleared");
			else survey(world, player, first, pos, settings(tag));
		} else {
			clear(tag);
			tag.putString(DIMENSION, dimension);
			tag.putLong(FIRST, pos.asLong());
			message(player, "first", pos.toShortString());
		}
		return ActionResult.SUCCESS;
	}

	private static void survey(World world, PlayerEntity player, BlockPos a, BlockPos b, StructureSettings settings) {
		final SignalNetwork network = Init.getSignalNetwork(world);
		final MinecraftServer server = world.getServer();
		if (server == null || network == null || !node(world, a) || !world.canPlayerModifyAt(player, a)) {
			message(player, "invalid");
			return;
		}
		final Position from = Init.blockPosToPosition(a), to = Init.blockPosToPosition(b);
		network.run(() -> {
			final StructureSurvey.Plan plan = network.planStructure(from, to, settings);
			final Collection<StructureFootprint.Column> footprint = StructureFootprint.survey(plan.spans);
			server.execute(() -> {
				if (!player.isAlive() || player.getEntityWorld().data != world.data || player.isSpectator() || !player.isCreative()) return;
				if (plan.failure != null) {
					message(player, plan.failure.name().toLowerCase(Locale.ROOT));
				} else if (!node(world, a) || !node(world, b) || !world.canPlayerModifyAt(player, a) || !world.canPlayerModifyAt(player, b)) {
					message(player, "invalid");
				} else {
					final StructureConstruction works = new StructureConstruction(world, player);
					final StructureConstruction.Result result = works.build(plan.spans, footprint);
					if (result == StructureConstruction.Result.OBSTRUCTED && !settings.tunnel() && settings.bridgeStart == StructureSettings.BridgeStart.ELEVATED) {
						message(player, "bridge_obstruction", works.conflict());
					} else {
						report(player, works, result);
					}
				}
			});
		});
	}

	private static void report(PlayerEntity player, StructureConstruction works, StructureConstruction.Result result) {
		final String key = result.name().toLowerCase(Locale.ROOT);
		if (result == StructureConstruction.Result.BUILT) message(player, key, works.excavated());
		else message(player, key, works.conflict());
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable World world, List<MutableText> tooltip, TooltipContext options) {
		final CompoundTag tag = stack.getTag();
		final StructureSettings value = settings(tag);
		tooltip.add(text("choice", title(value.kind).data, title(value.tracks).data, title(value.bed).data).formatted(TextFormatting.AQUA));
		if (value.tunnel()) {
			tooltip.add(text("ends", title(value.start).data, title(value.end).data, title(value.clearance).data).formatted(TextFormatting.GRAY));
		} else {
			tooltip.add(text("supports", title(value.pier).data, value.interval).formatted(TextFormatting.GRAY));
			tooltip.add(text("bridge_origin", title(value.bridgeStart).data).formatted(TextFormatting.GRAY));
		}
		if (value.open != StructureSettings.Open.CLOSED) tooltip.add(title(value.open).formatted(TextFormatting.YELLOW));
		if (tag != null && tag.contains(FIRST)) tooltip.add(text("first", BlockPos.fromLong(tag.getLong(FIRST)).toShortString()).formatted(TextFormatting.GOLD));
		for (String key : new String[]{"configure", "survey", "cancel", "lift"}) tooltip.add(text(key).formatted(TextFormatting.GRAY));
	}
}
