package org.mtr.mod.screen;

import org.mtr.core.data.Siding;
import org.mtr.core.data.TrainPerformance;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.TrainPreset;

import java.math.BigDecimal;

/** Edit a draft. Escape and Cancel leave the siding and its sliders alone. */
final class SpeedCurveScreen extends MTRScreenBase implements IGui {

	private static final int TRACTION = 0xFF68E8C5, BRAKING = 0xFFFFBC65;
	private final SidingScreen parent;
	private final TextFieldWidgetExtension[] fields = new TextFieldWidgetExtension[(TrainPerformance.ROWS + 1) * 3];
	private ButtonWidgetExtension apply;
	private int left, top, span, chartHeight;
	private TrainPerformance preview;
	private double peak, maxSpeed;
	private String error;

	SpeedCurveScreen(SidingScreen parent) {
		super(parent);
		this.parent = parent;
		for (int i = 0; i < fields.length; i++) {
			final boolean speed = i % 3 == 0;
			fields[i] = new TextFieldWidgetExtension(0, 0, 80, 17, speed ? 4 : 5, TextCase.DEFAULT, speed ? "\\D" : "[^0-9.]", null);
			fields[i].setChangedListener2(ignored -> validateDraft());
		}
		fields[0].setEditable2(false);
		final Siding siding = parent.savedRailBase;
		final double a = siding.getAcceleration() * 1E6, b = siding.getDeceleration() * 1E6;
		final double[] curve = siding.getSpeedCurve();
		load(a, b, curve.length == 0 ? new double[]{40, a, b, 80, a, b, 120, a, b} : curve);
	}

	static MutableText text(String key) {
		return TextHelper.translatable("gui.mtr.speed_curve_" + key);
	}

	private void load(double a, double b, double[] curve) {
		for (int i = 0; i < fields.length; i++) {
			final double value = i == 0 ? 0 : i == 1 ? a : i == 2 ? b : curve[i - 3];
			fields[i].setText2(BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
		}
		validateDraft();
	}

	@Override
	protected void init2() {
		super.init2();
		span = Math.min(480, width - 16);
		left = (width - span) / 2;
		chartHeight = height >= 252 ? Math.min(88, height - 216) : 0;
		top = Math.max(3, (height - 202 - chartHeight) / 2);
		final TrainPreset[] presets = TrainPreset.values();
		for (int i = 0; i < presets.length; i++) {
			final TrainPreset preset = presets[i];
			final String label = span < 468 ? preset.label.replace("X'Trapolis ", "XT ") : preset.label;
			button(i * span / presets.length, 18, span / presets.length - 2, TextHelper.literal(label),
					() -> load(preset.acceleration, preset.braking, preset.curve()));
		}
		for (int i = 0; i < fields.length; i++) {
			IDrawing.setPositionAndWidth(fields[i], left + i % 3 * span / 3 + 3, top + 59 + i / 3 * 21, span / 3 - 7);
			addChild(new ClickableWidget(fields[i]));
		}
		final int footer = 179 + chartHeight;
		button(0, footer, span / 3 - 2, text("constant"), () -> {
			parent.savedRailBase.setSpeedCurve();
			onClose2();
		});
		button(span / 3, footer, span / 3 - 2, TextHelper.translatable("gui.cancel"), this::onClose2);
		apply = button(2 * span / 3, footer, span / 3 - 2, text("apply"), () -> {
			if (preview == null) return;
			parent.savedRailBase.setAcceleration(preview.acceleration(0));
			parent.savedRailBase.setDeceleration(preview.deceleration(0));
			parent.savedRailBase.setSpeedCurve(points());
			parent.loadSettings();
			onClose2();
		});
		validateDraft();
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, width, SQUARE_SIZE, label, ignored -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private double rate(int index) {
		final BigDecimal value = new BigDecimal(fields[index].getText2());
		if (value.scale() > 2) throw new NumberFormatException();
		return value.doubleValue();
	}

	private double[] points() {
		final double[] points = new double[fields.length - 3];
		for (int i = 0; i < points.length; i++) points[i] = rate(i + 3);
		return points;
	}

	private void validateDraft() {
		if (apply == null) return;
		apply.active = false;
		preview = null;
		error = "rates";
		try {
			final double a = rate(1), b = rate(2);
			if (a < 0.4 || a > 20 || b < 0.4 || b > 20) {
				error = "start";
				return;
			}
			final double[] points = points();
			peak = Math.max(a, b);
			maxSpeed = 0;
			for (int i = 0; i < points.length; i += 3) {
				if (points[i] <= maxSpeed || points[i] > 1000) {
					error = "speeds";
					return;
				}
				maxSpeed = points[i];
				peak = Math.max(peak, Math.max(points[i + 1], points[i + 2]));
			}
			if (!TrainPerformance.valid(points)) return;
			preview = new TrainPerformance(a / 1E6, b / 1E6, points);
			apply.active = true;
		} catch (NumberFormatException ignored) {
			// A field may be empty while the player types.
		}
	}

	@Override
	public void tick2() {
		for (TextFieldWidgetExtension field : fields) field.tick2();
	}

	@Override
	public void onClose2() {
		super.onClose2();
		parent.restoreMagicSpeed();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredText(text("title"), width / 2, top, ARGB_WHITE);
		graphics.drawCenteredText(text("speed"), left + span / 6, top + 45, ARGB_WHITE);
		graphics.drawCenteredText(text("traction"), width / 2, top + 45, TRACTION);
		graphics.drawCenteredText(text("braking"), left + span * 5 / 6, top + 45, BRAKING);
		if (preview != null && chartHeight > 0) drawChart(graphics);
		graphics.drawCenteredText(text(preview == null ? error : "hint"), width / 2, top + 148 + chartHeight, preview == null ? 0xFFFF9999 : ARGB_LIGHT_GRAY);
		graphics.drawCenteredText(text("limit"), width / 2, top + 161 + chartHeight, ARGB_LIGHT_GRAY);
	}

	private void drawChart(GraphicsHolder graphics) {
		final int bottom = top + 139 + chartHeight;
		final GuiDrawing drawing = new GuiDrawing(graphics);
		drawing.beginDrawingRectangle();
		drawing.drawRectangle(left, bottom - chartHeight + 4, left + span, bottom, ARGB_BLACK_TRANSLUCENT);
		for (int i = 0; i <= 4; i++) {
			final int x = left + i * (span - 1) / 4;
			drawing.drawRectangle(x, bottom - chartHeight + 4, x + 1, bottom, 0x40FFFFFF);
		}
		for (int line = 0; line < 2; line++) {
			int last = 0;
			for (int x = 0; x < span; x++) {
				final double v = maxSpeed * x / (span - 1) / 3600;
				final double rate = line == 0 ? preview.acceleration(v) : preview.deceleration(v);
				final int y = bottom - 2 - (int) Math.round(rate * 1E6 / peak * (chartHeight - 9));
				if (x == 0) last = y;
				drawing.drawRectangle(left + x, Math.min(last, y), left + x + 1, Math.max(last, y) + 2, line == 0 ? TRACTION : BRAKING);
				last = y;
			}
		}
		drawing.finishDrawingRectangle();
	}
}
