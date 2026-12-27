package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;
import org.mtr.mod.data.SignalBrush.Result;
import org.mtr.mod.item.ItemBrush;
import org.mtr.mod.packet.PacketSignalBrush;
import org.mtr.mod.packet.PacketSignalBrush.Action;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Objects;

import static org.mtr.mod.data.SignalProfiles.DEFAULT_ROUTE;
import static org.mtr.mod.data.SignalProfiles.DYE_COLORS;

public final class SignalBrushScreen extends MTRScreenBase implements IGui {

	private static long nextId;
	private final BlockPos pos;
	private final boolean back, offHand, shortcut;
	private final String dimension;
	private final long token;
	private final int faceVersion, brushVersion;
	private final SignalRouteSource source;
	@Nullable private final SignalRouteScreen routes;
	private final SignalAppearance.Layout layout;
	@Nullable private final SignalBrush path, face;
	private String currentName = "", copiedName = "";
	private int left, top, formWidth, selected = -1, ticks;
	private long pending;
	private boolean reviewing, started;
	private Result status = Result.READY;
	private ButtonWidgetExtension previous, next, copyPath, copyFace, copyFull, pastePath, review, pasteFace, pasteFull, cancel;

	public static void open(BlockPos pos, boolean back) {
		final ClientPlayerEntity player = MinecraftClient.getInstance().getPlayerMapped();
		if (player != null) open(pos, back, !(player.getMainHandStack().getItem().data instanceof ItemBrush), false);
	}

	public static void confirm(BlockPos pos, boolean back, boolean offHand) {
		open(pos, back, offHand, true);
	}

	private static void open(BlockPos pos, boolean back, boolean offHand, boolean shortcut) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (world == null || player == null) return;
		final BlockEntity block = world.getBlockEntity(pos);
		if (block == null || !(block.data instanceof ConfigurableSignalEntity)) return;
		final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) block.data;
		final ItemStack brush = offHand ? player.getOffHandStack() : player.getMainHandStack();
		if (back && !signal.isDoubleSided || !(brush.getItem().data instanceof ItemBrush)) return;
		client.openScreen(new Screen(new SignalBrushScreen(shortcut ? null : client.getCurrentScreenMapped(), pos, back, offHand, shortcut,
				Init.getWorldId(new World(world.data)), signal.getEditToken(), signal.getProfiles(back), signal.getRouteSource(back),
				PacketSignalBrush.version(signal, back), brush.getTag())));
	}

	SignalBrushScreen(@Nullable Screen parent, BlockPos pos, boolean back, boolean offHand, boolean shortcut, String dimension, long token,
					  SignalProfiles profiles, SignalRouteSource source, int version, @Nullable CompoundTag tag) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.offHand = offHand;
		this.shortcut = shortcut;
		this.dimension = dimension;
		this.token = token;
		this.source = source;
		routes = parent != null && parent.data instanceof SignalRouteScreen ? (SignalRouteScreen) parent.data : null;
		layout = profiles.get(DEFAULT_ROUTE).layout;
		faceVersion = version;
		brushVersion = Objects.hashCode(tag);
		path = SignalBrush.readPath(tag, layout);
		face = SignalBrush.readFace(tag);
		reviewing = shortcut;
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
		if (!started) {
			started = true;
			send(Action.INSPECT, DEFAULT_ROUTE);
		}
	}

	void initWidgets() {
		formWidth = Math.min(width - TEXT_PADDING * 2, 420);
		left = (width - formWidth) / 2;
		top = (height - 220) / 2;
		final int half = formWidth / 2 - 1;
		previous = button(0, 44, 20, TextHelper.literal("<"), () -> step(-1));
		next = button(formWidth - 20, 44, 20, TextHelper.literal(">"), () -> step(1));
		copyPath = button(22, 44, formWidth - 44, text("one"), () -> send(Action.COPY_PATH, selected < 0 ? DEFAULT_ROUTE : DYE_COLORS[selected]));
		copyFace = button(0, 66, half, text("face"), () -> send(Action.COPY_FACE, DEFAULT_ROUTE));
		copyFull = button(half + 2, 66, half, text("full"), () -> send(Action.COPY_FULL, DEFAULT_ROUTE));
		pastePath = button(0, 108, formWidth, path == null ? text("no_path") : text("paste_path", pathName(path.path)), () -> {
			if (path != null) send(Action.PASTE_PATH, path.path);
		});
		review = button(0, 130, formWidth, face == null ? text("no_face") : text("review", face.overrides), () -> {
			reviewing = true;
			refresh();
		});
		pasteFace = button(0, 118, formWidth, text("replace_face"), () -> send(Action.PASTE_FACE, DEFAULT_ROUTE));
		pasteFull = button(0, 140, formWidth, text("replace_full"), () -> send(Action.PASTE_FULL, DEFAULT_ROUTE));
		cancel = button(0, 200, formWidth, TextHelper.translatable("gui.cancel"), this::onClose2);
		refresh();
	}

	private ButtonWidgetExtension button(int x, int y, int w, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, w, SQUARE_SIZE, label, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void step(int delta) {
		selected = Math.floorMod(selected + 1 + delta, DYE_COLORS.length + 1) - 1;
		refresh();
	}

	private void refresh() {
		final boolean enabled = pending == 0 && status != Result.STALE;
		previous.visible = next.visible = copyPath.visible = copyFace.visible = copyFull.visible = pastePath.visible = review.visible = !reviewing;
		copyPath.setMessage2(new Text(text("copy_path", pathName(selected < 0 ? DEFAULT_ROUTE : DYE_COLORS[selected])).data));
		copyPath.active = copyFace.active = copyFull.active = enabled;
		pastePath.active = enabled && path != null;
		review.active = enabled && face != null;
		pasteFace.visible = reviewing && face != null;
		pasteFace.active = enabled && face != null && face.compatible(layout);
		pasteFull.visible = reviewing && face != null && face.source != null;
		pasteFull.active = pasteFace.active && dimension.equals(face.dimension) && status == Result.READY;
		cancel.setMessage2(new Text(TextHelper.translatable(reviewing && !shortcut ? "gui.back" : "gui.cancel").data));
	}

	private void send(Action action, int color) {
		ticks = 0;
		pending = ++nextId;
		refresh();
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSignalBrush(pending, token, dimension, pos, back, offHand, faceVersion, brushVersion, action, color));
	}

	public static void receive(long request, Result result, String current, String copied) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final Screen screen = client.getCurrentScreenMapped();
		if (screen == null || !(screen.data instanceof SignalBrushScreen)) return;
		final SignalBrushScreen editor = (SignalBrushScreen) screen.data;
		if (request == 0 || request != editor.pending) return;
		editor.pending = 0;
		if (result == Result.COPIED || result == Result.APPLIED) {
			final ClientPlayerEntity player = client.getPlayerMapped();
			if (player != null) player.sendMessage(new Text(message(result).data), true);
			client.openScreen(null);
			return;
		}
		if (result == Result.READY) {
			editor.currentName = current;
			editor.copiedName = copied;
		}
		editor.status = result;
		editor.refresh();
	}

	@Override
	public void tick2() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientPlayerEntity player = client.getPlayerMapped();
		final ClientWorld world = client.getWorldMapped();
		final BlockEntity block = world == null ? null : world.getBlockEntity(pos);
		if (player == null || world == null || !dimension.equals(Init.getWorldId(new World(world.data))) || block == null ||
				!(block.data instanceof ConfigurableSignalEntity) || ((ConfigurableSignalEntity) block.data).getEditToken() != token ||
				player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 ||
				!((offHand ? player.getOffHandStack() : player.getMainHandStack()).getItem().data instanceof ItemBrush)) {
			client.openScreen(null);
		} else if (pending != 0 && ++ticks > 120) {
			receive(pending, Result.STALE, "", "");
		}
	}

	@Override
	public void onClose2() {
		if (status == Result.STALE || pending != 0) MinecraftClient.getInstance().openScreen(null);
		else if (reviewing && !shortcut) {
			reviewing = false;
			refresh();
		} else super.onClose2();
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.signal_brush_" + key, args);
	}

	private static MutableText message(Result result) {
		return text(result.name().toLowerCase(Locale.ROOT));
	}

	private static String pathName(int color) {
		return color == DEFAULT_ROUTE ? TextHelper.translatable("gui.mtr.signal_face_default").getString() : SignalPathText.dyes(SignalPaths.bit(color));
	}

	private static String coords(BlockPos node) {
		return SignalPathText.coordinates(Init.blockPosToPosition(node));
	}

	private static String layoutName(SignalAppearance.Layout layout) {
		return TextHelper.translatable("gui.mtr.signal_preset_" + layout.name().toLowerCase(Locale.ROOT)).getString();
	}

	private static String route(SignalRouteSource source, String name) {
		return source.junction == null ? TextHelper.translatable("gui.mtr.signal_source_local").getString() :
				text(source.manual ? "labels" : "connectors", SignalPathText.named(name, coords(source.junction))).getString();
	}

	private void line(GraphicsHolder graphics, String label, int y, int color) {
		SignalPathText.line(graphics, label, width / 2, top + y, formWidth, color);
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final String side = TextHelper.translatable(back ? "gui.mtr.signal_back_face" : "gui.mtr.signal_front_face").getString();
		line(graphics, text(reviewing ? "target" : "at", side, coords(pos)).getString() + " · " + layoutName(layout), 1, ARGB_WHITE);
		line(graphics, route(source, currentName), 14, ARGB_LIGHT_GRAY);
		Result warning = status;
		if (reviewing) {
			if (face == null) warning = Result.INVALID;
			else {
				line(graphics, text("replace", face.overrides).getString(), 35, 0xFFFFCF69);
				line(graphics, text("hidden").getString() + " · " + layoutName(face.layout), 49, ARGB_WHITE);
				if (face.source != null) {
					line(graphics, route(face.source, copiedName), 71, ARGB_WHITE);
					if (face.source.approach != null) line(graphics, text("from", coords(face.source.approach)).getString(), 85, ARGB_LIGHT_GRAY);
					line(graphics, text("choices", face.source.choices.size()).getString(), 99, ARGB_LIGHT_GRAY);
				}
				if (warning == Result.READY) {
					if (!face.compatible(layout)) warning = Result.LAYOUT;
					else if (face.source != null && !dimension.equals(face.dimension)) warning = Result.DIMENSION;
				}
			}
		} else {
			final int color = selected < 0 ? DEFAULT_ROUTE : DYE_COLORS[selected];
			line(graphics, text("copy").getString() + (routes == null ? "" : " · " + routes.pathTitle(color)), 32, ARGB_WHITE);
			line(graphics, text("paste").getString(), 96, ARGB_WHITE);
		}
		if (pending != 0) line(graphics, TextHelper.translatable("gui.mtr.signal_junction_loading").getString(), 171, ARGB_WHITE);
		else if (warning != Result.READY) line(graphics, message(warning).getString(), 171, 0xFFFFCF69);
		else line(graphics, text(reviewing ? "preserve" : "shortcut").getString(), 171, ARGB_LIGHT_GRAY);
		if (reviewing && pasteFace.active) line(graphics, text("keep").getString(), 185, ARGB_LIGHT_GRAY);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
