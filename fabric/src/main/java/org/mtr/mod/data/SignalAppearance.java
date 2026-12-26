package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;

import javax.annotation.Nullable;
import java.util.Arrays;

/** Lamp values are 24-bit RGB, with a separate sentinel for no draw call. */
public final class SignalAppearance {

	public static final int UNLIT = -1;
	public static final int RED = 0xFF0000;
	public static final int YELLOW = 0xFFAA00;
	public static final int GREEN = 0x00FF00;

	// Row order is part of the saved format. Preserve legacy cooldown rows when editing a palette.
	public enum State {
		STOP, NEXT_STOP, SECOND_STOP, COOLDOWN_1, COOLDOWN_2, COOLDOWN_3, PROCEED;

		public static State forDistance(int distanceToStop) {
			switch (distanceToStop) {
				case 0: return STOP;
				case 1: return NEXT_STOP;
				case 2: return SECOND_STOP;
				default: return PROCEED;
			}
		}
	}

	public enum Layout {
		// Each row lists the lamps from top to bottom.
		TWO(2, "mtr_two_aspect_lamps",
				RED, RED,
				RED, YELLOW,
				YELLOW, GREEN,
				RED, RED,
				YELLOW, RED,
				GREEN, RED,
				GREEN, RED),
		THREE(3, "mtr_three_aspect_lamps",
				UNLIT, UNLIT, RED,
				UNLIT, YELLOW, UNLIT,
				GREEN, UNLIT, UNLIT,
				UNLIT, YELLOW, UNLIT,
				GREEN, UNLIT, UNLIT,
				GREEN, UNLIT, UNLIT,
				GREEN, UNLIT, UNLIT),
		FOUR(4, "mtr_four_aspect_lamps",
				UNLIT, UNLIT, UNLIT, RED,
				UNLIT, UNLIT, YELLOW, UNLIT,
				YELLOW, UNLIT, YELLOW, UNLIT,
				UNLIT, UNLIT, YELLOW, UNLIT,
				YELLOW, UNLIT, YELLOW, UNLIT,
				UNLIT, GREEN, UNLIT, UNLIT,
				UNLIT, GREEN, UNLIT, UNLIT),
		VR_CAUTION(THREE, withUnlitCautionLamp(TWO.defaults)),
		VR_INDICATOR(2, "mtr_vr_indicator_lamps", TWO.defaults.toArray()),
		VR_SMALL_LOWER(TWO,
				RED, RED,
				YELLOW, RED,
				GREEN, RED,
				RED, RED,
				YELLOW, RED,
				GREEN, RED,
				GREEN, RED);

		public final int lampCount;
		public final SignalAppearance defaults;
		final Layout brushLayout;
		private final String brushKey;

		Layout(int lampCount, String brushKey, int... defaultColors) {
			this(lampCount, brushKey, null, defaultColors);
		}

		Layout(Layout brushLayout, int... defaultColors) {
			this(brushLayout.lampCount, brushLayout.brushKey, brushLayout, defaultColors);
		}

		Layout(int lampCount, String brushKey, @Nullable Layout brushLayout, int... defaultColors) {
			this.lampCount = lampCount;
			this.brushKey = brushKey;
			this.brushLayout = brushLayout == null ? this : brushLayout;
			defaults = new SignalAppearance(this, defaultColors, new String[0]);
		}

		private static int[] withUnlitCautionLamp(SignalAppearance twoAspect) {
			final int[] colors = new int[State.values().length * 3];
			for (State state : State.values()) {
				final int row = state.ordinal() * 3;
				colors[row] = twoAspect.getColor(state, 0);
				colors[row + 1] = twoAspect.getColor(state, 1);
				colors[row + 2] = UNLIT;
			}
			return colors;
		}

		public int colorCount() {
			return defaults.colors.length;
		}

		public SignalAppearance fromArray(int[] colors) {
			return colors.length == colorCount() && validColors(colors) ? new SignalAppearance(this, colors.clone(), new String[0]) : defaults;
		}

		private boolean validColors(int[] data) {
			for (int i = 0; i < colorCount(); i++) {
				if (data[i] < UNLIT || data[i] > 0xFFFFFF) return false;
			}
			return true;
		}

		public SignalAppearance read(CompoundTag tag) {
			final SignalAppearance saved = decode(tag.getIntArray(KEY_LAMPS));
			return saved == null ? defaults : saved;
		}

		public int encodedSize() {
			return colorCount() + (this == VR_INDICATOR ? 2 * State.values().length : 0);
		}

		/** Empty is an explicit default preset. Reject malformed overrides rather than installing them. */
		@Nullable
		public SignalAppearance decode(int[] data) {
			if (data.length == 0) return defaults;
			if (data.length != encodedSize() || !validColors(data)) return null;
			final int start = colorCount();
			final String[] indicators = new String[data.length - start];
			for (int i = 0; i < indicators.length; i += 2) {
				final int glyph = data[start + i];
				final int number = data[start + i + 1];
				if (!validSymbol(glyph) || !validNumber(number)) return null;
				indicators[i] = glyph == 0 ? "" : Character.toString((char) glyph);
				indicators[i + 1] = number == 0 ? "" : Integer.toString(number).substring(1);
			}
			return new SignalAppearance(this, Arrays.copyOf(data, start), indicators);
		}

		@Nullable
		public SignalAppearance fromBrush(@Nullable CompoundTag tag) {
			if (tag == null || !tag.contains(brushKey, 11)) return null; // NBT int array
			final int[] colors = tag.getIntArray(brushKey);
			// Empty presets on existing brushes mean the original layout's colours.
			if (colors.length == 0 && this != brushLayout) return fromArray(brushLayout.defaults.colors);
			return decode(colors);
		}

		public int getBrushRoute(CompoundTag tag) {
			return tag.contains(brushKey + "_route") ? tag.getInt(brushKey + "_route") : SignalProfiles.DEFAULT_ROUTE;
		}
	}

	public final Layout layout;
	private final int[] colors;
	// Immutable pairs of display strings. An empty array switches off every box.
	private final String[] indicators;
	private static final String KEY_LAMPS = "aspect_lamps";

	private SignalAppearance(Layout layout, int[] colors, String[] indicators) {
		this.layout = layout;
		this.colors = colors;
		this.indicators = indicators;
	}

	private static boolean validSymbol(int value) {
		return value == 0 || value == '\u2190' || value == '\u2192' || value == '\u2191' ||
				value >= 'A' && value <= 'Z' || value >= 'a' && value <= 'z' || value >= '0' && value <= '9';
	}

	private static boolean validNumber(int value) {
		return value == 0 || value >= 10 && value <= 19 || value >= 100 && value <= 199 || value >= 1000 && value <= 1999;
	}

	public String getLeftDisplay(State state) {
		return indicators.length == 0 ? "" : indicators[state.ordinal() * 2];
	}

	public String getRightDisplay(State state) {
		return indicators.length == 0 ? "" : indicators[state.ordinal() * 2 + 1];
	}

	public SignalAppearance withDisplays(State state, String left, String right) {
		if (layout != Layout.VR_INDICATOR) throw new IllegalStateException("This signal has no indicator boxes");
		final int glyph = left.isEmpty() ? 0 : left.charAt(0);
		if (left.length() > 1 || !left.isEmpty() && glyph == 0 || !validSymbol(glyph) || !right.matches("[0-9]{0,3}")) throw new IllegalArgumentException("Invalid signal indicator");
		final String[] edited = Arrays.copyOf(indicators, State.values().length * 2);
		if (indicators.length == 0) Arrays.fill(edited, "");
		edited[state.ordinal() * 2] = left;
		edited[state.ordinal() * 2 + 1] = right;
		return new SignalAppearance(layout, colors, edited);
	}

	public SignalAppearance withColors(int[] colors) {
		final SignalAppearance edited = layout.fromArray(colors);
		return new SignalAppearance(layout, edited.colors, indicators);
	}

	public int getColor(State state, int lamp) {
		return colors[state.ordinal() * layout.lampCount + lamp];
	}

	public boolean hasLitLamp(State state) {
		for (int lamp = 0; lamp < layout.lampCount; lamp++) {
			if (getColor(state, lamp) != UNLIT) return true;
		}
		return false;
	}

	public int[] toArray() {
		return colors.clone();
	}

	public void copyToBrush(CompoundTag tag) {
		copyToBrush(tag, SignalProfiles.DEFAULT_ROUTE);
	}

	public void copyToBrush(CompoundTag tag, int routeColor) {
		// Shared slots need explicit colours when the VR defaults differ from the original layout.
		tag.putIntArray(layout.brushKey, layout == layout.brushLayout ? encode() : toArray());
		if (routeColor == SignalProfiles.DEFAULT_ROUTE) tag.remove(layout.brushKey + "_route");
		else tag.putInt(layout.brushKey + "_route", routeColor);
	}

	public int[] encode() {
		if (this == layout.defaults) return new int[0];
		final int[] data = Arrays.copyOf(colors, layout.encodedSize());
		for (int i = 0; i < indicators.length; i += 2) {
			data[colors.length + i] = indicators[i].isEmpty() ? 0 : indicators[i].charAt(0);
			// A decimal prefix preserves leading zeroes. Zero itself encodes an unlit box.
			data[colors.length + i + 1] = indicators[i + 1].isEmpty() ? 0 : Integer.parseInt("1" + indicators[i + 1]);
		}
		return data;
	}

	public void write(CompoundTag tag) {
		if (this == layout.defaults) {
			tag.remove(KEY_LAMPS);
		} else {
			tag.putIntArray(KEY_LAMPS, encode());
		}
	}
}
