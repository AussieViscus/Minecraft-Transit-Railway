package org.mtr.mod.data;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable view of one face's possible routes, safe to pass from the simulator to the editor. */
public final class SignalPaths {

	public static final SignalPaths MISSING = new SignalPaths(Collections.emptyMap(), Collections.emptyMap(), 0, 0, true);
	public static final int ALL = (1 << SignalProfiles.DYE_COLORS.length) - 1;

	/** Physical connector masks, including a zero for each unpainted exit. */
	public final Map<Position, Integer> colors;
	/** Profile dye for each exit, or DEFAULT_ROUTE if the exit alone does not identify a dye. */
	public final Map<Position, Integer> routes;
	public final int shared;
	public final int available;
	public final boolean missing;
	public final boolean localUnavailable;

	public SignalPaths(Map<Position, Integer> colors, Map<Position, Integer> routes, int shared, int available, boolean missing) {
		this(colors, routes, shared, available, missing, false);
	}

	public SignalPaths(Map<Position, Integer> colors, Map<Position, Integer> routes, int shared, int available, boolean missing, boolean localUnavailable) {
		this.colors = Collections.unmodifiableMap(new HashMap<>(colors));
		this.routes = Collections.unmodifiableMap(new HashMap<>(routes));
		this.shared = shared;
		this.available = available;
		this.missing = missing;
		this.localUnavailable = localUnavailable;
	}

	/** Keep one profile per dye, even when several live rails feed it. Local throats can branch farther on. */
	public List<Position> group(int color, boolean local) {
		final List<Position> group = new ArrayList<>();
		if (color == SignalProfiles.DEFAULT_ROUTE || (available & bit(color)) == 0) return group;
		colors.forEach((end, mask) -> {
			final int route = routes.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE);
			if (route == color || local && route == SignalProfiles.DEFAULT_ROUTE && (mask & bit(color)) != 0) group.add(end);
		});
		Collections.sort(group);
		return group;
	}

	public static int bit(int color) {
		if (color == SignalProfiles.DEFAULT_ROUTE) return 0;
		for (int i = 0; i < SignalProfiles.DYE_COLORS.length; i++) {
			if (SignalProfiles.DYE_COLORS[i] == color) return 1 << i;
		}
		return 0;
	}

	public static int mask(IntAVLTreeSet colors) {
		int mask = 0;
		for (int color : colors) mask |= bit(color);
		return mask;
	}

	public static int candidates(int colors, int allowed, int shared, int choice) {
		final int eligible = colors & allowed;
		final int selected = eligible & SignalPaths.bit(choice);
		if (selected != 0) return selected;
		final int distinct = eligible & ~shared;
		// Identical multi-colour entries can still separate farther down a shared throat.
		return distinct == 0 && Integer.bitCount(eligible) > 1 ? eligible : distinct;
	}

	public static int singleColor(int mask) {
		return Integer.bitCount(mask) == 1 ? SignalProfiles.DYE_COLORS[Integer.numberOfTrailingZeros(mask)] : SignalProfiles.DEFAULT_ROUTE;
	}

	/** A single dye on every painted exit describes one group. Unpainted exits always use Default. */
	public static int shared(Map<Position, Integer> colors, int allowed) {
		if (colors.size() < 2) return 0;
		int common = ALL;
		int union = 0;
		int painted = 0;
		for (int mask : colors.values()) {
			if (mask == 0) continue;
			painted++;
			common &= mask;
			union |= mask;
		}
		return painted < 2 || Integer.bitCount(union & allowed) == 1 ? 0 : common;
	}
}
