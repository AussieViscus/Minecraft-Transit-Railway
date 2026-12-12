package org.mtr.mod.screen;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.CurveSpeedSignConfig;
import org.mtr.mod.data.CurveSpeedSignConfig.*;
import org.mtr.mod.data.IGui;
import org.mtr.mod.packet.PacketUpdateCurveSpeedSign;
import org.mtr.mod.render.RenderCurveSpeedSign;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public final class CurveSpeedSignScreen extends MTRScreenBase implements IGui {

	private static final int ROW = SQUARE_SIZE + TEXT_FIELD_PADDING;
	private static final String KEY = "gui.mtr.curve_sign_";
	private final MutableText[] labels = {
			TextHelper.translatable(KEY + "speed"), TextHelper.translatable(KEY + "color"), TextHelper.translatable(KEY + "arrow"),
			TextHelper.translatable(KEY + "letter"), TextHelper.translatable(KEY + "style")
	};
	private final BlockPos pos;
	private final TextFieldWidgetExtension speed = new TextFieldWidgetExtension(0, 0, 120, SQUARE_SIZE, labels[0], 3, TextCase.DEFAULT, "[^0-9]", "");
	private final Map<Enum<?>, ButtonWidgetExtension> choices = new HashMap<>();
	private ButtonWidgetExtension done;
	private Arrow arrow;
	private Color color;
	private Letter letter;
	private Style style;
	private CurveSpeedSignConfig preview;
	private int left, top, previewSize;

	public CurveSpeedSignScreen(BlockPos pos, CurveSpeedSignConfig config) {
		this.pos = pos;
		speed.setText2(config.speed);
		arrow = config.arrow;
		color = config.color;
		letter = config.letter;
		style = config.style;
		preview = config;
	}

	@Override
	protected void init2() {
		super.init2();
		final int formWidth = Math.min(400, width - TEXT_PADDING * 2);
		left = (width - formWidth) / 2;
		top = Math.max(0, (height - 7 * ROW) / 2);
		int labelWidth = 0;
		for (final MutableText label : labels) labelWidth = Math.max(labelWidth, GraphicsHolder.getTextWidth(label));
		previewSize = Math.min(5 * ROW, Math.max(64, formWidth - labelWidth - 2 * TEXT_PADDING - 132));
		final int x = left + previewSize + labelWidth + 2 * TEXT_PADDING;
		final int inputWidth = left + formWidth - x;
		IDrawing.setPositionAndWidth(speed, x + 2, top + ROW, inputWidth - TEXT_FIELD_PADDING);
		addChild(new ClickableWidget(speed));
		addChoices(x, top + 2 * ROW, inputWidth, Color.values(), value -> color = value);
		addChoices(x, top + 3 * ROW, inputWidth, new Arrow[]{Arrow.LEFT, Arrow.NONE, Arrow.RIGHT}, value -> arrow = value);
		addChoices(x, top + 4 * ROW, inputWidth, Letter.values(), value -> letter = value);
		addChoices(x, top + 5 * ROW, inputWidth, Style.values(), value -> style = value);

		final int actions = top + 6 * ROW + TEXT_PADDING;
		done = addButton(left, actions, formWidth / 2 - 2, TextHelper.translatable("gui.done"), this::save);
		addButton(left + formWidth / 2 + 2, actions, formWidth / 2 - 2, TextHelper.translatable("gui.cancel"), this::onClose2);
		speed.setChangedListener2(value -> refresh());
		refresh();
	}

	private <T extends Enum<T>> void addChoices(int x, int y, int width, T[] values, Consumer<T> select) {
		for (int i = 0; i < values.length; i++) {
			final T value = values[i];
			final int start = (width + 2) * i / values.length;
			final int end = (width + 2) * (i + 1) / values.length;
			choices.put(value, addButton(x + start, y, end - start - 2, label(value), () -> {
				select.accept(value);
				refresh();
			}));
		}
	}

	private static MutableText label(Enum<?> value) {
		if (value instanceof Letter && value != Letter.NONE) return TextHelper.literal(value.name());
		return TextHelper.translatable((value instanceof Color ? "color.minecraft." : KEY) + value.name().toLowerCase(Locale.ROOT));
	}

	private ButtonWidgetExtension addButton(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, b -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private boolean selected(Enum<?> value) {
		return value == color || value == arrow || value == letter || (letter != Letter.NONE && value == style);
	}

	private void refresh() {
		choices.forEach((value, button) -> button.active = !selected(value) && (!(value instanceof Style) || letter != Letter.NONE));
		done.active = CurveSpeedSignConfig.isValidSpeed(speed.getText2());
		if (done.active) preview = new CurveSpeedSignConfig(speed.getText2(), arrow, color, letter, style);
	}

	private void save() {
		if (!done.active) return;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateCurveSpeedSign(pos, preview));
		onClose2();
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredText(TextHelper.translatable("block.mtr.curve_speed_sign"), width / 2, top + TEXT_PADDING, ARGB_WHITE);
		for (int i = 0; i < labels.length; i++) {
			final int tint = i == 0 && !done.active ? 0xFFFF7777 : i == 4 && letter == Letter.NONE ? ARGB_LIGHT_GRAY : ARGB_WHITE;
			graphics.drawText(labels[i], left + previewSize + TEXT_PADDING, top + (i + 1) * ROW + TEXT_PADDING, tint, false, GraphicsHolder.getDefaultLight());
		}
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		choices.forEach((value, button) -> {
			if (selected(value)) {
				final int y = button.getY2() + SQUARE_SIZE;
				drawing.drawRectangle(button.getX2(), y, button.getX2() + button.getWidth2(), y + 2, 0xFFFFBE24);
			}
		});
		drawing.finishDrawingRectangle();
		if (done.active) RenderCurveSpeedSign.drawPreview(graphics, preview, left, top + ROW + (5 * ROW - previewSize) / 2, previewSize);
	}

	@Override
	public void tick2() {
		speed.tick2();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
