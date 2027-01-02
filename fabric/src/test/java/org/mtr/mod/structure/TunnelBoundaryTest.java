package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TunnelBoundaryTest {

	private static StructureSpan span(Kind kind, int z, boolean paired) {
		final StructureSettings settings = new StructureSettings(kind, paired ? Tracks.SECOND_RIGHT : Tracks.SINGLE,
				Bed.SLAB, Open.CLOSED, Pier.NONE, 24, End.CONTINUE, End.ENTRANCE, Clearance.BORE);
		final double half = paired ? 3 : 0, rise = paired ? 1 : 0, stagger = paired ? 2 : 0;
		return new StructureSpan(settings, List.of(
				new Frame(0, new Vector(0.5, 13 + rise / 2, z + 0.5), 1, 0, half, rise, 4.5, stagger),
				new Frame(16, new Vector(0.5, 13 + rise / 2, z - 15.5), 1, 0, half, rise, 4.5, stagger)), 16, -1);
	}

	private static boolean portal(int x, int y, int z, Angle travel, StructureSpan... spans) {
		final TunnelBoundary boundary = new TunnelBoundary(new Position(x, y, z), travel);
		for (StructureSpan span : spans) boundary.include(span);
		return boundary.portal();
	}

	@Test
	void onlyTheEndsOfMetroAndCityLoopTunnelsOnThisTrackSoundInEitherDirection() {
		for (Kind kind : Kind.values()) {
			final StructureSpan span = span(kind, 0, false);
			for (Angle heading : List.of(Angle.N, Angle.S)) {
				assertEquals(kind == Kind.METRO || kind == Kind.CITY_LOOP, portal(0, 13, 0, heading, span));
				assertEquals(kind == Kind.METRO || kind == Kind.CITY_LOOP, portal(0, 13, -16, heading, span));
				assertFalse(portal(0, 13, -8, heading, span));
				assertFalse(portal(0, 12, 0, heading, span));
				assertFalse(portal(-1, 13, 0, heading, span));
			}
			assertFalse(portal(0, 13, 0, Angle.E, span));
		}
	}

	@Test
	void aContinuousTunnelHasNoInternalPortalsEvenWhenLiningChanges() {
		final StructureSpan first = span(Kind.CITY_LOOP, 16, false);
		for (Angle heading : List.of(Angle.N, Angle.S)) {
			assertFalse(portal(0, 13, 0, heading, first, span(Kind.METRO, 0, false)));
			assertFalse(portal(0, 13, 0, heading, span(Kind.CITY_LOOP, 0, false), first));
			assertTrue(portal(0, 13, 0, heading, first, span(Kind.CONCRETE, 0, false)));
		}
	}

	@Test
	void bothTracksOfAStaggeredPairedTunnelMatchTheirOwnNodes() {
		final StructureSpan span = span(Kind.METRO, 0, true);
		assertTrue(portal(-3, 13, 1, Angle.N, span));
		assertTrue(portal(3, 14, -1, Angle.S, span));
		assertFalse(portal(0, 13, 0, Angle.N, span));
		assertFalse(portal(-3, 13, 0, Angle.N, span));
	}
}
