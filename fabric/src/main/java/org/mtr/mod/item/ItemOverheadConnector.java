package org.mtr.mod.item;

import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mapping.mapper.ItemExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockOverhead;
import org.mtr.mod.block.BlockOverheadSection;
import org.mtr.mod.block.OverheadConstruction;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.overhead.OverheadLayout;
import org.mtr.mod.overhead.OverheadSupport.GantryTracks;
import org.mtr.mod.overhead.OverheadSupport.Mode;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/** Two rail nodes survey a run. Two support blocks link directly. The mode,
 * first selection and viewing direction are specific to the held tool. */
public final class ItemOverheadConnector extends ItemExtension {

	private static final String POSITION = ItemBlockClickingBase.TAG_POS;
	private static final String DIMENSION = "overhead_dimension";
	private static final String MANUAL = "overhead_manual";
	private static final String YAW = "overhead_yaw";
	private static final String MODE = "overhead_mode";
	private static final String RIGHT = "overhead_right";
	private static final String TRACKS = "overhead_gantry_tracks";

	public ItemOverheadConnector(ItemSettings settings) {
		super(settings.maxCount(1));
	}

	public static Mode mode(@Nullable CompoundTag tag) {
		return Mode.values()[tag == null ? 0 : Math.floorMod(tag.getInt(MODE), Mode.values().length)];
	}

	public static boolean right(@Nullable CompoundTag tag) {
		return tag != null && tag.getBoolean(RIGHT);
	}

	public static GantryTracks tracks(@Nullable CompoundTag tag) {
		return tag == null ? GantryTracks.AUTO : GantryTracks.fromCount(tag.getInt(TRACKS));
	}

	private static MutableText layout(@Nullable CompoundTag tag) {
		if (mode(tag) != Mode.GANTRY) return text(mode(tag).id);
		final GantryTracks choice = tracks(tag);
		return choice == GantryTracks.AUTO ? text("gantry_auto") : text("gantry_count", choice.count);
	}

	public static void choose(PlayerEntity player, ItemStack stack, Mode choice, boolean right, GantryTracks tracks) {
		if (player.isSpectator() || !(stack.getItem().data instanceof ItemOverheadConnector)) return;
		final CompoundTag tag = stack.getOrCreateTag();
		clear(tag);
		tag.putInt(MODE, choice.ordinal());
		tag.putBoolean(RIGHT, right);
		tag.putInt(TRACKS, tracks.count);
		status(player, "choice", layout(tag).data, text(right ? "right" : "left").data);
	}

	private static void clear(CompoundTag tag) {
		tag.remove(POSITION);
		tag.remove(DIMENSION);
		tag.remove(MANUAL);
		tag.remove(YAW);
	}

	public static MutableText text(String key, Object... values) {
		return TextHelper.translatable("gui.mtr.overhead_" + key, values);
	}

	private static void status(PlayerEntity player, String key, Object... values) {
		player.sendMessage(new Text(text(key, values).data), true);
	}

	@Override
	public void useWithoutResult(World world, PlayerEntity user, Hand hand) {
		final ItemStack stack = user.getStackInHand(hand);
		if (user.isSneaking()) {
			if (!world.isClient()) {
				clear(stack.getOrCreateTag());
				status(user, "cleared");
			}
		} else if (world.isClient()) {
			org.mtr.mod.screen.OverheadScreen.open(hand == Hand.OFF_HAND, mode(stack.getTag()), right(stack.getTag()), tracks(stack.getTag()));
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
		final PlayerEntity player = context.getPlayer();
		if (player == null || player.isSpectator()) return ActionResult.FAIL;
		final BlockPos clicked = context.getBlockPos();
		final BlockPos root = BlockOverheadSection.root(new BlockView(world.data), clicked);
		if (root == null && !node(world, clicked)) return ActionResult.PASS;
		if (world.isClient()) return ActionResult.SUCCESS;
		final BlockPos pos = root == null ? clicked : root;
		if (!world.canPlayerModifyAt(player, pos) || !world.canPlayerModifyAt(player, clicked)) {
			status(player, "protected");
			return ActionResult.FAIL;
		}
		if (root != null) {
			final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, root);
			if (entity == null) return ActionResult.FAIL;
			if (!entity.support().kind.isWired()) {
				status(player, "unwired");
				return ActionResult.SUCCESS;
			}
		}
		final CompoundTag tag = context.getStack().getOrCreateTag();
		final String dimension = Init.getWorldId(world);
		if (tag.contains(POSITION) && dimension.equals(tag.getString(DIMENSION)) && tag.getBoolean(MANUAL) == (root != null)) {
			final BlockPos first = BlockPos.fromLong(tag.getLong(POSITION));
			final float yaw = (float) tag.getDouble(YAW);
			clear(tag);
			if (first.asLong() == pos.asLong()) {
				status(player, "cleared");
			} else if (root != null) {
				final OverheadConstruction works = new OverheadConstruction(world, player);
				report(player, works, works.manual(first, pos, player.isSneaking()));
			} else {
				survey(world, player, first, pos, mode(tag), right(tag), yaw, tracks(tag));
			}
		} else {
			clear(tag);
			tag.putLong(POSITION, pos.asLong());
			tag.putString(DIMENSION, dimension);
			tag.putBoolean(MANUAL, root != null);
			tag.putDouble(YAW, EntityHelper.getYaw(new Entity(player.data)));
			if (root == null) status(player, "node", layout(tag).data, text(right(tag) ? "right" : "left").data);
			else status(player, "support");
		}
		return ActionResult.SUCCESS;
	}

	private static void survey(World world, PlayerEntity player, BlockPos from, BlockPos to, Mode mode, boolean right, float yaw, GantryTracks tracks) {
		if (!player.isCreative() || player.isSpectator()) {
			status(player, "creative");
			return;
		}
		final SignalNetwork network = Init.getSignalNetwork(world);
		final MinecraftServer server = world.getServer();
		if (network == null || server == null || !Float.isFinite(yaw)) {
			status(player, "invalid");
			return;
		}
		final org.mtr.core.data.Position start = Init.blockPosToPosition(from);
		final org.mtr.core.data.Position end = Init.blockPosToPosition(to);
		network.run(() -> {
			final OverheadLayout.Plan plan = network.planOverhead(start, end, mode, right, yaw, tracks);
			server.execute(() -> {
				if (!player.isAlive() || player.getEntityWorld().data != world.data || player.isSpectator() || !player.isCreative()) return;
				if (plan.failure != null) {
					if (plan.failure == OverheadLayout.Failure.NO_PARALLEL && mode == Mode.GANTRY && tracks != GantryTracks.AUTO) {
						status(player, "missing_tracks", tracks.count);
					} else status(player, plan.failure.name().toLowerCase(Locale.ROOT));
					return;
				}
				if (!node(world, from) || !node(world, to) || !world.canPlayerModifyAt(player, from) || !world.canPlayerModifyAt(player, to)) {
					status(player, "invalid");
					return;
				}
				final OverheadConstruction works = new OverheadConstruction(world, player);
				report(player, works, works.build(plan));
			});
		});
	}

	private static void report(PlayerEntity player, OverheadConstruction works, OverheadConstruction.Result result) {
		final String key = result.name().toLowerCase(Locale.ROOT);
		if (result == OverheadConstruction.Result.BUILT) status(player, key, works.count(), works.linkCount());
		else if (result == OverheadConstruction.Result.OBSTRUCTED) status(player, key, works.conflict() == null ? "" : works.conflict().toShortString());
		else status(player, key);
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable World world, List<MutableText> tooltip, TooltipContext options) {
		final CompoundTag tag = stack.getTag();
		tooltip.add(text("choice", layout(tag).data, text(right(tag) ? "right" : "left").data).formatted(TextFormatting.AQUA));
		if (tag != null && tag.contains(POSITION)) {
			tooltip.add(text("selected", BlockPos.fromLong(tag.getLong(POSITION)).toShortString()).formatted(TextFormatting.GOLD));
		}
		for (String line : new String[]{"open", "auto", "link", "unlink", "cancel"}) {
			tooltip.add(text(line).formatted(TextFormatting.GRAY));
		}
	}
}
