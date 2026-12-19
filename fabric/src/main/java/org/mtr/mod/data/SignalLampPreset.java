package org.mtr.mod.data;

import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;

import javax.annotation.Nullable;
import java.util.Arrays;

/** A snapshot of four rows of RGB/unlit values only. Never owns a signal profile. */
public final class SignalLampPreset {

	public static final int ROWS = 4;
	public final Layout layout;
	private final int[] colors;

	private SignalLampPreset(Layout layout, int[] colors) {
		this.layout = layout;
		this.colors = colors;
	}

	public static SignalLampPreset capture(SignalAppearance source) {
		final int count = source.layout.lampCount;
		final int[] colors = new int[ROWS * count];
		for (int row = 0; row < ROWS; row++) {
			for (int lamp = 0; lamp < count; lamp++) colors[row * count + lamp] = source.getColor(State.forDistance(row), lamp);
		}
		return new SignalLampPreset(source.layout, colors);
	}

	@Nullable
	public static SignalLampPreset decode(Layout layout, int[] colors) {
		if (colors.length != ROWS * layout.lampCount) return null;
		for (int color : colors) if (color < SignalAppearance.UNLIT || color > 0xFFFFFF) return null;
		return new SignalLampPreset(layout, colors.clone());
	}

	public int[] encode() {
		return colors.clone();
	}

	public boolean matches(SignalAppearance appearance) {
		return appearance.layout == layout && Arrays.equals(colors, capture(appearance).colors);
	}

	public SignalAppearance apply(SignalAppearance destination) {
		if (layout != destination.layout) throw new IllegalArgumentException("Incompatible signal layout");
		if (matches(destination)) return destination;
		final int[] merged = destination.toArray();
		for (int row = 0; row < ROWS; row++) {
			System.arraycopy(colors, row * layout.lampCount, merged, State.forDistance(row).ordinal() * layout.lampCount, layout.lampCount);
		}
		return destination.withColors(merged);
	}
}
