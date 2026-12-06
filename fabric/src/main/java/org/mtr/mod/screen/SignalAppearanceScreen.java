package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Consumer;

final class SignalAppearanceScreen extends MTRScreenBase implements IGui {

	private final int[] colors;
	private final int[] initialColors;
	private final SignalAppearance originalAppearance;
	private final BlockPos pos;
	private final Consumer<SignalAppearance> save;
	private static final State[] STATES = {State.STOP, State.NEXT_STOP, State.SECOND_STOP, State.PROCEED};
	private static final int[] PRESETS = {SignalAppearance.UNLIT, SignalAppearance.RED, SignalAppearance.YELLOW, SignalAppearance.GREEN};
	private static final int ROW_HEIGHT = TEXT_HEIGHT + TEXT_FIELD_PADDING * 2 + SQUARE_SIZE;

	SignalAppearanceScreen(SignalColorScreen parent, BlockPos pos, SignalAppearance appearance, Consumer<SignalAppearance> save) {
		super(parent);
		this.pos = pos;
		originalAppearance = appearance;
		this.save = save;
		initialColors = appearance.toArray();
		colors = initialColors.clone();
	}

	@Override
	protected void init2() {
		super.init2();
		final int lampCount = originalAppearance.layout.lampCount;
		final int column = columnWidth();
		final int left = (width - lampCount * column) / 2;
		for (int row = 0; row < STATES.length; row++) {
			final int y = SQUARE_SIZE + row * ROW_HEIGHT + TEXT_HEIGHT + TEXT_FIELD_PADDING;
			for (int lamp = 0; lamp < lampCount; lamp++) {
				addLampButtons(STATES[row].ordinal() * lampCount + lamp, left + lamp * column, y, column);
			}
		}
		final int y = SQUARE_SIZE + STATES.length * ROW_HEIGHT;
		place(new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_COPY_APPEARANCE_TO_BRUSH.getMutableText(), button ->
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateSignalAppearance.CopyToBrush(pos, editedAppearance()))), TEXT_PADDING, y + SQUARE_SIZE, width - TEXT_PADDING * 2);
		place(new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_RESET_SIGNAL_LAMPS.getMutableText(), button -> finish(originalAppearance.layout.defaults)), TEXT_PADDING, y, width / 2 - TEXT_PADDING * 2);
		place(new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.done"), button -> finish(editedAppearance())), width / 2, y, width / 2 - TEXT_PADDING);
	}

	private void addLampButtons(int index, int x, int y, int column) {
		final ButtonWidgetExtension preset = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, label(colors[index]), button -> {
			final int color = colors[index];
			int next = 0;
			for (int j = 0; j < PRESETS.length; j++) {
				if (color == PRESETS[j]) next = (j + 1) % PRESETS.length;
			}
			colors[index] = PRESETS[next];
			button.setMessage(new Text(label(colors[index]).data));
		});
		place(preset, x, y, column - 28);
		place(new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("RGB"), button -> {
			final int initial = colors[index] == SignalAppearance.UNLIT ? RGB_WHITE : colors[index];
			MinecraftClient.getInstance().openScreen(new Screen(new WidgetColorSelector.ColorSelectorScreen(initial, color -> {
				colors[index] = color;
				MinecraftClient.getInstance().openScreen(new Screen(this));
			})));
		}), x + column - 28, y, 26);
	}

	private SignalAppearance editedAppearance() {
		return Arrays.equals(colors, initialColors) ? originalAppearance : originalAppearance.layout.fromArray(colors);
	}

	private void finish(SignalAppearance appearance) {
		save.accept(appearance);
		onClose2();
	}

	private void place(ButtonWidgetExtension button, int x, int y, int w) {
		IDrawing.setPositionAndWidth(button, x, y, w);
		addChild(new ClickableWidget(button));
	}

	private int columnWidth() {
		return Math.min(110, (width - TEXT_PADDING * 2) / originalAppearance.layout.lampCount);
	}

	private static MutableText label(int color) {
		switch (color) {
			case SignalAppearance.UNLIT: return TranslationProvider.GUI_MTR_LAMP_UNLIT.getMutableText();
			case SignalAppearance.RED: return TextHelper.translatable("color.minecraft.red");
			case SignalAppearance.YELLOW: return TextHelper.translatable("color.minecraft.yellow");
			case SignalAppearance.GREEN: return TextHelper.translatable("color.minecraft.green");
			default: return TextHelper.literal(String.format(Locale.ROOT, "#%06X", color));
		}
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		final int lampCount = originalAppearance.layout.lampCount;
		final int column = columnWidth();
		final int left = (width - lampCount * column) / 2;
		graphics.drawCenteredText(TranslationProvider.GUI_MTR_TOP_LAMP.getMutableText(), left + column / 2, TEXT_PADDING, ARGB_WHITE);
		if (lampCount == 3) {
			graphics.drawCenteredText(TranslationProvider.GUI_MTR_MIDDLE_LAMP.getMutableText(), left + 3 * column / 2, TEXT_PADDING, ARGB_WHITE);
		} else if (lampCount == 4) {
			graphics.drawCenteredText(TranslationProvider.GUI_MTR_SECOND_LAMP.getMutableText(), left + 3 * column / 2, TEXT_PADDING, ARGB_WHITE);
			graphics.drawCenteredText(TranslationProvider.GUI_MTR_THIRD_LAMP.getMutableText(), left + 5 * column / 2, TEXT_PADDING, ARGB_WHITE);
		}
		final MutableText bottomLabel = originalAppearance.layout == SignalAppearance.Layout.VR_CAUTION
				? TranslationProvider.GUI_MTR_CAUTION_LAMP.getMutableText()
				: TranslationProvider.GUI_MTR_BOTTOM_LAMP.getMutableText();
		graphics.drawCenteredText(bottomLabel, left + lampCount * column - column / 2, TEXT_PADDING, ARGB_WHITE);
		for (int i = 0; i < STATES.length; i++) {
			final State state = STATES[i];
			final MutableText name = TextHelper.translatable("gui.mtr.signal_" + state.name().toLowerCase(Locale.ROOT));
			graphics.drawText(name, left, SQUARE_SIZE + i * ROW_HEIGHT, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		}
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
