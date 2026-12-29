package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureFootprint.Column;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class BridgeStartTest {
	private static List<StructureSpan> line(StructureSettings value, double... levels) {
		final List<StructureSpan> spans = new ArrayList<>();
		for (int i = 1; i < levels.length; i++) {
			final List<Frame> frames = new ArrayList<>();
			for (int j = 0; j <= 8; j++) {
				final double d = 8*(i-1) + j;
				frames.add(new Frame(d, new Vector(0.5, levels[i-1]+(levels[i]-levels[i-1])*j/8, 0.5-d),
						1, 0, value.pair() ? 3 : 0, 0));
			}
			spans.add(new StructureSpan(value, frames, 8*(levels.length-1), 4));
		}
		return spans;
	}

	private static StructureSettings mode(Tracks tracks, BridgeStart start) {
		return new StructureSettings(Kind.CONCRETE, tracks, Bed.SLAB, Open.CLOSED, Pier.CONCRETE, 16,
				End.CONTINUE, End.CONTINUE, Clearance.BORE, start);
	}

	@Test
	void originalToolsStayElevatedAndOnlyBridgesAcceptTheNewMode() {
		for (Kind kind : Kind.values()) for (Tracks lanes : Tracks.values()) for (int interval = 8; interval <= 64; interval++) {
			final StructureSettings original = new StructureSettings(kind, lanes, Bed.BALLAST, Open.RIGHT, Pier.CONCRETE,
					interval, End.CONTINUE, End.CONTINUE, Clearance.BORE);
			final int code = kind.ordinal() | lanes.ordinal()<<2 | 2<<5 | interval<<15;
			assertEquals(code, original.encode());
			assertEquals(BridgeStart.ELEVATED, Objects.requireNonNull(StructureSettings.decode(code)).bridgeStart);
			final StructureSettings ground = StructureSettings.decode(code | StructureSettings.GROUND_FLAG);
			if (original.tunnel()) assertNull(ground);
			else {
				assertNotNull(ground);
				assertEquals(BridgeStart.GROUND, ground.bridgeStart);
				assertEquals(code | StructureSettings.GROUND_FLAG, ground.encode());
				assertEquals(interval, ground.interval);
			}
			assertNull(StructureSettings.decode(code | 1<<23));
		}
	}

	@Test
	void groundModeSurvivesRestartWithoutChangingTheLowerWordUsedByOldRemovalTools() {
		for (Tracks lanes : Tracks.values()) for (BridgeStart start : BridgeStart.values()) {
			final StructureSettings value = mode(lanes, start);
			final StructureSpan first = line(value, -60, -59).get(0);
			final int[] foundations = value.pair() ? new int[]{-63,-63} : new int[]{-63};
			final long[] data = first.encode();
			assertEquals(mode(lanes, BridgeStart.ELEVATED).encode(), (int)data[0]);
			final StructureSpan saved = Objects.requireNonNull(StructureSpan.decode(first.anchor, data, foundations));
			assertEquals(start, saved.settings.bridgeStart);
			assertArrayEquals(data, saved.encode());
			assertArrayEquals(foundations, saved.foundations);
			data[0] |= 1L << 32;
			assertNull(StructureSpan.decode(first.anchor, data, foundations));
			data[0] = value.encode() | 1L << 34;
			assertNull(StructureSpan.decode(first.anchor, data, foundations));
		}
	}

	@Test
	void concreteSeatCoversOnlyReplacedTerrainAndCullsInternalFaces() {
		final Set<Position> bank = new HashSet<>(Arrays.asList(new Position(0,-61,0), new Position(0,-62,0), new Position(1,-61,0)));
		final StructureMesh fill = new StructureMesh(new Vector(0, -60, 0));
		BridgeModel.bank(fill, bank);
		assertEquals(14, fill.size()); // 18 faces, two shared pairs omitted
		final int[] tops = new int[1];
		fill.finish().draw(false, (v, index, material, face, color) -> {
			if (face == 2) {
				assertEquals(StructureMesh.Material.CONCRETE.ordinal(), material);
				assertEquals(-0.064, v[index+1], 1E-6);
				tops[0]++;
			}
		});
		assertEquals(2, tops[0]);
		for (BridgeStart mode : BridgeStart.values()) {
			final StructureSpan span = line(mode(Tracks.SINGLE, mode), -60, -59).get(0);
			assertEquals(mode == BridgeStart.GROUND ? 14 : 0, StructureModel.build(span, 2, bank).size() - StructureModel.build(span, 2).size());
		}
	}

	@Test
	void seatTracksTheGradeUntilBothGirdersHaveClearedTheFirstBank() {
		for (BridgeStart start : BridgeStart.values()) for (Tracks lanes : Tracks.values()) {
			final StructureSettings value = mode(lanes, start);
			final List<StructureSpan> approach = line(value, -60, -60, -60, -60, -59.5, -59, -58.25, -58, -57, -60, -60);
			int rows = 0;
			for (Column c : StructureFootprint.survey(approach)) {
				assertFalse(c.seatsInBank(-60));
				assertEquals(start == BridgeStart.GROUND && c.distance < 56, c.seatsInBank(-61));
				assertEquals(start == BridgeStart.GROUND && c.distance < 56, c.seatsInBank(-62));
				if (c.x == 0) rows++;
			}
			assertEquals(81, rows);
			for (Column c : StructureFootprint.survey(line(value, 41, 40, 41, 41))) {
				if (c.distance > 0) assertFalse(c.seatsInBank(39));
			}
		}
	}
}
