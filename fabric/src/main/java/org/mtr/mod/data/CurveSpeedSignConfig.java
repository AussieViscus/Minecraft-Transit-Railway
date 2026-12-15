package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;

import javax.annotation.Nullable;

public final class CurveSpeedSignConfig {

	public enum Arrow { NONE, LEFT, RIGHT }
	public enum Color { BLACK, WHITE, RED }
	public enum Letter { NONE, W, C, R }
	public enum Style { INDENTED, CIRCLE }

	public static final CurveSpeedSignConfig DEFAULT = new CurveSpeedSignConfig("40", Arrow.RIGHT, Color.BLACK, Letter.NONE, Style.INDENTED);

	public final String speed;
	public final Arrow arrow;
	public final Color color;
	public final Letter letter;
	public final Style style;

	public CurveSpeedSignConfig(String speed, Arrow arrow, Color color, Letter letter, Style style) {
		if (!isValidSpeed(speed)) throw new IllegalArgumentException("Expected one to three digits");
		this.speed = speed;
		this.arrow = arrow;
		this.color = color;
		this.letter = letter;
		this.style = style;
	}

	public static boolean isValidSpeed(String speed) {
		if (speed.isEmpty() || speed.length() > 3) return false;
		for (int i = 0; i < speed.length(); i++) {
			if (speed.charAt(i) < '0' || speed.charAt(i) > '9') return false;
		}
		return true;
	}

	// Use stable names for both saved data and brush edits, independent of the menu order.
	@Nullable
	public static CurveSpeedSignConfig decode(String speed, String arrow, String color, String letter, String style) {
		try {
			return new CurveSpeedSignConfig(speed, Arrow.valueOf(arrow), Color.valueOf(color), Letter.valueOf(letter), Style.valueOf(style));
		} catch (IllegalArgumentException ignored) {
			return null;
		}
	}

	public static CurveSpeedSignConfig read(CompoundTag tag) {
		final CurveSpeedSignConfig config = decode(tag.getString("speed"), tag.getString("arrow"), tag.getString("color"), tag.getString("letter"), tag.getString("style"));
		return config == null ? DEFAULT : config;
	}

	public void write(CompoundTag tag) {
		tag.putString("speed", speed);
		tag.putString("arrow", arrow.name());
		tag.putString("color", color.name());
		tag.putString("letter", letter.name());
		tag.putString("style", style.name());
	}
}
