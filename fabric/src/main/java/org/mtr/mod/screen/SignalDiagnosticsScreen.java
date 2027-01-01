package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockVictorianSignal;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;
import org.mtr.mod.packet.PacketSignalDiagnostics;
import org.mtr.mod.packet.PacketSignalDiagnostics.Response;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** A read-only inspector. The signal's ordinary ten-tick sample also answers this screen's request. */
public final class SignalDiagnosticsScreen extends MTRScreenBase implements IGui {

	private static final String KEY = "gui.mtr.signal_diagnostics_";
	private static final int GOLD = 0xFFFFCF69, SKY = 0xFF96D9FF;
	private static final int ROW = 12, DETAILS_TOP = 86;
	private static long nextRequest;

	private final BlockPos pos;
	private final boolean back;
	private final MutableText faceLabel;
	private final List<Field> fields = new ArrayList<>();
	private int top, left, formWidth, labelWidth, rows, scroll, ticks;
	private ButtonWidgetExtension up, down, toggle;
	private boolean expanded = true, timedOut;
	private String dimension;
	private ConfigurableSignalEntity signal;
	private SignalRouteSource source;
	@Nullable private BlockPos localNode;
	private long pending, token;
	@Nullable private Response sample;

	SignalDiagnosticsScreen(SignalRouteScreen parent, BlockPos pos, boolean back, MutableText faceLabel) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.faceLabel = faceLabel;
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
	}

	void initWidgets() {
		formWidth = Math.min(width - 2 * TEXT_PADDING, 480);
		left = (width - formWidth) / 2;
		labelWidth = Math.min(formWidth / 3, 114);
		rows = Math.min(18, (height - DETAILS_TOP - 30) / ROW);
		top = (height - DETAILS_TOP - rows * ROW - 26) / 2;
		final int y = top + DETAILS_TOP + rows * ROW + 4;
		final int half = (formWidth - 2) / 2;
		up = button(left, y, SQUARE_SIZE, TextHelper.literal("↑"), () -> scroll(-rows));
		down = button(left + half - SQUARE_SIZE, y, SQUARE_SIZE, TextHelper.literal("↓"), () -> scroll(rows));
		toggle = button(left + SQUARE_SIZE + 2, y, half - 2 * SQUARE_SIZE - 4, text("details"), () -> {
			expanded = !expanded;
			scroll(0);
		});
		button(left + half + 2, y, half, TextHelper.translatable("gui.done"), this::onClose2);
		updateFields();
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable(KEY + key, args);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	@Nullable
	private ConfigurableSignalEntity target() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (player == null || world == null || player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 ||
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null || !new World(world.data).isRegionLoaded(pos, pos)) return null;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity == null || !(entity.data instanceof ConfigurableSignalEntity)) return null;
		final ConfigurableSignalEntity current = (ConfigurableSignalEntity) entity.data;
		return current.isRemoved2() || back && !current.isDoubleSided ? null : current;
	}

	@Override
	public void tick2() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ConfigurableSignalEntity current = target();
		if (current == null || signal != null && (signal != current || token != current.getEditToken())) {
			client.openScreen(null);
			return;
		}
		if (current.getEditToken() == 0) return;
		if (signal == null) {
			signal = current;
			token = current.getEditToken();
			dimension = Init.getWorldId(new World(client.getWorldMapped().data));
		}
		final BlockPos node = current.getRenderNode(new World(client.getWorldMapped().data), back);
		if (!Objects.equals(localNode, node) || !current.getRouteSource(back).equals(source) || sample != null && !configurationMatches(sample)) {
			localNode = node;
			source = current.getRouteSource(back);
			sample = null;
			pending = 0;
		}
		if (++ticks >= 40) {
			timedOut = true;
			pending = 0;
			sample = null;
		}
		if (pending == 0 && (sample == null || ticks >= 10)) {
			ticks = 0;
			pending = ++nextRequest;
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSignalDiagnostics(pos, back, dimension, token, pending));
		}
	}

	public static void receive(Response reply) {
		final Screen screen = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (screen != null && screen.data instanceof SignalDiagnosticsScreen) ((SignalDiagnosticsScreen) screen.data).accept(reply);
	}

	private boolean configurationMatches(Response reply) {
		return source.equals(signal.getRouteSource(back)) && reply.current(source, signal.getSignalColors(back), signal.getOutputRedstone());
	}

	private void accept(Response reply) {
		if (!reply.target.matches(pos, back, dimension, token, pending) || target() != signal || token != signal.getEditToken()) return;
		pending = 0;
		if (!configurationMatches(reply)) return;
		sample = reply;
		timedOut = false;
		updateFields();
	}

	private void updateFields() {
		fields.clear();
		if (sample != null) {
			field("node", location(sample.node, sample.junction == null ? sample.junctionName : ""));
			field("filter", sample.filter == 0 ? text("all").getString() : SignalPathText.dyes(sample.filter));
			field("source", text(sample.junction == null ? "local" : sample.manual ? "manual" : "linked").getString());
			if (sample.junction != null) {
				field("approach", location(sample.approach, ""));
				field("junction", location(sample.junction, sample.junctionName));
			} else if (sample.split != null) {
				field("junction", location(sample.split, sample.splitName));
			}
			field(sample.train.isEmpty() ? "train" : sample.passing ? "passing" : "approaching", IGui.formatStationName(sample.train));
			field("destination", IGui.formatStationName(sample.destination));
			field("exit", location(sample.exit, sample.exitName));
			field("attached", SignalPathText.dyes(sample.connectors));
			field(sample.manual ? "label" : "connector", SignalPathText.dyes(SignalPaths.bit(sample.route)));
		}
		scroll(0);
	}

	private static String location(@Nullable BlockPos pos, String name) {
		if (pos == null) return "";
		final String coordinates = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
		return name.isEmpty() ? coordinates : name + " (" + coordinates + ")";
	}

	private void field(String key, String value) {
		String label = text(key).getString();
		for (OrderedText line : GraphicsHolder.wrapLines(TextHelper.literal(value.isEmpty() ? "—" : value), formWidth - labelWidth)) {
			fields.add(new Field(label, line));
			label = "";
		}
	}

	private void scroll(int amount) {
		scroll = Math.max(0, Math.min(fields.size() - rows, scroll + amount));
		up.active = expanded && scroll > 0;
		down.active = expanded && scroll + rows < fields.size();
		toggle.setMessage2(new Text(TextHelper.literal((expanded ? "− " : "+ ") + text("details").getString()).data));
	}

	@Override
	public boolean mouseScrolled2(double mouseX, double mouseY, double amount) {
		if (expanded) scroll((int) -Math.signum(amount));
		return true;
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		line(graphics, text("title", faceLabel.getString()), 2, ARGB_WHITE);
		if (sample == null) {
			line(graphics, text(timedOut ? "timeout" : "waiting"), 44, GOLD);
			return;
		}
		final SignalLightDisplay visible = signal.getLightDisplay(back);
		final boolean waiting = signal.isWaitingForPath(back);
		final SignalAppearance.State state = waiting || visible.isHeldAtStop() ? SignalAppearance.State.STOP : SignalAppearance.State.forDistance(sample.distance);
		final String redstone = sample.redstone < 0 ? text("off").getString() : SignalAppearanceScreen.stateName(SignalAppearance.State.forDistance(sample.redstone)).getString();
		final String displayed = visible.isExtinguished() ? text("cbtc_dark").getString() : SignalAppearanceScreen.stateName(state).getString();
		line(graphics, text("state", displayed, redstone), 16, SKY);
		final SignalProfiles profiles = signal.getProfiles(back);
		final SignalAppearance appearance = profiles.forDisplay(sample.route, waiting);
		line(graphics, waiting ? text("waiting_path") : profiles.hasOverride(sample.route) ? text("custom", SignalPathText.dyes(SignalPaths.bit(sample.route))) : TextHelper.translatable("gui.mtr.signal_face_default"), 30, ARGB_WHITE);
		lamps(graphics, appearance, state, null, 44);
		if (sample.node != null || waiting) lamps(graphics, appearance, state, visible, 57);
		final boolean resolved = sample.reason == SignalNetwork.Reason.RESOLVED;
		line(graphics, text("reason_" + sample.reason.name().toLowerCase(Locale.ROOT)), 71, resolved ? ARGB_LIGHT_GRAY : GOLD);
		if (!expanded) return;
		for (int i = scroll; i < fields.size() && i < scroll + rows; i++) {
			final Field field = fields.get(i);
			final int y = top + DETAILS_TOP + (i - scroll) * ROW;
			graphics.drawText(field.label, left, y, ARGB_LIGHT_GRAY, false, GraphicsHolder.getDefaultLight());
			graphics.drawText(field.value, left + labelWidth, y, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		}
	}

	private void lamps(GraphicsHolder graphics, SignalAppearance appearance, SignalAppearance.State state, @Nullable SignalLightDisplay display, int y) {
		final int count = appearance.layout.lampCount;
		final int columns = count + (appearance.layout == SignalAppearance.Layout.VR_INDICATOR ? 1 : 0);
		final int pitch = Math.min(64, (formWidth - 68) / columns);
		final int start = width / 2 + 34 - pitch * columns / 2;
		SignalPathText.line(graphics, text(display == null ? "target" : "visible").getString(), start - 34, top + y, 62, ARGB_LIGHT_GRAY);
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		for (int i = 0; i < count; i++) {
			final int x = start + pitch * i;
			final int rgb = display == null ? appearance.getColor(state, i) : display.getColor(i);
			drawing.drawRectangle(x, top + y, x + 8, top + y + 8, ARGB_LIGHT_GRAY);
			drawing.drawRectangle(x + 1, top + y + 1, x + 7, top + y + 7, rgb == SignalAppearance.UNLIT ? ARGB_BACKGROUND : ARGB_BLACK | rgb);
		}
		drawing.finishDrawingRectangle();
		for (int i = 0; i < count; i++) {
			final int rgb = display == null ? appearance.getColor(state, i) : display.getColor(i);
			final String color = rgb == SignalAppearance.UNLIT ? TextHelper.translatable("gui.mtr.lamp_unlit").getString() : String.format(Locale.ROOT, "#%06X", rgb);
			SignalPathText.line(graphics, color, start + pitch * i + pitch / 2 + 4, top + y, pitch - 13, ARGB_WHITE);
		}
		if (appearance.layout == SignalAppearance.Layout.VR_INDICATOR && (display == null || BlockVictorianSignal.isExtended(signal.getCachedState2()))) {
			final String left = display == null ? appearance.getLeftDisplay(state) : display.getLeftDisplay();
			final String right = display == null ? appearance.getRightDisplay(state) : display.getRightDisplay();
			final String boxes = "[" + (left.isEmpty() ? "—" : left) + "  " + (right.isEmpty() ? "—" : right) + "]";
			SignalPathText.line(graphics, boxes, start + pitch * count + pitch / 2, top + y, pitch, ARGB_WHITE);
		}
	}

	private void line(GraphicsHolder graphics, MutableText text, int y, int color) {
		SignalPathText.line(graphics, text.getString(), width / 2, top + y, formWidth, color);
	}

	private static final class Field {
		final String label;
		final OrderedText value;

		Field(String label, OrderedText value) {
			this.label = label;
			this.value = value;
		}
	}
}
