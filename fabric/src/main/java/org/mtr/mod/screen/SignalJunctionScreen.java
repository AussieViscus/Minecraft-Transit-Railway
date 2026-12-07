package org.mtr.mod.screen;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.packet.PacketSignalJunction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class SignalJunctionScreen extends MTRScreenBase implements IGui {

	private static final int ROW = SQUARE_SIZE + 2;
	private static long nextRequestId;
	private final String dimension;
	private final BlockPos junction;
	private final List<Position> exits = new ArrayList<>();
	private final ButtonWidgetExtension[] dyes = new ButtonWidgetExtension[SignalProfiles.DYE_COLORS.length];
	private ButtonWidgetExtension previous, next, remove, copy;
	private Map<Position, Integer> labels = Collections.emptyMap();
	private Position selected;
	private boolean loaded, copied;
	private long pending;

	SignalJunctionScreen(RailModifierScreen parent, String dimension, BlockPos junction, Position selected) {
		super(parent);
		this.dimension = dimension;
		this.junction = junction;
		this.selected = selected;
	}

	@Override
	protected void init2() {
		super.init2();
		final int column = Math.min(95, (width - 2 * TEXT_PADDING) / 4);
		final int left = (width - 4 * column) / 2;
		final int right = left + 4 * column - 2;
		final int y = top() + ROW;
		previous = addButton(left, y, SQUARE_SIZE, TextHelper.literal("<"), () -> select(-1));
		next = addButton(right - SQUARE_SIZE, y, SQUARE_SIZE, TextHelper.literal(">"), () -> select(1));
		for (int i = 0; i < dyes.length; i++) {
			final int color = SignalProfiles.DYE_COLORS[i];
			dyes[i] = addButton(left + i % 4 * column, y + (2 + i / 4) * ROW, column - 2, SignalRouteScreen.dyeName(i), () -> set(color));
		}
		remove = addButton(left, y + 6 * ROW, 2 * column - 2, TextHelper.translatable("gui.mtr.signal_junction_no_label"), () -> set(SignalProfiles.DEFAULT_ROUTE));
		copy = addButton(left + 2 * column, y + 6 * ROW, 2 * column - 2, copyText(), () -> {
			send(PacketSignalJunction.copy(dimension, junction, ++nextRequestId));
		});
		addButton(left, y + 7 * ROW, right - left, TextHelper.translatable("gui.done"), this::onClose2);
		if (!loaded && pending == 0) {
			send(PacketSignalJunction.read(dimension, junction, ++nextRequestId));
		} else {
			refreshButtons();
		}
	}

	private ButtonWidgetExtension addButton(int x, int y, int width, MutableText text, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, text, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void select(int step) {
		if (exits.isEmpty()) return;
		selected = exits.get(Math.floorMod(exits.indexOf(selected) + step, exits.size()));
		refreshButtons();
	}

	private void set(int color) {
		if (labels.containsKey(selected)) {
			send(PacketSignalJunction.set(dimension, junction, ++nextRequestId, selected, labels.get(selected), color));
		}
	}

	private void send(PacketSignalJunction packet) {
		pending = nextRequestId;
		refreshButtons();
		InitClient.REGISTRY_CLIENT.sendPacketToServer(packet);
	}

	public void update(long requestId, Map<Position, Integer> labels, boolean copied) {
		if (pending != requestId) return;
		pending = 0;
		loaded = true;
		this.labels = labels;
		this.copied = copied;
		exits.clear();
		exits.addAll(labels.keySet());
		Collections.sort(exits);
		if (!exits.isEmpty() && !labels.containsKey(selected)) selected = exits.get(0);
		refreshButtons();
	}

	private void refreshButtons() {
		final boolean canEdit = pending == 0 && labels.containsKey(selected);
		final int color = labels.getOrDefault(selected, SignalProfiles.DEFAULT_ROUTE);
		previous.active = next.active = canEdit && exits.size() > 1;
		for (int i = 0; i < dyes.length; i++) dyes[i].active = canEdit && color != SignalProfiles.DYE_COLORS[i];
		remove.active = canEdit && color != SignalProfiles.DEFAULT_ROUTE;
		copy.active = pending == 0 && labels.values().stream().anyMatch(value -> value != SignalProfiles.DEFAULT_ROUTE);
		copy.setMessage2(new Text(copyText().data));
	}

	private MutableText copyText() {
		return TextHelper.translatable(copied ? "gui.mtr.signal_junction_copied" : "gui.mtr.signal_junction_remember");
	}

	@Override
	public void tick2() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (player == null || world == null || !dimension.equals(Init.getWorldId(new World(world.data))) ||
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null || player.getBlockPos().getManhattanDistance(new Vector3i(junction.data)) > 12 ||
				!(world.getBlockState(junction).getBlock().data instanceof BlockNode)) client.openScreen(null);
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final int top = top() + TEXT_PADDING;
		graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_junction_title", junction.getX(), junction.getY(), junction.getZ()), width / 2, top, ARGB_WHITE);
		if (exits.isEmpty()) {
			graphics.drawCenteredText(TextHelper.translatable(loaded ? "gui.mtr.signal_junction_no_exits" : "gui.mtr.signal_junction_loading"), width / 2, top + ROW, ARGB_WHITE);
		} else {
			graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_junction_exit", selected.getX(), selected.getY(), selected.getZ()), width / 2, top + ROW, ARGB_WHITE);
			final int color = labels.get(selected);
			MutableText name = TextHelper.translatable("gui.mtr.signal_junction_no_label");
			for (int i = 0; i < dyes.length; i++) {
				if (SignalProfiles.DYE_COLORS[i] == color) name = SignalRouteScreen.dyeName(i);
			}
			graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_junction_label", name.getString()), width / 2, top + 2 * ROW, ARGB_WHITE);
		}
	}

	private int top() {
		return Math.max(0, (height - 9 * ROW) / 2);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
