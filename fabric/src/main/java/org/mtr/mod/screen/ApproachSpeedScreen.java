package org.mtr.mod.screen;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.ApproachSpeedOptions;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.packet.PacketApproachSpeed;
import org.mtr.mod.render.SignalHighlight;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Edits one direction of the brushed rail, from the far endpoint towards the clicked node. */
public final class ApproachSpeedScreen extends MTRScreenBase implements IGui {

	private static final int GOLD = 0xFFFFCF69;
	private static final int TAB_HEIGHT = SQUARE_SIZE + TEXT_PADDING;
	private static final int EXIT_Y = 72;
	private final String dimension;
	private final BlockPos node;
	private final Position from;
	private final List<Position> exits = new ArrayList<>();
	private int left, top, span, ticks;
	private long pending;
	private boolean medium;
	private ButtonWidgetExtension approachTab, mediumTab, previous, next, save, reset, preview;
	@Nullable private TextFieldWidgetExtension speed;
	@Nullable private ApproachSpeedOptions options;
	@Nullable private Position selected;
	@Nullable private String warning;

	ApproachSpeedScreen(RailModifierScreen parent, String dimension, BlockPos node, Position from) {
		super(parent);
		this.dimension = dimension;
		this.node = node;
		this.from = from;
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
		// Keep the field and its draft across window resizes.
		if (speed == null) {
			speed = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 10, TextCase.DEFAULT, "", "");
			speed.setChangedListener2(value -> {
				warning = null;
				refresh();
			});
		}
		IDrawing.setPositionAndWidth(speed, left + span / 4 + 2, top + 108, span / 4 - TEXT_FIELD_PADDING);
		addChild(new ClickableWidget(speed));
		if (options == null && pending == 0) send(PacketApproachSpeed.read(dimension, node, from));
	}

	void initWidgets() {
		span = Math.min(400, width - 2 * TEXT_PADDING);
		left = (width - span) / 2;
		top = Math.max(0, (height - 202 - TAB_HEIGHT) / 2) + TAB_HEIGHT;
		approachTab = button(0, -TAB_HEIGHT, span / 2 - 1, text("approach"), () -> tab(false));
		mediumTab = button(span / 2 + 1, -TAB_HEIGHT, span / 2 - 1, text("medium"), () -> tab(true));
		previous = button(0, EXIT_Y - TEXT_PADDING, SQUARE_SIZE, TextHelper.literal("<"), () -> step(-1));
		next = button(span - SQUARE_SIZE, EXIT_Y - TEXT_PADDING, SQUARE_SIZE, TextHelper.literal(">"), () -> step(1));
		save = button(span / 2 + 1, 108, span / 4 - 2, text("save"), () -> {
			if (save.active) set(inputSpeed());
		});
		reset = button(span * 3 / 4 + 1, 108, span / 4 - 1, text(medium ? "disable" : "reset"), () -> {
			if (reset.active) set(0);
		});
		preview = button(0, 182, span / 2 - 1, TextHelper.translatable("gui.mtr.signal_paths_preview"), this::highlight);
		button(span / 2 + 1, 182, span / 2 - 1, TextHelper.translatable("gui.done"), this::onClose2);
		refresh();
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, width, SQUARE_SIZE, label, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.approach_speed_" + key, args);
	}

	private void tab(boolean medium) {
		if (pending != 0 || this.medium == medium) return;
		this.medium = medium;
		reset.setMessage2(new Text(text(medium ? "disable" : "reset").data));
		warning = null;
		showSelection();
	}

	private void highlight() {
		if (options != null && options.names.node != null && selected != null && !SignalHighlight.start(options.names.node, false, 0, null, 0,
				Init.blockPosToPosition(options.names.node), options.approach, Collections.singletonList(selected), SignalProfiles.DEFAULT_ROUTE, options.paths)) {
			warning = "signal_paths_outside";
		}
	}

	private void step(int delta) {
		if (medium || pending != 0 || exits.isEmpty()) return;
		warning = null;
		selected = exits.get(Math.floorMod(exits.indexOf(selected) + delta, exits.size()));
		showSelection();
	}

	private void set(int limit) {
		if (options == null || pending != 0) return;
		warning = null;
		if (medium) send(PacketApproachSpeed.setMedium(dimension, node, from, options, limit));
		else if (selected != null) send(PacketApproachSpeed.set(dimension, node, from, options, selected, limit));
	}

	private void send(PacketApproachSpeed packet) {
		ticks = 0;
		pending = packet.requestId;
		refresh();
		InitClient.REGISTRY_CLIENT.sendPacketToServer(packet);
	}

	public void update(long requestId, ApproachSpeedOptions options, boolean rejected) {
		if (pending != requestId) return;
		pending = 0;
		this.options = options;
		exits.clear();
		if (options.base > 0 && options.names.node != null && options.approach != null) {
			exits.addAll(options.paths.colors.keySet());
			for (Position exit : options.limits.keySet()) if (!options.paths.colors.containsKey(exit)) exits.add(exit);
			Collections.sort(exits);
		}
		if (!exits.contains(selected)) selected = exits.isEmpty() ? null : exits.get(0);
		showSelection();
		warning = rejected && options.base > 0 ? "approach_speed_changed" : null;
	}

	private void showSelection() {
		final int initial = initialSpeed();
		if (speed != null) speed.setText2(initial == 0 ? "" : Integer.toString(initial));
		refresh();
	}

	// An unsaved suggestion is only a draft. The rail stays unrestricted until Save speed.
	int initialSpeed() {
		return medium && options != null && options.mediumSpeed == 0 ? Math.min(40, options.base) : savedSpeed();
	}

	private int savedSpeed() {
		if (options == null) return 0;
		if (medium) return options.mediumSpeed;
		return selected == null ? 0 : options.limits.getOrDefault(selected, 0);
	}

	// Invalid input must never turn into a reset request or silently change e.g. "4.5" into "45".
	static int parseSpeed(String input, int base) {
		long value = 0;
		for (int i = 0; i < input.length(); i++) {
			final int digit = input.charAt(i) - '0';
			if (digit < 0 || digit > 9) return 0;
			value = value * 10 + digit;
			if (value > base) return 0;
		}
		return (int) value;
	}

	private int inputSpeed() {
		return options == null || speed == null ? 0 : parseSpeed(speed.getText2(), options.base);
	}

	private void refresh() {
		final boolean available = options != null && options.base > 0;
		final boolean showEditor = available && (medium || selected != null);
		final boolean canEdit = pending == 0 && showEditor && (medium || options.paths.colors.containsKey(selected));
		approachTab.active = pending == 0 && available && medium;
		mediumTab.active = pending == 0 && available && !medium;
		previous.setVisibleMapped(!medium && exits.size() > 1);
		next.setVisibleMapped(!medium && exits.size() > 1);
		save.setVisibleMapped(showEditor);
		reset.setVisibleMapped(showEditor);
		preview.setVisibleMapped(!medium && selected != null);
		previous.active = next.active = !medium && pending == 0 && exits.size() > 1;
		preview.active = !medium && canEdit;
		reset.active = pending == 0 && savedSpeed() > 0;
		final int value = inputSpeed();
		save.active = canEdit && value > 0 && value != savedSpeed();
		if (speed != null) {
			speed.setVisible2(showEditor);
			speed.setEditable2(canEdit);
		}
	}

	@Override
	public void tick2() {
		if (speed != null) speed.tick2();
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (player == null || world == null || !dimension.equals(Init.getWorldId(new World(world.data))) ||
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null || player.getBlockPos().getManhattanDistance(new Vector3i(node.data)) > 12 ||
				!(world.getBlockState(node).getBlock().data instanceof BlockNode)) {
			client.openScreen(null);
		} else if (pending != 0 && ++ticks >= 160) {
			// A lost write reply is ambiguous. Read the current state instead of replaying the edit.
			warning = "signal_paths_timeout";
			send(PacketApproachSpeed.read(dimension, node, from));
		}
	}

	private void line(GraphicsHolder graphics, int y, MutableText text, int color) {
		SignalPathText.line(graphics, text.getString(), width / 2, top + y, y == EXIT_Y ? span - 2 * (SQUARE_SIZE + TEXT_FIELD_PADDING) : span, color);
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		line(graphics, 16, text("direction", SignalPathText.coordinates(from), SignalPathText.coordinates(Init.blockPosToPosition(node))), ARGB_WHITE);
		line(graphics, 136, text("use"), ARGB_LIGHT_GRAY);
		if (warning != null) line(graphics, 166, TextHelper.translatable("gui.mtr." + warning), GOLD);
		if (options == null || options.base == 0) {
			line(graphics, EXIT_Y, options == null ? TextHelper.translatable("gui.mtr.signal_junction_loading") : text("missing"), GOLD);
			return;
		}
		line(graphics, 0, text("title", options.base), ARGB_WHITE);
		if (medium) {
			line(graphics, 44, text("condition"), GOLD);
			line(graphics, 60, text("path"), ARGB_LIGHT_GRAY);
			line(graphics, 92, options.mediumSpeed == 0 ? text("off") : text("enabled", options.mediumSpeed), 0xFF96D9FF);
			line(graphics, 149, text("hold"), ARGB_LIGHT_GRAY);
			renderInput(graphics, true);
			return;
		}
		if (options.names.node == null || options.approach == null) {
			line(graphics, 48, text("copy"), GOLD);
			line(graphics, EXIT_Y, text("return"), ARGB_WHITE);
			line(graphics, 98, text("medium_hint"), ARGB_LIGHT_GRAY);
			return;
		}
		final String junction = SignalPathText.named(options.names.junction, SignalPathText.coordinates(Init.blockPosToPosition(options.names.node)));
		line(graphics, 36, text(options.limits.isEmpty() ? "brush" : "linked", junction), GOLD);
		line(graphics, 50, TextHelper.translatable("gui.mtr.signal_brush_from", SignalPathText.coordinates(options.approach)), ARGB_LIGHT_GRAY);
		if (selected == null) {
			line(graphics, EXIT_Y, TextHelper.translatable("gui.mtr.signal_paths_no_exits"), ARGB_WHITE);
			return;
		}
		final String exit = TextHelper.translatable("gui.mtr.signal_paths_exit", exits.indexOf(selected) + 1, exits.size(), selected.getX(), selected.getY(), selected.getZ()).getString();
		line(graphics, EXIT_Y, TextHelper.literal(SignalPathText.named(options.names.exits.getOrDefault(selected, ""), exit)), ARGB_WHITE);
		final boolean live = options.paths.colors.containsKey(selected);
		final int saved = savedSpeed();
		line(graphics, 92, saved == 0 ? text("default", options.base) : text(live ? "saved" : "retired", saved), live ? 0xFF96D9FF : GOLD);
		line(graphics, 149, text(options.limits.isEmpty() ? "link" : "switch"), ARGB_LIGHT_GRAY);
		renderInput(graphics, live);
	}

	private void renderInput(GraphicsHolder graphics, boolean live) {
		SignalPathText.line(graphics, text("range", options.base).getString(), left + span / 8, top + 114, span / 4 - 4, ARGB_WHITE);
		if (warning == null && live) {
			final int saved = savedSpeed();
			if (speed != null && saved > options.base && speed.getText2().equals(Integer.toString(saved))) {
				line(graphics, 166, text("capped", options.base), GOLD);
			} else {
				final boolean invalid = speed != null && !speed.getText2().isEmpty() && inputSpeed() == 0;
				line(graphics, 166, invalid ? text("invalid", options.base) : text(medium ? "release" : "leg"), invalid ? GOLD : ARGB_LIGHT_GRAY);
			}
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
