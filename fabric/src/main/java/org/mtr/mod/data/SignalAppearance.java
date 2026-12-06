package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;

import javax.annotation.Nullable;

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
		VR_CAUTION(3, THREE.brushKey, withUnlitCautionLamp(TWO.defaults));

		public final int lampCount;
		public final SignalAppearance defaults;
		private final String brushKey;

		Layout(int lampCount, String brushKey, int... defaultColors) {
			this.lampCount = lampCount;
			this.brushKey = brushKey;
			defaults = new SignalAppearance(this, defaultColors);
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
			if (colors.length != colorCount()) return defaults;
			for (int color : colors) {
				if (color < UNLIT || color > 0xFFFFFF) return defaults;
			}
			return new SignalAppearance(this, colors.clone());
		}

		public SignalAppearance read(CompoundTag tag) {
			return fromArray(tag.getIntArray(KEY_LAMPS));
		}

		@Nullable
		public SignalAppearance fromBrush(@Nullable CompoundTag tag) {
			if (tag == null || !tag.contains(brushKey, 11)) return null; // NBT int array
			final int[] colors = tag.getIntArray(brushKey);
			// An empty three-lamp preset on an existing brush means the original three-aspect colours.
			if (colors.length == 0) return this == VR_CAUTION ? fromArray(THREE.defaults.colors) : defaults;
			final SignalAppearance preset = fromArray(colors);
			return preset == defaults ? null : preset;
		}
	}

	public final Layout layout;
	private final int[] colors;
	private static final String KEY_LAMPS = "aspect_lamps";

	private SignalAppearance(Layout layout, int[] colors) {
		this.layout = layout;
		this.colors = colors;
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
		// Both three-lamp layouts share a brush slot, so store the VR colours explicitly.
		tag.putIntArray(layout.brushKey, this == layout.defaults && layout != Layout.VR_CAUTION ? new int[0] : toArray());
	}

	public void write(CompoundTag tag) {
		if (this == layout.defaults) {
			tag.remove(KEY_LAMPS);
		} else {
			tag.putIntArray(KEY_LAMPS, toArray());
		}
	}
}
