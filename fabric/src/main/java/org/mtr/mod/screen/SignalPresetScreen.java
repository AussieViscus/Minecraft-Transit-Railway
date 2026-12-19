package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.*;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalPresets.Library;
import org.mtr.mod.data.SignalPresets.Operation;
import org.mtr.mod.packet.PacketSignalPresets;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Consumer;

/** Only Apply to face targets a signal. The air shortcut has no target at all. */
public final class SignalPresetScreen extends MTRScreenBase implements IGui {

	private enum Page { SELECT, SAVE, MANAGE, LIST }

	private static final int FACE = 0, NEW = 1, MANAGE = 2;
	private static final String[] HEADINGS = {"stop", "next", "second", "proceed"};
	private static long nextRequest;
	@Nullable private final BlockPos pos;
	private final boolean back;
	private final long token;
	private final SignalAppearance original, draft;
	private final Consumer<SignalAppearance> applied;
	private final Map<ButtonWidgetExtension, Page> buttons = new HashMap<>();
	private final ButtonWidgetExtension[] options = new ButtonWidgetExtension[6];
	private final ButtonWidgetExtension[] selectors = new ButtonWidgetExtension[3];
	private final String[] selected = new String[3];
	private ButtonWidgetExtension apply, prefer, manage, save, rename, delete, update, prev, next;
	private TextFieldWidgetExtension name;
	private ClientWorld world;
	private Library library;
	private Page page;
	private Operation operation, confirm;
	private String status = "";
	private long pending;
	private int left, top, formWidth, half, list, offset, ticks;

	SignalPresetScreen(@Nullable SignalAppearanceScreen parent, @Nullable BlockPos pos, boolean back, long token, SignalAppearance original,
					   SignalAppearance draft, boolean saveCopy, Consumer<SignalAppearance> applied) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.token = token;
		this.original = original;
		this.draft = draft;
		this.applied = applied;
		page = saveCopy ? Page.SAVE : Page.SELECT;
		library = empty(original.layout);
	}

	private static Library empty(Layout layout) {
		return new Library(layout, 0, "", Collections.emptyMap());
	}

	public static void openQuick() {
		final SignalAppearance initial = Layout.TWO.defaults;
		MinecraftClient.getInstance().openScreen(new Screen(new SignalPresetScreen(null, null, false, 0, initial, initial, false, ignored -> {})));
	}

	static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.signal_preset_" + key, args);
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
		if (world == null) {
			world = MinecraftClient.getInstance().getWorldMapped();
			if (world != null) send(Operation.READ);
		}
	}

	void initWidgets() {
		buttons.clear();
		formWidth = Math.min(448, width - TEXT_PADDING * 2);
		top = Math.max(0, (height - 222) / 2);
		left = (width - formWidth) / 2;
		half = (formWidth - 4) / 2;
		if (pos == null) {
			button(Page.SELECT, 0, 0, 20, TextHelper.literal("<"), () -> layout(-1));
			button(Page.SELECT, formWidth - 20, 0, 20, TextHelper.literal(">"), () -> layout(1));
		} else {
			selector(FACE, 0, 38, half);
			apply = button(Page.SELECT, 0, 110, half, text("apply"), () -> send(Operation.APPLY_FACE));
			button(Page.SELECT, 0, 148, half, text("save"), () -> show(Page.SAVE));
		}
		final int x = pos == null ? 0 : half + 4;
		selector(NEW, x, 38, formWidth - x);
		prefer = button(Page.SELECT, x, 110, formWidth - x, text("prefer"), () -> send(Operation.SELECT_NEW));
		manage = button(Page.SELECT, x, 148, formWidth - x, text("manage"), () -> show(Page.MANAGE));
		button(Page.SELECT, 0, 201, formWidth, TextHelper.translatable(pos == null ? "gui.done" : "gui.cancel"), this::onClose2);
		save = button(Page.SAVE, 0, 135, formWidth, text("save"), () -> send(Operation.SAVE));
		selector(MANAGE, 0, 28, formWidth);
		rename = button(Page.MANAGE, formWidth - 74, 108, 74, text("rename"), () -> send(Operation.RENAME));
		if (pos != null) update = button(Page.MANAGE, 0, 135, half, text("update"), () -> confirm(Operation.UPDATE));
		delete = button(Page.MANAGE, x, 135, formWidth - x, text("delete"), () -> confirm(Operation.DELETE));
		for (Page mode : new Page[]{Page.SAVE, Page.MANAGE}) {
			button(mode, 0, 201, formWidth, TextHelper.translatable("gui.back"), this::onClose2);
		}
		for (int i = 0; i < options.length; i++) {
			final int index = i;
			options[i] = button(Page.LIST, 0, 38 + i * 22, formWidth, TextHelper.literal(""), () -> select(names(list).get(offset + index)));
		}
		prev = button(Page.LIST, 0, 174, 20, TextHelper.literal("<"), () -> page(-1));
		next = button(Page.LIST, formWidth - 20, 174, 20, TextHelper.literal(">"), () -> page(1));
		button(Page.LIST, 0, 201, formWidth, TextHelper.translatable("gui.back"), this::onClose2);
		if (name != null) addChild(new ClickableWidget(name));
		refresh();
	}

	private ButtonWidgetExtension button(Page mode, int x, int y, int size, MutableText message, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, size, SQUARE_SIZE, message, ignored -> action.run());
		addChild(new ClickableWidget(button));
		buttons.put(button, mode);
		return button;
	}

	private void selector(int slot, int x, int y, int size) {
		final Page mode = slot == MANAGE ? Page.MANAGE : Page.SELECT;
		button(mode, x, y, 20, TextHelper.literal("<"), () -> cycle(slot, -1));
		selectors[slot] = button(mode, x + 22, y, size - 44, TextHelper.literal(""), () -> {
			list = slot;
			offset = Math.max(0, names(slot).indexOf(selected[slot])) / options.length * options.length;
			show(Page.LIST);
		});
		button(mode, x + size - 20, y, 20, TextHelper.literal(">"), () -> cycle(slot, 1));
	}

	private List<String> names(int slot) {
		final List<String> names = new ArrayList<>();
		if (slot == FACE && (selected[FACE] == null || library.matchingName(draft) == null)) names.add(null);
		if (slot != MANAGE) names.add(SignalPresets.MOD_DEFAULT);
		names.addAll(library.saved.keySet());
		return names;
	}

	private static String label(@Nullable String name) {
		return name == null ? text("custom").getString() : name.isEmpty() ? text("default").getString() : name;
	}

	private void cycle(int slot, int step) {
		final List<String> names = names(slot);
		if (names.isEmpty()) return;
		list = slot;
		select(names.get(Math.floorMod(names.indexOf(selected[slot]) + step, names.size())));
	}

	private void select(@Nullable String value) {
		selected[list] = value;
		show(list == MANAGE ? Page.MANAGE : Page.SELECT);
	}

	private void layout(int step) {
		final Layout[] layouts = Layout.values();
		library = empty(layouts[Math.floorMod(library.layout.ordinal() + step, layouts.length)]);
		Arrays.fill(selected, null);
		send(Operation.READ);
	}

	private void page(int step) {
		offset += step * options.length;
		refresh();
	}

	private void show(Page mode) {
		page = mode;
		status = "";
		confirm = null;
		refresh();
		if (mode == Page.SAVE || mode == Page.MANAGE) name.setText2(mode == Page.SAVE ? "" : selected[MANAGE]);
	}

	@Override
	public void onClose2() {
		if (page == Page.SELECT) super.onClose2();
		else if (page == Page.LIST && list == MANAGE) show(Page.MANAGE);
		else show(Page.SELECT);
	}

	private void confirm(Operation action) {
		if (confirm == action) send(action);
		else {
			confirm = action;
			status = action == Operation.DELETE ? "confirm_delete" : "confirm_update";
			refresh();
		}
	}

	private void refresh() {
		final boolean ready = pending == 0;
		buttons.forEach((button, mode) -> {
			button.visible = page == mode;
			button.active = ready;
		});
		if (apply != null) apply.active = ready && selected[FACE] != null;
		prefer.active = ready && selected[NEW] != null && !selected[NEW].equals(library.placement);
		manage.active = ready && !library.saved.isEmpty();
		rename.active = ready && selected[MANAGE] != null;
		delete.active = ready && selected[MANAGE] != null;
		if (update != null) update.active = ready && selected[MANAGE] != null;
		save.active = ready && library.saved.size() < SignalPresets.MAX_NAMES;
		if (page == Page.LIST) {
			final List<String> choices = names(list);
			for (int i = 0; i < options.length; i++) {
				options[i].visible = offset + i < choices.size();
				if (options[i].visible) {
					final String choice = choices.get(offset + i);
					options[i].setMessage2(new Text(TextHelper.literal((Objects.equals(choice, selected[list]) ? "> " : "") + label(choice)).data));
				}
			}
			prev.active = offset > 0;
			next.active = offset + options.length < choices.size();
		}
		if (page == Page.SAVE || page == Page.MANAGE) {
			if (name == null) {
				name = new TextFieldWidgetExtension(0, 0, 0, 18, SignalPresets.NAME_LENGTH, TextCase.DEFAULT, null, text("name").getString());
				addChild(new ClickableWidget(name));
			}
			IDrawing.setPositionAndWidth(name, left + 2, top + (page == Page.SAVE ? 29 : 109), formWidth - (page == Page.SAVE ? 4 : 80));
			name.setVisible2(true);
			name.setEditable2(ready);
		} else if (name != null) {
			name.setTextFieldFocused2(false);
			name.setVisible2(false);
		}
	}

	private void send(Operation action) {
		if (pending != 0) return;
		final String typed = name == null ? "" : name.getText2().trim();
		if ((action == Operation.SAVE || action == Operation.RENAME) && !library.canName(typed, action == Operation.SAVE ? null : selected[MANAGE])) {
			status = "invalid";
			return;
		}
		final String key = action == Operation.READ ? "" : action == Operation.SAVE ? typed :
				selected[action == Operation.APPLY_FACE ? FACE : action == Operation.SELECT_NEW ? NEW : MANAGE];
		final SignalLampPreset colors = action == Operation.APPLY_FACE ? SignalLampPreset.capture(original) :
				action == Operation.SAVE || action == Operation.UPDATE ? SignalLampPreset.capture(draft) : null;
		operation = action;
		pending = ++nextRequest;
		ticks = 0;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSignalPresets(pending, Init.getWorldId(new World(world.data)),
				library, action, key, action == Operation.RENAME ? typed : "", colors, pos, back, token));
		refresh();
	}

	public static void receive(long request, boolean accepted, Library snapshot) {
		final Screen screen = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (screen != null && screen.data instanceof SignalPresetScreen) {
			final SignalPresetScreen editor = (SignalPresetScreen) screen.data;
			if (editor.valid()) editor.update(request, accepted, snapshot);
		}
	}

	void update(long request, boolean accepted, Library snapshot) {
		if (request != pending || snapshot.layout != library.layout) return;
		pending = 0;
		library = snapshot;
		confirm = null;
		if (!accepted || operation == Operation.READ || operation == null) {
			selected[FACE] = library.matchingName(draft);
			selected[NEW] = library.placement;
			status = accepted ? "" : "stale";
		} else if (operation == Operation.APPLY_FACE) {
			final SignalAppearance current = ((ConfigurableSignalEntity) world.getBlockEntity(pos).data).getProfiles(back).get(SignalProfiles.DEFAULT_ROUTE);
			applied.accept(library.find(selected[FACE]).apply(current));
			return;
		} else if (operation == Operation.SAVE) {
			show(Page.SELECT);
			status = "saved";
		} else {
			for (int slot = 0; slot < selected.length; slot++) {
				if (selected[slot] != null && library.find(selected[slot]) == null) {
					selected[slot] = operation == Operation.RENAME ? name.getText2().trim() : slot == NEW ? library.placement : null;
				}
			}
			status = "changed";
		}
		if (selected[MANAGE] == null || !library.saved.containsKey(selected[MANAGE])) {
			selected[MANAGE] = library.saved.isEmpty() ? null : library.saved.keySet().iterator().next();
		}
		if (page == Page.MANAGE) {
			if (selected[MANAGE] == null) page = Page.SELECT;
			else name.setText2(selected[MANAGE]);
		}
		refresh();
	}

	private boolean valid() {
		return validTarget(world, pos, token);
	}

	static boolean validTarget(ClientWorld world, @Nullable BlockPos pos, long token) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld current = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (world == null || current == null || current.data != world.data || player == null || SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null) return false;
		if (pos == null) return true;
		if (player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 || !current.isRegionLoaded(pos, pos)) return false;
		final BlockEntity entity = current.getBlockEntity(pos);
		return entity != null && entity.data instanceof ConfigurableSignalEntity && ((ConfigurableSignalEntity) entity.data).getEditToken() == token;
	}

	@Override
	public void tick2() {
		if (!valid()) {
			MinecraftClient.getInstance().openScreen(null);
			return;
		}
		if (name != null && name.isVisible2()) name.tick2();
		if (pending != 0 && ++ticks >= 120) {
			pending = 0;
			send(Operation.READ);
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final String layout = text(library.layout.name().toLowerCase(Locale.ROOT)).getString();
		if (page == Page.SELECT) {
			final String context = (pos == null ? text("title") : TextHelper.translatable(back ? "gui.mtr.signal_back_face" : "gui.mtr.signal_front_face")).getString();
			line(graphics, context + "  /  " + layout, 6, formWidth - 48, ARGB_WHITE);
			if (pos != null) {
				label(graphics, FACE);
				preview(graphics, FACE, left, half, 62);
			}
			label(graphics, NEW);
			final int x = pos == null ? 0 : half + 4;
			preview(graphics, NEW, left + x, formWidth - x, 62);
			line(graphics, text("current", label(library.placement)).getString(), 135, formWidth, 0xFF96D9FF);
			line(graphics, text(pos == null ? "shortcut" : "hint").getString(), 188, formWidth, ARGB_LIGHT_GRAY);
		} else if (page == Page.LIST) {
			line(graphics, text(list == FACE ? "face" : list == NEW ? "new" : "manage").getString(), 15, formWidth, ARGB_WHITE);
			line(graphics, (1 + offset / options.length) + " / " + ((names(list).size() + options.length - 1) / options.length), 180, formWidth - 44, ARGB_WHITE);
		} else {
			final boolean saveCopy = page == Page.SAVE;
			line(graphics, text(saveCopy ? "save" : "manage").getString() + "  /  " + layout, 6, formWidth, ARGB_WHITE);
			if (!saveCopy) label(graphics, MANAGE);
			preview(graphics, saveCopy ? -1 : MANAGE, left, formWidth, 56);
			line(graphics, text(saveCopy ? "copy" : "stored").getString(), 160, formWidth, ARGB_LIGHT_GRAY);
		}
		final String message = pending != 0 ? "loading" : page == Page.SAVE && !save.active ? "full" : status;
		if (!message.isEmpty()) line(graphics, text(message).getString(), 175, formWidth, 0xFFFFCF69);
	}

	private void label(GraphicsHolder graphics, int slot) {
		final ButtonWidgetExtension selector = selectors[slot];
		final int center = selector.getX2() + selector.getWidth2() / 2;
		if (slot != MANAGE) graphics.drawCenteredText(text(slot == FACE ? "face" : "new"), center, top + 25, ARGB_WHITE);
		SignalPathText.line(graphics, label(selected[slot]) + "  \u25be", center, selector.getY2() + TEXT_PADDING, selector.getWidth2() - 6, ARGB_WHITE);
	}

	private void preview(GraphicsHolder graphics, int slot, int x, int size, int y) {
		final SignalLampPreset lamps = slot < 0 ? null : library.find(selected[slot]);
		final SignalAppearance preview = lamps == null ? (pos == null ? library.layout.defaults : draft) : lamps.apply(library.layout.defaults);
		drawPreview(graphics, preview, x, top + y, size, false);
	}

	static void drawPreview(GraphicsHolder graphics, SignalAppearance preview, int x, int y, int size, boolean indicators) {
		final GuiDrawing drawing = new GuiDrawing(graphics);
		for (int state = 0; state < HEADINGS.length; state++) {
			final int center = x + (state * 2 + 1) * size / 8;
			SignalPathText.line(graphics, TextHelper.translatable("gui.mtr.signal_paths_" + HEADINGS[state]).getString(), center, y, size / 4 - 6, ARGB_LIGHT_GRAY);
			drawing.beginDrawingRectangle();
			final int start = y + 28 - preview.layout.lampCount * 4;
			drawing.drawRectangle(center - 6, start - 2, center + 6, start + 8 * preview.layout.lampCount, ARGB_BACKGROUND);
			for (int lamp = 0; lamp < preview.layout.lampCount; lamp++) {
				final int color = preview.getColor(SignalAppearance.State.forDistance(state), lamp);
				final int lampY = start + lamp * 8;
				drawing.drawRectangle(center - 4, lampY, center + 4, lampY + 6, color == SignalAppearance.UNLIT ? 0xFF48484C : ARGB_BLACK | color);
				if (color == SignalAppearance.UNLIT) drawing.drawRectangle(center - 2, lampY + 2, center + 2, lampY + 4, ARGB_LIGHT_GRAY);
			}
			drawing.finishDrawingRectangle();
			if (indicators && preview.layout == Layout.VR_INDICATOR) {
				final SignalAppearance.State row = SignalAppearance.State.forDistance(state);
				final String left = preview.getLeftDisplay(row), right = preview.getRightDisplay(row);
				graphics.drawCenteredText((left.isEmpty() ? "–" : left) + "   " + (right.isEmpty() ? "–" : right), center, y + 44, ARGB_WHITE);
			}
		}
	}

	private void line(GraphicsHolder graphics, String value, int y, int max, int color) {
		SignalPathText.line(graphics, value, width / 2, top + y, max, color);
	}
}
