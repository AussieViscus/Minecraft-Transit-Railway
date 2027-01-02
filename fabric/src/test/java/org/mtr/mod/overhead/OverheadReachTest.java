package org.mtr.mod.overhead;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.overhead.OverheadLayout.Plan;
import org.mtr.mod.overhead.OverheadSupport.Kind;
import org.mtr.mod.overhead.OverheadSupport.Mode;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.overhead.OverheadSupport.*;

class OverheadReachTest {
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();

	private static Position p(int x, int z) {
		return new Position(x, 40, z);
	}

	private void link(Position a, Position b, Angle heading, boolean oneWay) {
		final Rail rail = Rail.newRail(a, heading, b, heading.getOpposite(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
				oneWay ? 0 : 110, 110, false, false, true, false, true, TransportMode.TRAIN);
		assertTrue(rail.isValid());
		graph.computeIfAbsent(a, key -> new HashMap<>()).put(b, rail);
		graph.computeIfAbsent(b, key -> new HashMap<>()).put(a, rail);
	}

	private void pair(int length) {
		graph.clear();
		for (int z : new int[]{0, 6}) {
			link(p(0, z), p(-325, z), Angle.W, false);
			link(p(length, z), p(0, z), Angle.W, false);
			link(p(length + 325, z == 0 ? -4 : 10), p(length, z), Angle.W, false);
		}
	}

	private static Set<Position> feet(Plan plan) {
		assertNull(plan.failure);
		final Set<Position> result = new HashSet<>();
		for (List<OverheadSupport> row : plan.runs) {
			for (OverheadSupport s : row) {
				assertTrue(plan.clear(s));
				assertTrue(s.kind.tracks <= 2 && s.kind.isWired());
				assertTrue(result.add(s.block));
			}
		}
		return result;
	}

	@Test
	void longOneWayCrossoverReusesAllThirtySixExistingFeet() {
		pair(325);
		final Plan before = OverheadLayout.select(graph, p(325, 6), p(0, 6), Mode.OUTSIDE, false, 89.68F);
		final Set<Position> existing = feet(before);
		assertEquals(36, existing.size());
		for (int z : new int[]{-3, 9}) {
			for (int x = 0; x < 325; x += 20) assertTrue(existing.contains(p(x, z)));
			assertTrue(existing.contains(p(325, z)));
		}
		link(p(0, 6), p(325, 0), Angle.E, true);
		for (boolean right : new boolean[]{false, true}) {
			final int z = right ? 0 : 6;
			final Plan plan = OverheadLayout.select(graph, p(325, z), p(0, z), Mode.OUTSIDE, right, 89.68F);
			assertEquals(existing, feet(plan));
			assertEquals(51, plan.spans.size());
			assertEquals(17, plan.spans.stream().filter(span -> span.wire.branch).count());
		}
		for (Mode mode : new Mode[]{Mode.SINGLE, Mode.OUTSIDE}) {
			final Plan diagonal = OverheadLayout.select(graph, p(325, 0), p(0, 6), mode, true, 90);
			assertTrue(existing.containsAll(feet(diagonal)));
			assertEquals(17, diagonal.spans.size());
			assertTrue(diagonal.spans.stream().allMatch(span -> span.wire.branch));
			for (int i = 1; i < diagonal.spans.size(); i++) {
				assertSame(diagonal.spans.get(i - 1).toArm, diagonal.spans.get(i).fromArm);
			}
		}
	}

	@Test
	void fullLengthSurveyAllowsLateralTravelAndRejectsOverlengthMainLine() {
		for (int d : new int[]{144, 145, 1024, 2048}) {
			pair(d);
			link(p(0, 6), p(d, 0), Angle.E, true);
			final Plan main = OverheadLayout.select(graph, p(d, 0), p(0, 0), Mode.GANTRY, true, 90);
			final Plan direct = OverheadLayout.select(graph, p(0, 6), p(d, 0), Mode.GANTRY, true, -90);
			assertEquals(feet(main), feet(direct));
			assertEquals((d + 19) / 20, direct.spans.size());
			assertEquals(direct.spans.size(), main.spans.stream().filter(span -> span.wire.branch).count());
			assertEquals(3 * direct.spans.size(), main.spans.size());
		}
		pair(2049);
		assertEquals(OverheadLayout.Failure.TOO_LONG, OverheadLayout.select(graph, p(2049, 6), p(0, 6), Mode.OUTSIDE, false, 90).failure);
	}

	@Test
	void longCrossoverWalkCanTraverseMoreThanThirtyTwoRailEdges() {
		pair(420);
		link(p(0, 6), p(20, 3), Angle.E, true);
		for (int i = 20; i < 400; i += 10) link(p(i, 3), p(i + 10, 3), Angle.E, true);
		link(p(400, 3), p(420, 0), Angle.E, true);
		final Plan plan = OverheadLayout.select(graph, p(420, 6), p(0, 6), Mode.OUTSIDE, false, 90);
		assertNull(plan.failure);
		assertEquals(21, plan.spans.stream().filter(span -> span.wire.branch).count());
		final Plan diagonal = OverheadLayout.select(graph, p(0, 6), p(420, 0), Mode.GANTRY, true, -90);
		assertNull(diagonal.failure);
		assertEquals(21, diagonal.spans.size());
		assertTrue(diagonal.spans.stream().allMatch(span -> span.wire.branch));
	}

	@Test
	void aLongShallowDiagonalCanStartBesideVeryShortThroughEdges() {
		// The two branches can be indistinguishable over the first few
		// metres. Compare their full paths before treating a rail as single.
		for (int z : new int[]{0, 6}) {
			for (int x = 0; x < 325; x += 10) link(p(x, z), p(Math.min(325, x + 10), z), Angle.E, false);
		}
		link(p(0, 6), p(325, 0), Angle.E, true);
		final Plan paired = OverheadLayout.select(graph, p(0, 0), p(325, 0), Mode.OUTSIDE, false, -90);
		final Plan diagonal = OverheadLayout.select(graph, p(325, 0), p(0, 6), Mode.SINGLE, true, 90);
		assertEquals(17, paired.spans.stream().filter(span -> span.wire.branch).count());
		assertNull(diagonal.failure);
		assertTrue(feet(paired).containsAll(feet(diagonal)));
		assertEquals(17, diagonal.spans.stream().filter(span -> span.wire.branch).count());
	}

	@Test
	void pairedButtonMeansTheRailUnderTheFirstClickAtEveryCardinalHeading() {
		for (Angle facing : new Angle[]{Angle.N, Angle.E, Angle.S, Angle.W}) {
			graph.clear();
			final float yaw = (float) Math.toDegrees(Math.atan2(-facing.cos, facing.sin));
			final int x = (int) Math.round(facing.cos), z = (int) Math.round(facing.sin);
			final Position a = p(0, 0), b = p(63 * x, 63 * z), c = p(-6 * z, 6 * x), d = b.offset(-6 * z, 0, 6 * x);
			link(a, b, facing, false);
			link(d, c, facing.getOpposite(), false);
			for (Mode mode : new Mode[]{Mode.OUTSIDE, Mode.CENTRE, Mode.GANTRY}) {
				final Set<Position> expected = feet(OverheadLayout.select(graph, a, b, mode, false, yaw));
				assertEquals(expected, feet(OverheadLayout.select(graph, c, d, mode, true, yaw)));
				assertEquals(expected, feet(OverheadLayout.select(graph, b, a, mode, false, yaw)));
				assertEquals(expected, feet(OverheadLayout.select(graph, b, a, mode, true, yaw + 180)));
				assertEquals(OverheadLayout.Failure.NO_PARALLEL, OverheadLayout.select(graph, a, b, mode, true, yaw).failure);
			}
			assertTrue(feet(OverheadLayout.select(graph, a, b, Mode.SINGLE, false, yaw)).contains(p(3 * z, -3 * x)));
			assertTrue(feet(OverheadLayout.select(graph, a, b, Mode.SINGLE, true, yaw)).contains(p(-3 * z, 3 * x)));
		}
	}

	@Test
	void widePortalsMatchReversedAndNarrowerNeighbours() {
		final OverheadSupport four = manual(Kind.GANTRY_4, p(0, 0), 180);
		for (Kind kind : new Kind[]{Kind.GANTRY_4, Kind.GANTRY_3, Kind.GANTRY, Kind.LEFT}) {
			for (int offset = 0; offset <= 4 - kind.lanes; offset++) {
				for (boolean reverse : new boolean[]{false, true}) {
					final int x = 6 * (offset + (reverse ? kind.lanes : 0));
					final OverheadSupport other = manual(kind, p(x, 20), reverse ? 0 : 180);
					assertEquals(kind.lanes, Long.bitCount(four.connections(other)));
					assertEquals(four.connections(other), reverseLanes(other.connections(four)));
					four.connections(other, (a, b) -> assertEquals(four.wire(a).x, other.wire(b).x, 1E-6));
				}
			}
		}
		for (Kind kind : new Kind[]{Kind.REGIONAL, Kind.REGIONAL_3, Kind.REGIONAL_4}) {
			final OverheadSupport steel = manual(kind, p(0, 20), 180);
			assertEquals(0, steel.connections(four));
			assertEquals(0, four.connections(steel));
		}
	}

	@Test
	void gantryFootStaysInRangeForSignalsAcrossTheWholeBeam() {
		for (Kind kind : Kind.values()) {
			assertEquals(256, kind.renderDistance(8 * 16));
			if (!kind.isGantry()) {
				assertEquals(256, kind.renderDistance(32 * 16));
				continue;
			}
			for (int n = 0; n < 16; n++) {
				final OverheadSupport support = manual(kind, p(-41, 37), 22.5F * n);
				checkSignalReach(support);
				if (kind == Kind.GANTRY_4) {
					final OverheadSupport widest = new OverheadSupport(kind, new Vector(-40.03, 40.8, 37.99),
							support.dx, support.dz, MAX_GAP, 0, 0, 0, LEGACY_BEAM, MAX_REACH);
					assertTrue(widest.valid());
					assertEquals(MAX_WIDTH, widest.width(), 1E-8);
					checkSignalReach(widest);
				}
			}
		}
	}

	private static void checkSignalReach(OverheadSupport support) {
		for (Position socket : support.beamCells()) {
			final double across = Math.hypot(socket.getX() - support.block.getX(), socket.getZ() - support.block.getZ());
			final double offset = Math.hypot(across + 1, support.beamHeight + LEGACY_BEAM);
			for (int chunks : new int[]{16, 24, 32}) {
				assertTrue(support.kind.renderDistance(chunks * 16) >= chunks * 16 + offset, support.kind.id);
			}
		}
	}

	@Test
	void everySocketAndFarFootOfAOneItemGantryCanFindItsOwner() {
		for (Kind kind : Kind.values()) {
			if (!kind.isGantry()) continue;
			for (int n = 0; n < 16; n++) {
				final OverheadSupport s = manual(kind, p(-41, 37), 22.5F * n);
				assertEquals(6 * kind.tracks + (kind.wideCentre() ? 1 : 0), s.width(), 1E-8);
				assertTrue(s.beamCells().size() > 4 * kind.tracks);
				final Map<Position, Position> parent = new HashMap<>();
				for (Section section : s.sections()) assertNull(parent.put(section.position, Section.parent(section.position, section.part)));
				for (Position section : parent.keySet()) {
					int hops = 0;
					while (!section.equals(s.block)) {
						section = parent.get(section);
						assertNotNull(section);
						assertTrue(++hops < 72);
					}
				}
			}
		}
	}

	@Test
	void sixSocketsAtBothEndsHaveDistinctReciprocalBits() {
		long seen = 0;
		for (int a = 0; a < 6; a++) {
			for (int b = 0; b < 6; b++) {
				final long bit = lanePair(a, b);
				assertEquals(1, Long.bitCount(bit));
				assertEquals(0, seen & bit);
				seen |= bit;
				assertEquals(lanePair(b, a), reverseLanes(bit));
				assertEquals(seen, reverseLanes(reverseLanes(seen)));
			}
		}
		assertEquals((1L << 36) - 1, seen);
	}
}
