package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.function.Consumer;

final class SignalAppearanceScreen extends MTRScreenBase implements IGui {

	static final State[] STATES = {State.STOP, State.NEXT_STOP, State.SECOND_STOP, State.PROCEED};
	private static final int[] PRESETS = {SignalAppearance.UNLIT, SignalAppearance.RED, SignalAppearance.YELLOW, SignalAppearance.GREEN};
	private static final String[] ARROWS = {"\u2190", "\u2191", "\u2192"};
	private final BlockPos pos;
	private final boolean back;
	private final int routeColor;
	private final MutableText title;
	private final Consumer<SignalAppearance> save;
	private final SignalRouteScreen routes;
	private final SignalAppearance original;
	private final long token;
	private final ButtonWidgetExtension[] lamps;
	private final TextFieldWidgetExtension leftBox;
	private final TextFieldWidgetExtension rightBox;
	private SignalAppearance appearance;
	private int stateIndex;

	SignalAppearanceScreen(SignalRouteScreen parent, BlockPos pos, boolean back, int routeColor, MutableText title, SignalAppearance appearance, int stateIndex, Consumer<SignalAppearance> save) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.routeColor = routeColor;
		this.title = title;
		this.appearance = appearance;
		original = appearance;
		routes = parent;
		token = parent.getEditToken();
		this.stateIndex = stateIndex;
		this.save = save;
		lamps = new ButtonWidgetExtension[appearance.layout.lampCount];
		if (appearance.layout == SignalAppearance.Layout.VR_INDICATOR) {
			final String off = TranslationProvider.GUI_MTR_LAMP_UNLIT.getString();
			leftBox = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 1, TextCase.DEFAULT, "[^A-Za-z0-9\u2190\u2191\u2192]", off);
			rightBox = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 3, TextCase.DEFAULT, "[^0-9]", off);
			leftBox.setChangedListener2(value -> editDisplays(value, this.appearance.getRightDisplay(state())));
			rightBox.setChangedListener2(value -> editDisplays(this.appearance.getLeftDisplay(state()), value));
		} else {
			leftBox = null;
			rightBox = null;
		}
	}

	@Override
	protected void init2() {
		super.init2();
		initWidgets();
	}

	void initWidgets() {
		final int left = left();
		final int width = formWidth();
		final int top = top();
		addButton(left, top + 20, SQUARE_SIZE, TextHelper.literal("<"), () -> switchState(-1));
		addButton(left + width - SQUARE_SIZE, top + 20, SQUARE_SIZE, TextHelper.literal(">"), () -> switchState(1));
		final int column = width / lamps.length;
		for (int i = 0; i < lamps.length; i++) {
			final int lamp = i;
			final int x = left + i * column;
			lamps[i] = addButton(x, top + 60, column - 27, label(appearance.getColor(state(), i)), () -> cycleColor(lamp));
			addButton(x + column - 26, top + 60, 24, TextHelper.literal("RGB"), () -> openColorPicker(lamp));
		}
		if (leftBox != null) {
			final int half = width / 2;
			final int row = top + 100;
			final int buttonWidth = 18;
			IDrawing.setPositionAndWidth(leftBox, left + 2, row, half - ARROWS.length * buttonWidth - 8);
			IDrawing.setPositionAndWidth(rightBox, left + half + 2, row, half - 6);
			addChild(new ClickableWidget(leftBox));
			addChild(new ClickableWidget(rightBox));
			for (int i = 0; i < ARROWS.length; i++) {
				final String arrow = ARROWS[i];
				addButton(left + half - (ARROWS.length - i) * buttonWidth - 2, row, buttonWidth - 1, TextHelper.literal(arrow), () -> leftBox.setText2(arrow));
			}
		}
		final boolean defaultRoute = routeColor == SignalProfiles.DEFAULT_ROUTE;
		final int presets = top + (leftBox == null ? 92 : 134);
		if (defaultRoute) {
			addButton(left, presets, width / 2 - 1, SignalPresetScreen.text("save"), () -> presets(true));
			addButton(left + width / 2 + 1, presets, width / 2 - 1, SignalPresetScreen.text("title"), () -> presets(false));
		} else {
			addButton(left, presets, width / 2 - 1, SignalTemplateScreen.text("save"), () -> templates(true));
			addButton(left + width / 2 + 1, presets, width / 2 - 1, SignalTemplateScreen.text("title"), () -> templates(false));
		}
		final int actions = presets + 22;
		addButton(left, actions, width, TranslationProvider.GUI_MTR_COPY_APPEARANCE_TO_BRUSH.getMutableText(), () ->
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateSignalAppearance.CopyToBrush(pos, back, routeColor, appearance, token)));
		addButton(left, actions + 22, width / 2 - 1,
				defaultRoute ? TranslationProvider.GUI_MTR_RESET_SIGNAL_LAMPS.getMutableText() : TextHelper.translatable("gui.mtr.signal_use_face_default"),
				() -> finish(defaultRoute ? SignalLampPreset.capture(appearance.layout.defaults).apply(appearance) : null));
		addButton(left + width / 2 + 1, actions + 22, width / 2 - 1, TextHelper.translatable(defaultRoute ? "gui.done" : "gui.mtr.signal_save_override"), () -> finish(appearance));
		refreshState();
	}

	private void presets(boolean saveCopy) {
		MinecraftClient.getInstance().openScreen(new Screen(new SignalPresetScreen(this, pos, back, token, original, appearance, saveCopy, merged -> {
			routes.presetApplied(merged);
			MinecraftClient.getInstance().openScreen(new Screen(routes));
		})));
	}

	private void templates(boolean saveCopy) {
		MinecraftClient.getInstance().openScreen(new Screen(new SignalTemplateScreen(this, pos, token, title, appearance, saveCopy, edited -> appearance = edited)));
	}

	private State state() {
		return STATES[stateIndex];
	}

	static MutableText stateName(State state) {
		return TextHelper.translatable("gui.mtr.signal_" + state.name().toLowerCase(Locale.ROOT));
	}

	private void switchState(int step) {
		stateIndex = Math.floorMod(stateIndex + step, STATES.length);
		refreshState();
	}

	private void refreshState() {
		for (int i = 0; i < lamps.length; i++) {
			lamps[i].setMessage2(new Text(label(appearance.getColor(state(), i)).data));
		}
		if (leftBox != null) {
			leftBox.setText2(appearance.getLeftDisplay(state()));
			rightBox.setText2(appearance.getRightDisplay(state()));
		}
	}

	private void editDisplays(String left, String right) {
		if (!left.equals(appearance.getLeftDisplay(state())) || !right.equals(appearance.getRightDisplay(state()))) {
			appearance = appearance.withDisplays(state(), left, right);
		}
	}

	private void cycleColor(int lamp) {
		final int color = appearance.getColor(state(), lamp);
		int next = 0;
		for (int i = 0; i < PRESETS.length; i++) {
			if (color == PRESETS[i]) next = (i + 1) % PRESETS.length;
		}
		setColor(lamp, PRESETS[next]);
	}

	private void openColorPicker(int lamp) {
		final int current = appearance.getColor(state(), lamp);
		MinecraftClient.getInstance().openScreen(new Screen(new WidgetColorSelector.ColorSelectorScreen(current == SignalAppearance.UNLIT ? RGB_WHITE : current, color -> {
			setColor(lamp, color);
			MinecraftClient.getInstance().openScreen(new Screen(this));
		})));
	}

	private void setColor(int lamp, int color) {
		if (appearance.getColor(state(), lamp) == color) return;
		final int[] colors = appearance.toArray();
		colors[state().ordinal() * lamps.length + lamp] = color;
		appearance = appearance.withColors(colors);
		lamps[lamp].setMessage2(new Text(label(color).data));
	}

	private ButtonWidgetExtension addButton(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, value -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void finish(@Nullable SignalAppearance saved) {
		save.accept(saved);
		onClose2();
	}

	private int formWidth() {
		return Math.min(420, width - TEXT_PADDING * 2);
	}

	private int left() {
		return (width - formWidth()) / 2;
	}

	private int top() {
		return Math.max(0, (height - (leftBox == null ? 158 : 200)) / 2);
	}

	private static MutableText label(int color) {
		switch (color) {
			case SignalAppearance.UNLIT: return TranslationProvider.GUI_MTR_LAMP_UNLIT.getMutableText();
			case SignalAppearance.RED: return TextHelper.translatable("color.minecraft.red");
			case SignalAppearance.YELLOW: return TextHelper.translatable("color.minecraft.orange");
			case SignalAppearance.GREEN: return TextHelper.translatable("color.minecraft.green");
			default: return TextHelper.literal(String.format(Locale.ROOT, "#%06X", color));
		}
	}

	private MutableText lampLabel(int lamp) {
		if (lamp == 0) return TranslationProvider.GUI_MTR_TOP_LAMP.getMutableText();
		if (lamp == lamps.length - 1) return (appearance.layout == SignalAppearance.Layout.VR_CAUTION ?
				TranslationProvider.GUI_MTR_CAUTION_LAMP : TranslationProvider.GUI_MTR_BOTTOM_LAMP).getMutableText();
		if (lamps.length == 3) return TranslationProvider.GUI_MTR_MIDDLE_LAMP.getMutableText();
		return (lamp == 1 ? TranslationProvider.GUI_MTR_SECOND_LAMP : TranslationProvider.GUI_MTR_THIRD_LAMP).getMutableText();
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final int left = left();
		final int top = top();
		SignalPathText.line(graphics, title.getString(), width / 2, top + TEXT_PADDING, formWidth(), ARGB_WHITE);
		graphics.drawCenteredText(stateName(state()), width / 2, top + 26, ARGB_WHITE);
		final int column = formWidth() / lamps.length;
		for (int i = 0; i < lamps.length; i++) {
			graphics.drawCenteredText(lampLabel(i), left + i * column + column / 2, top + 48, ARGB_WHITE);
		}
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		for (int i = 0; i < lamps.length; i++) {
			final int color = appearance.getColor(state(), i);
			final int x = left + i * column;
			drawing.drawRectangle(x, top + 80, x + column - 2, top + 83, color == SignalAppearance.UNLIT ? ARGB_BACKGROUND : ARGB_BLACK | color);
		}
		drawing.finishDrawingRectangle();
		if (leftBox != null) {
			graphics.drawText(TextHelper.translatable("gui.mtr.signal_left_box"), left, top + 88, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			graphics.drawText(TextHelper.translatable("gui.mtr.signal_right_box"), left + formWidth() / 2, top + 88, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		}
	}

	@Override
	public void tick2() {
		if (leftBox != null) {
			leftBox.tick2();
			rightBox.tick2();
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
