package org.mtr.mod.screen;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;
import org.mtr.mod.packet.PacketLinkSignalJunction;
import org.mtr.mod.packet.PacketSignalPaths;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import static org.mtr.mod.data.SignalProfiles.DEFAULT_ROUTE;
import static org.mtr.mod.data.SignalProfiles.DYE_COLORS;
import static org.mtr.mod.screen.SignalAppearanceScreen.STATES;

public final class SignalRouteScreen extends MTRScreenBase implements IGui {

	// Same dye order as the rail connector items.
	private static final String[] DYE_NAMES = {
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
			"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
	};
	private static final String[] HEADINGS = {"stop", "next", "second", "proceed"};
	private static final String KEY = "gui.mtr.signal_paths_";
	private static final int ROW = SQUARE_SIZE + 2, REFRESH_TICKS = 60;
	private static final int GOLD = 0xFFFFCF69;
	private static long nextRequest;
	private final BlockPos pos;
	private final boolean back;
	private final SignalProfiles profiles;
	private final MutableText faceLabel;
	private final List<Integer> colors = new ArrayList<>();
	private final List<Position> exits = new ArrayList<>();
	private final ButtonWidgetExtension[] choices = new ButtonWidgetExtension[DYE_COLORS.length];
	private ButtonWidgetExtension[][] rows;
	private ButtonWidgetExtension link, local, mode, reset, previous, next, advancedButton;
	private int left, top, bottom, formWidth, nameWidth, column, page, filter, ticks;
	private long pending;
	private boolean advanced, editing, timedOut;
	private SignalRouteSource source = SignalRouteSource.LOCAL;
	private SignalRouteSource observed;
	@Nullable
	private SignalPaths paths;
	@Nullable
	private Position selected;
	@Nullable
	private BlockPos brushJunction, brushApproach;

	SignalRouteScreen(SignalColorScreen parent, BlockPos pos, boolean back, SignalProfiles profiles, MutableText faceLabel) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.profiles = profiles;
		this.faceLabel = faceLabel;
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
		watchSource(true);
	}

	void initWidgets() {
		formWidth = Math.min(480, width - 2 * TEXT_PADDING);
		left = (width - formWidth) / 2;
		column = (formWidth + 2) * 3 / 20;
		nameWidth = formWidth + 2 - column * STATES.length;
		// Pin the face default above every page. Five rows fit at the minimum GUI height of 240.
		final int rowCount = Math.max(2, Math.min(9, (height - 124) / ROW));
		top = Math.max(0, (height - 124 - rowCount * ROW) / 2);
		bottom = top + 124 + rowCount * ROW;
		final int half = (formWidth + 2) / 2;
		link = button(left, top + 25, half - 2, text("link"), () -> {
			if (brushJunction != null) changeSource(new PacketLinkSignalJunction(pos, back, brushJunction));
		});
		local = button(left + half, top + 25, formWidth - half, TextHelper.translatable("gui.mtr.signal_use_local_track"), () -> changeSource(new PacketLinkSignalJunction(pos, back, null)));
		rows = new ButtonWidgetExtension[rowCount][STATES.length + 1];
		for (int i = 0; i < rows.length; i++) {
			final int row = i;
			final int y = top + 72 + i * ROW;
			final int inset = i == 0 ? 0 : 16;
			rows[i][0] = button(left + inset, y, nameWidth - inset - 2, TextHelper.literal(""), () -> openProfile(rowColor(row), 0));
			for (int j = 0; j < STATES.length; j++) {
				final int state = j;
				rows[i][j + 1] = button(left + nameWidth + j * column, y, column - 2, TextHelper.literal(""), () -> openProfile(rowColor(row), state));
			}
		}
		mode = button(left, top + 30, half - 2, text("manual"), () -> changeSource(PacketLinkSignalJunction.mode(pos, back, source.junction, !source.manual)));
		reset = button(left + half, top + 30, formWidth - half, text("reset"), () -> choose(DEFAULT_ROUTE));
		for (int i = 0; i < choices.length; i++) {
			final int color = DYE_COLORS[i];
			choices[i] = button(left, top, (formWidth + 2) / 4 - 2, dyeName(i), () -> choose(color));
		}
		previous = button(width / 2 - 42, bottom - ROW, SQUARE_SIZE, TextHelper.literal("<"), () -> step(-1));
		next = button(width / 2 + 22, bottom - ROW, SQUARE_SIZE, TextHelper.literal(">"), () -> step(1));
		advancedButton = button(left, bottom - ROW, half - 48, text("advanced"), () -> {
			advanced = !advanced;
			refresh();
		});
		button(left + formWidth - half + 48, bottom - ROW, half - 48, TextHelper.translatable("gui.done"), this::onClose2);
	}

	static MutableText dyeName(int index) {
		return TextHelper.translatable("color.minecraft." + DYE_NAMES[index]);
	}

	private static MutableText name(int color) {
		final int mask = SignalPaths.bit(color);
		return mask == 0 ? TextHelper.translatable("gui.mtr.signal_face_default") : dyeName(Integer.numberOfTrailingZeros(mask));
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable(KEY + key, args);
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, value -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private static void label(ButtonWidgetExtension button, MutableText message) {
		button.setMessage2(new Text(message.data));
	}

	private void watchSource(boolean opening) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		final BlockEntity entity = world == null ? null : world.getBlockEntity(pos);
		final ItemStack brush = player == null ? null : SignalJunctions.heldBrush(new PlayerEntity(player.data));
		if (world == null || player == null || entity == null || !(entity.data instanceof ConfigurableSignalEntity) || brush == null || player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12) {
			client.openScreen(null);
			return;
		}
		final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
		if (back && !signal.isDoubleSided) {
			client.openScreen(null);
			return;
		}
		final World currentWorld = new World(world.data);
		final BlockPos remembered = SignalJunctions.remembered(brush, currentWorld);
		if (opening || !Objects.equals(remembered, brushJunction)) {
			brushJunction = remembered;
			label(link, remembered == null ? TextHelper.translatable("gui.mtr.signal_no_brush_junction") : text("link"));
		}
		brushApproach = SignalJunctions.rememberedApproach(brush, currentWorld);
		final SignalRouteSource current = signal.getRouteSource(back);
		int mask = 0;
		for (int color : signal.getSignalColors(back)) mask |= SignalPaths.bit(color);
		if (opening || !current.equals(observed) || filter != mask) {
			observed = current;
			filter = mask;
			// A change of connector choice on the same junction should keep the selected exit.
			if (!Objects.equals(current.junction, source.junction) || !Objects.equals(current.approach, source.approach) || current.manual != source.manual) {
				paths = null;
			}
			source = current;
			read();
			refresh();
		} else if (++ticks >= (pending == 0 ? REFRESH_TICKS : 2 * REFRESH_TICKS)) {
			timedOut = pending != 0;
			read();
		}
		updateLink();
	}

	private void updateLink() {
		link.active = !editing && brushJunction != null && (!brushJunction.equals(source.junction) || !Objects.equals(brushApproach, source.approach));
	}

	private void read() {
		ticks = 0;
		pending = ++nextRequest;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketSignalPaths.read(pos, back, pending));
	}

	private void changeSource(PacketLinkSignalJunction packet) {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(packet);
		// A block entity update normally arrives first. Re-read if the server rejects the change.
		editing = true;
		pending = 0;
		ticks = REFRESH_TICKS - 10;
		refresh();
	}

	private void choose(int color) {
		if (paths == null || selected == null || !paths.colors.containsKey(selected)) return;
		editing = true;
		ticks = 0;
		pending = ++nextRequest;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketSignalPaths.choose(pos, back, pending, source, selected, paths.colors.get(selected), color));
		refresh();
	}

	public void update(long requestId, SignalPaths paths, SignalRouteSource source) {
		if (pending != requestId) return;
		pending = 0;
		ticks = 0;
		timedOut = editing = false;
		this.paths = paths;
		this.source = source;
		refresh();
	}

	@Override
	public void tick2() {
		watchSource(false);
	}

	private int rowColor(int row) {
		return row == 0 ? DEFAULT_ROUTE : colors.get(page * (rows.length - 1) + row - 1);
	}

	private int pages() {
		return Math.max(1, (colors.size() + rows.length - 2) / (rows.length - 1));
	}

	private void step(int direction) {
		if (advanced) {
			if (exits.isEmpty()) return;
			selected = exits.get(Math.floorMod(exits.indexOf(selected) + direction, exits.size()));
		} else {
			page = Math.max(0, Math.min(pages() - 1, page + direction));
		}
		refresh();
	}

	@Override
	public boolean mouseScrolled2(double mouseX, double mouseY, double amount) {
		step((int) -Math.signum(amount));
		return true;
	}

	private void refresh() {
		updateLink();
		colors.clear();
		exits.clear();
		if (paths != null) {
			for (int dye : DYE_COLORS) if ((paths.available & SignalPaths.bit(dye)) != 0) colors.add(dye);
			exits.addAll(paths.colors.keySet());
			Collections.sort(exits);
		}
		if (!exits.contains(selected)) {
			selected = exits.isEmpty() ? null : exits.get(0);
			for (Position exit : exits) {
				if (paths.routes.getOrDefault(exit, DEFAULT_ROUTE) == DEFAULT_ROUTE && Integer.bitCount(paths.colors.get(exit)) > 1) {
					selected = exit;
					break;
				}
			}
		}
		if (paths != null) page = Math.min(page, pages() - 1);
		link.visible = local.visible = !advanced;
		local.active = source.junction != null && !editing;
		mode.visible = advanced && source.junction != null;
		mode.active = !editing;
		label(mode, text(source.manual ? "automatic" : "manual"));
		reset.visible = advanced && !source.manual;
		reset.active = !editing && selected != null && source.choices.containsKey(selected);
		label(advancedButton, text(advanced ? "return" : "advanced"));
		previous.visible = next.visible = advanced ? exits.size() > 1 : pages() > 1;
		previous.active = advanced || page > 0;
		next.active = advanced || page + 1 < pages();
		previous.setX2(advanced ? left : width / 2 - 42);
		next.setX2(advanced ? left + formWidth - SQUARE_SIZE : width / 2 + 22);
		previous.setY2(advanced ? top + 54 : bottom - ROW);
		next.setY2(advanced ? top + 54 : bottom - ROW);
		refreshProfiles();
		refreshChoices();
	}

	private void refreshProfiles() {
		for (int i = 0; i < rows.length; i++) {
			final boolean visible = !advanced && (i == 0 || page * (rows.length - 1) + i <= colors.size());
			for (ButtonWidgetExtension cell : rows[i]) {
				cell.visible = visible;
				cell.active = !editing;
			}
			if (!visible) continue;
			final int color = rowColor(i);
			final int count = color == DEFAULT_ROUTE ? 0 : Collections.frequency(paths.routes.values(), color);
			final String group = count > 1 ? " (" + count + ")" : "";
			label(rows[i][0], TextHelper.literal(name(color).getString() + group + (profiles.hasOverride(color) ? " *" : "")));
		}
	}

	private void refreshChoices() {
		int mask = selected == null ? 0 : paths.colors.get(selected);
		if (source.junction == null && filter != 0) mask &= filter;
		int slot = 0;
		for (int i = 0; i < choices.length; i++) {
			final ButtonWidgetExtension choice = choices[i];
			choice.visible = advanced && !source.manual && (mask & (1 << i)) != 0;
			if (!choice.visible) continue;
			choice.setX2(left + slot % 4 * ((formWidth + 2) / 4));
			choice.setY2(top + 94 + slot / 4 * ROW);
			choice.active = !editing && source.choices.getOrDefault(selected, DEFAULT_ROUTE) != DYE_COLORS[i];
			slot++;
		}
	}

	private void openProfile(int color, int state) {
		final SignalAppearance appearance = profiles.get(color);
		final MutableText title = TextHelper.translatable("gui.mtr.signal_profile_title", faceLabel.getString(), name(color).getString());
		MinecraftClient.getInstance().openScreen(new Screen(new SignalAppearanceScreen(this, pos, back, color, title, appearance, state, saved -> save(color, saved))));
	}

	private void save(int color, @Nullable SignalAppearance appearance) {
		if (appearance == null && !profiles.hasOverride(color)) return;
		if (appearance == profiles.get(color) && (color == DEFAULT_ROUTE || profiles.hasOverride(color))) return;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(appearance == null
				? PacketUpdateSignalAppearance.remove(pos, back, color, profiles.get(color).layout)
				: new PacketUpdateSignalAppearance(pos, back, color, appearance));
		profiles.set(color, appearance);
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		line(graphics, text(advanced ? "advanced_title" : "title", faceLabel.getString()), top + 1, ARGB_WHITE);
		line(graphics, source.junction == null ? TextHelper.translatable("gui.mtr.signal_source_local") :
				text(source.manual ? "labels" : "connectors", source.junction.getX(), source.junction.getY(), source.junction.getZ()), top + 13, ARGB_LIGHT_GRAY);

		if (advanced) renderExit(graphics);
		else renderProfiles(graphics);
		if (previous.visible && !advanced) graphics.drawCenteredText((page + 1) + "/" + pages(), width / 2, bottom - ROW + TEXT_PADDING, ARGB_WHITE);
		if (paths != null && paths.shared != 0 && !source.manual) {
			final List<String> names = new ArrayList<>();
			for (int dye : DYE_COLORS) if ((paths.shared & SignalPaths.bit(dye)) != 0) names.add(name(dye).getString());
			line(graphics, text("shared", String.join(", ", names)), bottom - 50, 0xFF96D9FF);
		} else if (!advanced) {
			line(graphics, TextHelper.translatable("gui.mtr.signal_path_legend"), bottom - 50, ARGB_LIGHT_GRAY);
		}
		final MutableText hover = hoverHint(mouseX, mouseY);
		final MutableText warning = hover == null ? warning() : null;
		final MutableText hint = hover != null ? hover : text(advanced ? source.manual ? "manual_hint" : "choose" : "hint");
		line(graphics, warning == null ? hint : warning, bottom - 37, warning == null ? ARGB_WHITE : GOLD);
	}

	/** Keep long translated hints and coordinates inside the form at high GUI scale. */
	private void line(GraphicsHolder graphics, MutableText message, int y, int color) {
		final int length = GraphicsHolder.getTextWidth(message);
		graphics.push();
		graphics.translate(width / 2, y, 0);
		if (length > formWidth) graphics.scale((float) formWidth / length, 1, 1);
		graphics.drawCenteredText(message, 0, 0, color);
		graphics.pop();
	}

	@Nullable
	private MutableText warning() {
		if (timedOut) return text("timeout");
		if (paths == null || editing) return TextHelper.translatable("gui.mtr.signal_junction_loading");
		if (paths.missing) return text(source.junction == null ? "missing_local" : "missing");
		if (exits.isEmpty()) return text(source.junction == null ? "no_local" : "no_exits");
		if (source.junction != null && paths.localUnavailable && !advanced) return text("no_detection");
		if (source.manual && colors.isEmpty()) return text("no_labels");
		if (source.junction != null && source.approach == null && (!source.manual || advanced)) return text("approach");
		if (source.manual) return null;
		if (advanced) {
			if (paths.colors.get(selected) == 0) return text("unpainted");
			if (source.choices.containsKey(selected) && !source.choices.get(selected).equals(paths.routes.get(selected))) return text("stale");
		} else {
			if (paths.colors.values().stream().allMatch(mask -> mask == 0)) return text("unpainted");
			if (paths.routes.containsValue(DEFAULT_ROUTE)) return text(source.junction == null && paths.available != 0 && !paths.colors.containsValue(0) ? "local_split" : "ambiguous");
		}
		return null;
	}

	@Nullable
	private MutableText hoverHint(int mouseX, int mouseY) {
		if (advanced) return null;
		if (!source.choices.isEmpty() && (local.active && local.isMouseOver2(mouseX, mouseY) || link.active && link.isMouseOver2(mouseX, mouseY))) return text("switch");
		for (int i = 0; i < rows.length; i++) {
			if (!rows[i][0].visible) continue;
			if (i > 0 && rows[i][0].isMouseOver2(mouseX, mouseY)) {
				final int count = Collections.frequency(paths.routes.values(), rowColor(i));
				if (count > 1) return text("group", count);
			}
			for (int j = 0; j < STATES.length; j++) {
				if (rows[i][j + 1].isMouseOver2(mouseX, mouseY)) {
					return TextHelper.translatable("gui.mtr.signal_profile_title", name(rowColor(i)).getString(), SignalAppearanceScreen.stateName(STATES[j]).getString());
				}
			}
		}
		return null;
	}

	private void renderExit(GraphicsHolder graphics) {
		if (source.junction == null) graphics.drawCenteredText(text("local"), left + formWidth / 4, top + 36, ARGB_WHITE);
		if (selected == null || paths == null) return;
		line(graphics, text("exit", exits.indexOf(selected) + 1, exits.size(), selected.getX(), selected.getY(), selected.getZ()), top + 60, ARGB_WHITE);
		final int route = paths.routes.getOrDefault(selected, DEFAULT_ROUTE);
		final Integer choice = source.choices.get(selected);
		if (!source.manual && choice != null && choice != route) {
			line(graphics, text("replaced", name(choice).getString(), name(route).getString()), top + 78, GOLD);
		} else if (source.junction == null && route == DEFAULT_ROUTE && Integer.bitCount(paths.colors.get(selected) & paths.available) > 1) {
			line(graphics, text("follow"), top + 78, GOLD);
		} else {
			line(graphics, text(source.manual ? "label" : choice != null ? "chosen" : "detected", name(route).getString()), top + 78, GOLD);
		}
		if (source.manual) {
			line(graphics, text("edit_labels"), top + 122, ARGB_LIGHT_GRAY);
			return;
		}
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		for (int i = 0; i < choices.length; i++) {
			final ButtonWidgetExtension button = choices[i];
			if (!button.visible) continue;
			final int x = button.getX2();
			final int y = button.getY2() + SQUARE_SIZE;
			drawing.drawRectangle(x, y - 3, x + button.getWidth2(), y, ARGB_BLACK | DYE_COLORS[i]);
		}
		drawing.finishDrawingRectangle();
	}

	private void renderProfiles(GraphicsHolder graphics) {
		if (brushJunction == null) {
			line(graphics, text("copy"), top + 48, ARGB_LIGHT_GRAY);
		} else if (brushApproach == null) {
			line(graphics, text("old_brush", brushJunction.getX(), brushJunction.getY(), brushJunction.getZ()), top + 48, GOLD);
		} else {
			line(graphics, text("brush", brushJunction.getX(), brushJunction.getY(), brushJunction.getZ(),
					brushApproach.getX(), brushApproach.getY(), brushApproach.getZ()), top + 48, ARGB_LIGHT_GRAY);
		}
		graphics.drawCenteredText(text("path"), left + nameWidth / 2, top + 61, ARGB_WHITE);
		for (int j = 0; j < STATES.length; j++) graphics.drawCenteredText(text(HEADINGS[j]), left + nameWidth + j * column + column / 2, top + 61, ARGB_WHITE);
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		for (int i = 0; i < rows.length; i++) {
			if (!rows[i][0].visible) continue;
			final int y = rows[i][0].getY2() + SQUARE_SIZE / 2;
			final int color = rowColor(i);
			if (color != DEFAULT_ROUTE) {
				drawing.drawRectangle(left, y - 6, left + 12, y + 6, ARGB_LIGHT_GRAY);
				drawing.drawRectangle(left + 1, y - 5, left + 11, y + 5, ARGB_BLACK | color);
			}
			final SignalAppearance appearance = profiles.get(color);
			for (int j = 0; j < STATES.length; j++) {
				final int x = rows[i][j + 1].getX2() + column / 2 - (appearance.layout == SignalAppearance.Layout.VR_INDICATOR ? 7 : 1);
				final int pitch = Math.min(7, 16 / appearance.layout.lampCount);
				final int start = y - pitch * appearance.layout.lampCount / 2;
				drawing.drawRectangle(x - 4, start - 1, x + 4, start + pitch * appearance.layout.lampCount, ARGB_BACKGROUND);
				for (int lamp = 0; lamp < appearance.layout.lampCount; lamp++) {
					final int lampColor = appearance.getColor(STATES[j], lamp);
					final int lampY = start + lamp * pitch;
					drawing.drawRectangle(x - 2, lampY, x + 2, lampY + pitch - 1, lampColor == SignalAppearance.UNLIT ? 0xFF404044 : ARGB_BLACK | lampColor);
				}
			}
		}
		drawing.finishDrawingRectangle();
		if (profiles.get(DEFAULT_ROUTE).layout == SignalAppearance.Layout.VR_INDICATOR) {
			for (int i = 0; i < rows.length; i++) {
				if (!rows[i][0].visible) continue;
				final SignalAppearance appearance = profiles.get(rowColor(i));
				for (int j = 0; j < STATES.length; j++) {
					final int x = rows[i][j + 1].getX2() + column / 2 - 7;
					final int y = rows[i][j + 1].getY2() + TEXT_PADDING;
					graphics.drawCenteredText(appearance.getLeftDisplay(STATES[j]), x - 9, y, ARGB_WHITE);
					graphics.drawCenteredText(appearance.getRightDisplay(STATES[j]), x + 15, y, ARGB_WHITE);
				}
			}
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
