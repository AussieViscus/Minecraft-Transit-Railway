package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SignalPathsTest {

	@Test
	void connectorBitsRoundTripInItemOrderWithoutTreatingDefaultAsADye() {
		int mask = 0;
		for (int i = 0; i < SignalProfiles.DYE_COLORS.length; i++) {
			final int color = SignalProfiles.DYE_COLORS[i];
			assertEquals(1 << i, SignalPaths.bit(color));
			assertEquals(color, SignalPaths.singleColor(SignalPaths.bit(color)));
			mask |= SignalPaths.bit(color);
		}
		assertEquals(0xFFFF, mask);
		assertEquals(0, SignalPaths.bit(SignalProfiles.DEFAULT_ROUTE));
		assertEquals(0, SignalPaths.bit(123));
		assertEquals(SignalProfiles.DEFAULT_ROUTE, SignalPaths.singleColor(0));
		assertEquals(SignalProfiles.DEFAULT_ROUTE, SignalPaths.singleColor(mask));
	}

	@Test
	void editorReceivesAnImmutableSnapshotIndependentOfItsSourceMaps() {
		final Position end = new Position(16, 0, 0);
		final Map<Position, Integer> colors = new HashMap<>();
		final Map<Position, Integer> routes = new HashMap<>();
		colors.put(end, 1);
		routes.put(end, SignalProfiles.DYE_COLORS[0]);
		final SignalPaths paths = new SignalPaths(colors, routes, 0, 1, false);
		colors.clear();
		routes.clear();
		assertEquals(1, paths.colors.get(end).intValue());
		assertEquals(SignalProfiles.DYE_COLORS[0], paths.routes.get(end).intValue());
		assertThrows(UnsupportedOperationException.class, () -> paths.colors.clear());
		assertThrows(UnsupportedOperationException.class, () -> paths.routes.clear());
	}
}
