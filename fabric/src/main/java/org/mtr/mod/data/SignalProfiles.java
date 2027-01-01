package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.holder.MapColor;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** A single signal face's default appearance and its explicit dye overrides. */
public final class SignalProfiles {

	public static final int DEFAULT_ROUTE = -1;
	public static final int[] DYE_COLORS = {
			MapColor.getWhiteMapped().getColorMapped(),
			MapColor.getOrangeMapped().getColorMapped(),
			MapColor.getMagentaMapped().getColorMapped(),
			MapColor.getLightBlueMapped().getColorMapped(),
			MapColor.getYellowMapped().getColorMapped(),
			MapColor.getLimeMapped().getColorMapped(),
			MapColor.getPinkMapped().getColorMapped(),
			MapColor.getGrayMapped().getColorMapped(),
			MapColor.getLightGrayMapped().getColorMapped(),
			MapColor.getCyanMapped().getColorMapped(),
			MapColor.getPurpleMapped().getColorMapped(),
			MapColor.getBlueMapped().getColorMapped(),
			MapColor.getBrownMapped().getColorMapped(),
			MapColor.getGreenMapped().getColorMapped(),
			MapColor.getRedMapped().getColorMapped(),
			MapColor.getBlackMapped().getColorMapped(),
	};
	private static final String[][] ROUTE_KEYS = new String[2][DYE_COLORS.length];
	static {
		for (int i = 0; i < DYE_COLORS.length; i++) {
			final String dye = Integer.toHexString(DYE_COLORS[i]);
			ROUTE_KEYS[0][i] = "front_route_" + dye;
			ROUTE_KEYS[1][i] = "back_route_" + dye;
		}
	}

	private final Map<Integer, SignalAppearance> overrides = new HashMap<>();
	private SignalAppearance base;

	public SignalProfiles(SignalAppearance base) {
		this.base = base;
	}

	public SignalProfiles copy() {
		final SignalProfiles copy = new SignalProfiles(base);
		copy.overrides.putAll(overrides);
		return copy;
	}

	public SignalAppearance get(int routeColor) {
		return routeColor == DEFAULT_ROUTE ? base : overrides.getOrDefault(routeColor, base);
	}

	/** An idle face uses the layout's standard Stop lamps and blank indicators, even with a customised Stop row. */
	public SignalAppearance forDisplay(int routeColor, boolean waitingForPath) {
		return waitingForPath ? base.layout.defaults : get(routeColor);
	}

	public boolean hasOverride(int routeColor) {
		return overrides.containsKey(routeColor);
	}

	/** A whole face paste also replaces disconnected colours and removes absent overrides. */
	void replaceWith(SignalProfiles other) {
		if (other.base.layout != base.layout) throw new IllegalArgumentException("Incompatible signal layout");
		if (other == this) return;
		base = other.base;
		overrides.clear();
		overrides.putAll(other.overrides);
	}

	public static boolean isRouteColor(int value) {
		if (value == DEFAULT_ROUTE) return true;
		for (int dye : DYE_COLORS) {
			if (dye == value) return true;
		}
		return false;
	}

	public void set(int routeColor, @Nullable SignalAppearance appearance) {
		if (!isRouteColor(routeColor) || appearance != null && appearance.layout != base.layout) throw new IllegalArgumentException("Invalid signal profile");
		if (routeColor == DEFAULT_ROUTE) {
			if (appearance == null) throw new IllegalArgumentException("The default profile is required");
			base = appearance;
		} else if (appearance == null) {
			overrides.remove(routeColor);
		} else {
			overrides.put(routeColor, appearance);
		}
	}

	private static final String BACK_BASE = "aspect_lamps_back";

	public static SignalProfiles read(CompoundTag tag, SignalAppearance.Layout layout, boolean back) {
		// Existing saves contain one palette. Seed each side from it until the back has its own saved value.
		final SignalAppearance base = back && tag.contains(BACK_BASE) ? layout.decode(tag.getIntArray(BACK_BASE)) : layout.read(tag);
		final SignalProfiles profiles = new SignalProfiles(base == null ? layout.defaults : base);
		final String[] keys = ROUTE_KEYS[back ? 1 : 0];
		for (int i = 0; i < keys.length; i++) {
			final String key = keys[i];
			if (tag.contains(key, 11)) {
				final SignalAppearance override = layout.decode(tag.getIntArray(key));
				if (override != null) profiles.overrides.put(DYE_COLORS[i], override);
			}
		}
		return profiles;
	}

	public void write(CompoundTag tag, boolean back) {
		if (back) tag.putIntArray(BACK_BASE, base.encode());
		else base.write(tag);
		final String[] keys = ROUTE_KEYS[back ? 1 : 0];
		for (int i = 0; i < keys.length; i++) {
			final String key = keys[i];
			final SignalAppearance appearance = overrides.get(DYE_COLORS[i]);
			if (appearance == null) tag.remove(key);
			else tag.putIntArray(key, appearance.encode());
		}
	}

}
