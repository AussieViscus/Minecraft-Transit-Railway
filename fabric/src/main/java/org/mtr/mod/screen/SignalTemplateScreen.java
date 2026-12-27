package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.*;
import org.mtr.mod.data.SignalPathTemplates.Library;
import org.mtr.mod.data.SignalPresets.Operation;
import org.mtr.mod.packet.PacketSignalTemplates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/** A template only changes the editor draft. Saving the path still goes through the normal face edit. */
public final class SignalTemplateScreen extends MTRScreenBase implements IGui {

	private static long nextRequest;
	private final BlockPos pos;
	private final long token;
	private final MutableText title;
	private final SignalAppearance draft;
	private final boolean saveCopy;
	private final Consumer<SignalAppearance> use;
	private final List<String> choices = new ArrayList<>();
	private ClientWorld world;
	private Library paths;
	private SignalPresets.Library lamps;
	private TextFieldWidgetExtension name;
	private ButtonWidgetExtension templates, presets, prev, next, save, rename, update, delete, apply;
	private int top, left, size, index, ticks;
	private boolean lampsOnly;
	private long pending;
	private Operation operation, confirm;
	private String target = "";
	private MutableText status;
	private SignalAppearance preview;

	SignalTemplateScreen(SignalAppearanceScreen parent, BlockPos pos, long token, MutableText title, SignalAppearance draft, boolean saveCopy, Consumer<SignalAppearance> use) {
		super(parent);
		this.pos = pos;
		this.token = token;
		this.title = title;
		this.draft = draft;
		this.saveCopy = saveCopy;
		this.use = use;
		paths = new Library(draft.layout, 0, Collections.emptyMap());
		lamps = new SignalPresets.Library(draft.layout, 0, "", Collections.emptyMap());
		choices.add("");
		preview = draft;
	}

	static MutableText text(String key) {
		return TextHelper.translatable("gui.mtr.signal_template_" + key);
	}

	@Override
	protected void init2() {
		super.init2();
		if (name == null) name = new TextFieldWidgetExtension(0, 0, 0, 18, SignalPresets.NAME_LENGTH, TextCase.DEFAULT, null, text("name").getString());
		initWidgets();
		if (world == null) {
			world = MinecraftClient.getInstance().getWorldMapped();
			if (world != null) send(Operation.READ);
		}
	}

	void initWidgets() {
		top = (height - 222) / 2;
		size = Math.min(420, width - TEXT_PADDING * 2);
		left = (width - size) / 2;
		final int half = (size - 4) / 2;
		templates = button(0, 15, half, text("title"), () -> tab(false, null));
		presets = button(half + 4, 15, half, SignalPresetScreen.text("title"), () -> tab(true, null));
		prev = button(0, 38, 20, TextHelper.literal("<"), () -> select(index - 1));
		next = button(size - 20, 38, 20, TextHelper.literal(">"), () -> select(index + 1));
		if (name != null) {
			IDrawing.setPositionAndWidth(name, left + 2, top + 121, size - 116);
			addChild(new ClickableWidget(name));
		}
		save = button(size - 110, 120, 110, text("copy"), () -> send(Operation.SAVE));
		rename = button(size - 110, 120, 110, SignalPresetScreen.text("rename"), () -> send(Operation.RENAME));
		update = button(0, 143, half, SignalPresetScreen.text("update"), () -> confirm(Operation.UPDATE));
		delete = button(half + 4, 143, half, SignalPresetScreen.text("delete"), () -> confirm(Operation.DELETE));
		apply = button(0, 201, half, text("use"), () -> {
			use.accept(preview);
			onClose2();
		});
		button(half + 4, 201, half, TextHelper.translatable("gui.cancel"), this::onClose2);
		refresh();
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, width, SQUARE_SIZE, label, ignored -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void tab(boolean lampsOnly, String selected) {
		this.lampsOnly = lampsOnly;
		choices.clear();
		choices.add("");
		choices.addAll(lampsOnly ? lamps.saved.keySet() : paths.saved.keySet());
		select(selected == null && choices.size() > 1 ? 1 : Math.max(0, choices.indexOf(selected)));
	}

	private void select(int value) {
		index = Math.floorMod(value, choices.size());
		confirm = null;
		status = null;
		final String key = choices.get(index);
		preview = lampsOnly ? lamps.find(key).apply(draft) : index == 0 ? draft : SignalPathTemplates.apply(paths.saved.get(key), draft);
		if (name != null) name.setText2(key);
		refresh();
	}

	SignalAppearance preview() {
		return preview;
	}

	private void refresh() {
		final boolean ready = pending == 0;
		templates.active = ready && lampsOnly;
		presets.active = ready && !lampsOnly;
		prev.active = next.active = ready && choices.size() > 1;
		save.visible = !lampsOnly && index == 0;
		save.active = ready && paths.saved.size() < SignalPresets.MAX_NAMES;
		rename.visible = update.visible = delete.visible = !lampsOnly && index != 0;
		rename.active = update.active = delete.active = ready;
		apply.active = ready && !save.visible;
		if (name != null) {
			if (lampsOnly) name.setTextFieldFocused2(false);
			name.setVisible2(!lampsOnly);
			name.setEditable2(ready);
		}
	}

	private void confirm(Operation action) {
		if (confirm == action) send(action);
		else {
			confirm = action;
			status = text(action == Operation.UPDATE ? "update" : "delete");
		}
	}

	private void send(Operation action) {
		if (pending != 0) return;
		final String typed = name.getText2().trim();
		final String key = choices.get(index);
		if ((action == Operation.SAVE || action == Operation.RENAME) && !paths.canName(typed, action == Operation.RENAME ? key : null)) {
			status = SignalPresetScreen.text("invalid");
			return;
		}
		operation = action;
		target = action == Operation.SAVE || action == Operation.RENAME ? typed : key;
		pending = ++nextRequest;
		ticks = 0;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSignalTemplates(pending, Init.getWorldId(new World(world.data)), paths,
				action, action == Operation.SAVE ? typed : action == Operation.READ ? "" : key, action == Operation.RENAME ? typed : "",
				action == Operation.SAVE || action == Operation.UPDATE ? draft : null));
		refresh();
	}

	public static void receive(long request, boolean accepted, Library snapshot, SignalPresets.Library defaults) {
		final Screen screen = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (screen != null && screen.data instanceof SignalTemplateScreen) {
			final SignalTemplateScreen editor = (SignalTemplateScreen) screen.data;
			if (SignalPresetScreen.validTarget(editor.world, editor.pos, editor.token)) editor.update(request, accepted, snapshot, defaults);
		}
	}

	void update(long request, boolean accepted, Library snapshot, SignalPresets.Library defaults) {
		if (request != pending || snapshot.layout != draft.layout || defaults.layout != draft.layout) return;
		pending = 0;
		paths = snapshot;
		lamps = defaults;
		if (!accepted || operation == null || operation == Operation.READ) {
			tab(!saveCopy && paths.saved.isEmpty() && !lamps.saved.isEmpty(), saveCopy ? "" : null);
			if (!accepted) status = SignalPresetScreen.text("stale");
		} else {
			tab(false, operation == Operation.DELETE ? null : target);
			status = SignalPresetScreen.text("changed");
		}
	}

	@Override
	public void tick2() {
		if (!SignalPresetScreen.validTarget(world, pos, token)) {
			MinecraftClient.getInstance().openScreen(null);
			return;
		}
		if (name.isVisible2()) name.tick2();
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
		SignalPathText.line(graphics, title.getString(), width / 2, top + 2, size, ARGB_WHITE);
		final String label = index > 0 ? choices.get(index) : (lampsOnly ? SignalPresetScreen.text("default") : text("source")).getString();
		SignalPathText.line(graphics, label + "   " + (index + 1) + " / " + choices.size(), width / 2, top + 44, size - 48, ARGB_WHITE);
		SignalPresetScreen.drawPreview(graphics, preview(), left, top + 62, size, true);
		final MutableText message = pending != 0 ? SignalPresetScreen.text("loading") : save.visible && !save.active ? text("full") : status;
		if (message != null) SignalPathText.line(graphics, message.getString(), width / 2, top + 166, size, 0xFFFFCF69);
		SignalPathText.line(graphics, text(lampsOnly ? "import" : "hint").getString(), width / 2, top + 178, size, ARGB_LIGHT_GRAY);
		SignalPathText.line(graphics, text("commit").getString(), width / 2, top + 189, size, ARGB_LIGHT_GRAY);
	}
}
