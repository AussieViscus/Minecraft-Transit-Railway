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
import org.mtr.mod.data.SignalNodeConnection;
import org.mtr.mod.data.*;
import org.mtr.mod.packet.PacketSignalJunction;
import org.mtr.mod.render.SignalHighlight;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SignalJunctionScreen extends MTRScreenBase implements IGui {

	private static final int ROW = SQUARE_SIZE + 2;
	private final String dimension;
	private final BlockPos junction;
	@Nullable private final Position approach;
	private final List<Position> exits = new ArrayList<>();
	private final ButtonWidgetExtension[] dyes = new ButtonWidgetExtension[SignalProfiles.DYE_COLORS.length];
	private ButtonWidgetExtension previous, next, remove, renameExit, renameNode, preview;
	private SignalPaths paths = SignalPaths.MISSING;
	private SignalPathNames names = SignalPathNames.EMPTY;
	private Position selected;
	private long pending;
	private int ticks;
	@Nullable private String warning;

	SignalJunctionScreen(RailModifierScreen parent, String dimension, BlockPos junction, Position selected, boolean inbound) {
		super(parent);
		this.dimension = dimension;
		this.junction = junction;
		this.selected = selected;
		approach = inbound ? selected : null;
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
		if (pending == 0) send(PacketSignalJunction.read(dimension, junction));
	}

	void initWidgets() {
		final int column = Math.min(100, (width - 2 * TEXT_PADDING) / 4);
		final int left = (width - 4 * column) / 2;
		final int right = left + 4 * column - 2;
		final int y = top() + 15;
		previous = button(left, y, SQUARE_SIZE, TextHelper.literal("<"), () -> select(-1));
		next = button(right - SQUARE_SIZE, y, SQUARE_SIZE, TextHelper.literal(">"), () -> select(1));
		renameNode = button(left, y + 36, 2 * column - 2, text("name_node"), () -> rename(null));
		renameExit = button(left + 2 * column, y + 36, 2 * column - 2, text("name_exit"), () -> rename(selected));
		for (int i = 0; i < dyes.length; i++) {
			final int color = SignalProfiles.DYE_COLORS[i];
			dyes[i] = button(left + i % 4 * column, y + 74 + i / 4 * ROW, column - 2, SignalRouteScreen.dyeName(i), () -> set(color));
		}
		final int section = 4 * column / 3;
		remove = button(left, y + 74 + 4 * ROW, section - 2, text("no_label"), () -> set(SignalProfiles.DEFAULT_ROUTE));
		preview = button(left + section, y + 74 + 4 * ROW, section - 2, TextHelper.translatable("gui.mtr.signal_paths_preview"), this::highlight);
		button(left + 2 * section, y + 74 + 4 * ROW, section - 2, TextHelper.translatable("gui.done"), this::onClose2);
		refreshButtons();
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.signal_junction_" + key, args);
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText text, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, text, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void highlight() {
		if (!SignalHighlight.start(junction, false, 0, null, 0, Init.blockPosToPosition(junction), approach,
				Collections.singletonList(selected), SignalProfiles.DEFAULT_ROUTE, paths)) warning = "signal_paths_outside";
	}

	private void select(int step) {
		if (exits.isEmpty()) return;
		warning = null;
		selected = exits.get(Math.floorMod(exits.indexOf(selected) + step, exits.size()));
		refreshButtons();
	}

	private void set(int color) {
		if (paths.routes.containsKey(selected)) send(PacketSignalJunction.set(dimension, junction, selected, paths.routes.get(selected), color));
	}

	private void rename(@Nullable Position end) {
		final String old = end == null ? names.junction : names.exits.getOrDefault(end, "");
		if (end != null && !paths.colors.containsKey(end)) {
			send(PacketSignalJunction.rename(dimension, junction, end, old, ""));
			return;
		}
		MinecraftClient.getInstance().openScreen(new Screen(new NameScreen(end, old)));
	}

	private void send(PacketSignalJunction packet) {
		ticks = 0;
		pending = packet.requestId;
		refreshButtons();
		InitClient.REGISTRY_CLIENT.sendPacketToServer(packet);
	}

	public void update(long requestId, SignalPaths paths, SignalPathNames names, boolean rejected) {
		if (pending != requestId) return;
		pending = 0;
		this.paths = paths;
		this.names = names;
		warning = rejected ? "signal_junction_changed" : null;
		exits.clear();
		exits.addAll(paths.colors.keySet());
		Collections.sort(exits);
		for (Position end : names.exits.keySet()) if (!paths.colors.containsKey(end)) exits.add(end);
		if (!exits.isEmpty() && !exits.contains(selected)) selected = exits.get(0);
		refreshButtons();
	}

	private void refreshButtons() {
		final boolean canEdit = pending == 0 && paths.colors.containsKey(selected);
		final int color = paths.routes.getOrDefault(selected, SignalProfiles.DEFAULT_ROUTE);
		previous.active = next.active = pending == 0 && exits.size() > 1;
		renameNode.active = pending == 0 && names.node != null;
		renameExit.active = pending == 0 && !exits.isEmpty();
		renameExit.setMessage2(new Text(text(exits.isEmpty() || paths.colors.containsKey(selected) ? "name_exit" : "forget").data));
		preview.active = canEdit;
		for (int i = 0; i < dyes.length; i++) dyes[i].active = canEdit && color != SignalProfiles.DYE_COLORS[i];
		remove.active = canEdit && color != SignalProfiles.DEFAULT_ROUTE;
	}

	private boolean valid() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		return player != null && world != null && dimension.equals(Init.getWorldId(new World(world.data))) &&
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) != null && player.getBlockPos().getManhattanDistance(new Vector3i(junction.data)) <= 12 &&
				SignalNodeConnection.isNode(world.getBlockState(junction).getBlock().data);
	}

	@Override
	public void tick2() {
		if (!valid()) MinecraftClient.getInstance().openScreen(null);
		else if (++ticks >= (pending == 0 ? 100 : 160)) send(PacketSignalJunction.read(dimension, junction));
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final int top = top();
		final int center = width / 2, space = Math.min(398, width - 2 * TEXT_PADDING);
		SignalPathText.line(graphics, SignalPathText.named(names.junction, text("title", junction.getX(), junction.getY(), junction.getZ()).getString()), center, top + 2, space, ARGB_WHITE);
		if (exits.isEmpty()) {
			graphics.drawCenteredText(text(pending == 0 ? "no_exits" : "loading"), center, top + 21, ARGB_WHITE);
		} else {
			final String exit = text("exit", selected.getX(), selected.getY(), selected.getZ()).getString();
			SignalPathText.line(graphics, SignalPathText.named(names.exits.getOrDefault(selected, ""), exit), center, top + 21, space - 48, ARGB_WHITE);
			final Integer mask = paths.colors.get(selected);
			SignalPathText.line(graphics, mask == null ? text("retired").getString() : mask == 0 ? text("bare").getString() :
					text("physical", SignalPathText.dyes(mask)).getString(), center, top + 38, space, 0xFF96D9FF);
		}
		final int bit = SignalPaths.bit(paths.routes.getOrDefault(selected, SignalProfiles.DEFAULT_ROUTE));
		final String color = bit == 0 ? text("no_label").getString() : SignalPathText.dyes(bit);
		graphics.drawCenteredText(text("label", color), center, top + 75, ARGB_WHITE);
		SignalPathText.line(graphics, TextHelper.translatable("gui.mtr." + (warning == null ? "signal_brush_manual_hint" : warning)).getString(),
				center, top + 201, space, warning == null ? ARGB_LIGHT_GRAY : 0xFFFFCF69);
	}

	private int top() {
		return Math.max(0, (height - 214) / 2);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	private final class NameScreen extends MTRScreenBase {
		@Nullable private final Position end;
		private final String original;
		private final TextFieldWidgetExtension field;

		private NameScreen(@Nullable Position end, String original) {
			super(SignalJunctionScreen.this);
			this.end = end;
			this.original = original;
			field = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, SignalJunctions.NAME_LENGTH, TextCase.DEFAULT, "[\\p{Cntrl}§]", "");
			field.setText2(original);
		}

		@Override
		protected void init2() {
			super.init2();
			final int span = Math.min(width - 24, 384);
			final int left = (width - span) / 2, y = height / 2;
			org.mtr.mod.client.IDrawing.setPositionAndWidth(field, left, y - 12, span);
			addChild(new ClickableWidget(field));
			addChild(new ClickableWidget(new ButtonWidgetExtension(left, y + 16, span / 2 - 1, SQUARE_SIZE, TextHelper.translatable("gui.cancel"), b -> onClose2())));
			addChild(new ClickableWidget(new ButtonWidgetExtension(left + span / 2 + 1, y + 16, span / 2 - 1, SQUARE_SIZE, TextHelper.translatable("gui.done"), b -> {
				send(PacketSignalJunction.rename(dimension, junction, end, original, field.getText2()));
				onClose2();
			})));
		}

		@Override
		public void tick2() {
			field.tick2();
			if (!valid()) MinecraftClient.getInstance().openScreen(null);
		}

		@Override
		public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
			renderBackground(graphics);
			super.render(graphics, mouseX, mouseY, delta);
			graphics.drawCenteredText(text(end == null ? "name_node" : "name_exit"), width / 2, height / 2 - 43, ARGB_WHITE);
			graphics.drawCenteredText(text("clear"), width / 2, height / 2 - 29, ARGB_LIGHT_GRAY);
		}

		@Override
		public boolean isPauseScreen2() {
			return false;
		}
	}
}
