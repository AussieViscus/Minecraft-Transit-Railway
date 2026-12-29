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

class OverheadLayoutTest {
	private static final Position A = new Position(0, -60, 0);
	private static final Position B = new Position(0, -60, -100);
	// Half bogie spacing, minimum and maximum longitudinal contact
	// coordinates and usable carbon half-width from the four OBJ families.
	private static final double[][] COLLECTORS = {
			{7.55, 6.566, 6.914, 0.700}, // HCMT
			{8.16, 8.0745, 8.5575, 0.473}, // Comeng
			{8.16, 7.8895, 8.3725, 0.473}, // Siemens
			{7.82, 7.9585, 8.4415, 0.473} // X'Trapolis 100
	};
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();

	private void rail(Position a, Angle from, Position b, Angle to) {
		final Rail rail = Rail.newRail(a, from, b, to, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
		assertTrue(rail.isValid());
		graph.computeIfAbsent(a, key -> new HashMap<>()).put(b, rail);
		graph.computeIfAbsent(b, key -> new HashMap<>()).put(a, rail);
	}

	private Plan plan(Position a, Position b, Mode mode, boolean right, float yaw) {
		final Plan plan = OverheadLayout.plan(graph, a, b, mode, right, yaw);
		assertNull(plan.failure);
		return plan;
	}

	@Test
	void regionalGantryHasItsOwnBlockIdAndIsNeverSurveyed() {
		assertEquals("vr_overhead_left", Kind.LEFT.id);
		assertEquals("vr_overhead_right", Kind.RIGHT.id);
		assertEquals("vr_overhead_centre", Kind.CENTRE.id);
		assertEquals("vr_overhead_gantry", Kind.GANTRY.id);
		assertEquals("vr_overhead_regional", Kind.REGIONAL.id);
		// The tool persists the selected mode by ordinal.
		assertArrayEquals(new Mode[]{Mode.SINGLE, Mode.OUTSIDE, Mode.CENTRE, Mode.GANTRY}, Mode.values());
		rail(A, Angle.N, B, Angle.S);
		for (int x : new int[]{-6, 6}) rail(A.offset(x, 0, 0), Angle.N, B.offset(x, 0, 0), Angle.S);
		for (Mode mode : Mode.values()) {
			for (boolean right : new boolean[]{false, true}) {
				for (List<OverheadSupport> run : plan(A, B, mode, right, 180).runs) {
					for (OverheadSupport support : run) {
						assertTrue(support.kind.isWired());
						assertEquals(mode == Mode.GANTRY, support.kind == Kind.GANTRY);
					}
				}
			}
		}
	}

	@Test
	void regionalGantryKeepsBothFeetBeamAndSignalSocketsAtEveryManualHeading() {
		assertTrue(Kind.REGIONAL.isGantry());
		assertFalse(Kind.REGIONAL.isWired());
		assertFalse(Kind.REGIONAL.paired());
		for (int i = 0; i < 16; i++) {
			final OverheadSupport wired = OverheadSupport.manual(Kind.GANTRY, A, i * 22.5F);
			final OverheadSupport regional = OverheadSupport.manual(Kind.REGIONAL, A, i * 22.5F);
			assertTrue(regional.valid());
			assertFalse(regional.matches(wired));
			assertFalse(wired.matches(regional));
			assertEquals(wired.beamCells(), regional.beamCells());
			final List<OverheadSupport.Section> expected = wired.sections();
			final List<OverheadSupport.Section> actual = regional.sections();
			assertEquals(expected.size(), actual.size());
			for (int j = 0; j < expected.size(); j++) {
				assertEquals(expected.get(j).position, actual.get(j).position);
				assertEquals(expected.get(j).part, actual.get(j).part);
			}
		}
	}

	@Test
	void firstClickFacingSelectsSideRegardlessOfRailOrSelectionDirection() {
		rail(B, Angle.S, A, Angle.N);
		for (boolean reverse : new boolean[]{false, true}) {
			for (int yaw : new int[]{0, 180}) {
				for (boolean right : new boolean[]{false, true}) {
					final List<OverheadSupport> row = plan(reverse ? B : A, reverse ? A : B, Mode.SINGLE, right, yaw).runs.get(0);
					assertEquals(6, row.size());
					for (int i = 0; i <= 5; i++) {
						final OverheadSupport p = row.get(i);
						final int x = (right ? 3 : -3) * (yaw == 0 ? -1 : 1);
						assertEquals(A.offset(x, 0, -20 * (reverse ? 5 - i : i)), p.block);
						assertEquals(0.5, p.wire(0).x, 1E-8);
						assertEquals(-60 + 5.268263, p.wire(0).y, 1E-8);
						assertTrue(p.valid());
					}
				}
			}
		}
	}

	@Test
	void twoRailsFiveEmptyBlocksAndAChangeOfMode() {
		rail(A, Angle.N, B, Angle.S);
		rail(A.offset(6, 0, 0), Angle.N, B.offset(6, 0, 0), Angle.S);
		final Plan outside = plan(A, B, Mode.OUTSIDE, true, 180);
		assertEquals(2, outside.runs.size());
		final Plan centre = plan(A, B, Mode.CENTRE, true, 180);
		final Plan portal = plan(A, B, Mode.GANTRY, true, 180);
		final Plan mirrored = plan(A.offset(6, 0, 0), B.offset(6, 0, 0), Mode.GANTRY, false, 180);
		for (int i = 0; i < 6; i++) {
			final OverheadSupport a = outside.runs.get(0).get(i);
			final OverheadSupport b = outside.runs.get(1).get(i);
			final OverheadSupport c = centre.runs.get(0).get(i);
			final OverheadSupport g = portal.runs.get(0).get(i);
			assertEquals(-3, a.block.getX());
			assertEquals(9, b.block.getX());
			assertEquals(3, c.block.getX());
			assertEquals(12, g.width(), 1E-6);
			assertEquals(0, c.wire(0).distanceTo(a.wire(0)), 1E-6);
			assertEquals(0, c.wire(1).distanceTo(b.wire(0)), 1E-6);
			assertTrue(g.matches(mirrored.runs.get(0).get(i)));
			final int[] wires = {0};
			c.connections(g, (left, right) -> {
				assertEquals(c.wire(left).x, g.wire(right).x, 1E-6);
				wires[0]++;
			});
			assertEquals(2, wires[0]);
		}
		assertEquals(OverheadLayout.Failure.NO_PARALLEL, OverheadLayout.plan(graph, A, B, Mode.GANTRY, false, 180).failure);
	}

	@Test
	void supportsFollowRealConcentricCurvesAndStayOnBothCarbonStrips() {
		final Position end = A.offset(60, 0, -60);
		rail(A, Angle.N, end, Angle.W);
		rail(A.offset(6, 0, 0), Angle.N, end.offset(0, 0, 6), Angle.W);
		final List<OverheadSupport> row = plan(A, end, Mode.CENTRE, true, 180).runs.get(0);
		assertTrue(row.size() > 10);
		for (int i = 1; i < row.size(); i++) {
			for (int lane = 0; lane < 2; lane++) {
				final Vector a = row.get(i - 1).wire(lane);
				final Vector b = row.get(i).wire(lane);
				for (int j = 0; j <= 100; j++) {
					final double t = j / 100D;
					final double x = a.x + (b.x - a.x) * t;
					final double z = a.z + (b.z - a.z) * t;
					assertEquals(60 - 6 * lane, Math.hypot(x - 60.5, z - 0.5), 0.121);
				}
			}
		}
	}

	@Test
	void rigidBodiesKeepBothCarbonStripsUnderTheWiresOnInsideAndOutsideCurves() {
		for (int radius : new int[]{30, 60, 180, 420}) {
			graph.clear();
			final Position end = A.offset(radius, 0, -radius);
			rail(A, Angle.N, end, Angle.W);
			rail(A.offset(6, 0, 0), Angle.N, end.offset(0, 0, 6), Angle.W);
			final List<OverheadSupport> row = plan(A, end, Mode.CENTRE, true, 180).runs.get(0);
			for (int lane = 0; lane <= 1; lane++) {
				final double r = radius - 6 * lane;
				for (int i = 1; i < row.size(); i++) {
					final Vector a = row.get(i - 1).wire(lane);
					final Vector b = row.get(i).wire(lane);
					for (int j = 0; j <= 50; j++) {
						final double t = j / 50D;
						final double x = a.x + (b.x - a.x) * t - radius - 0.5;
						final double z = a.z + (b.z - a.z) * t - 0.5;
						for (double[] stock : COLLECTORS) {
							// MTR averages two samples one metre each side of each
							// bogie, then takes the midpoint of the resulting chord.
							final double midpoint = r * Math.cos(stock[0] / r) * Math.cos(1 / r);
							for (int endIndex = 1; endIndex <= 2; endIndex++) {
								final double at = Math.sqrt(x * x + z * z - stock[endIndex] * stock[endIndex]);
								assertTrue(Math.abs(at - midpoint) + 0.017 < stock[3]);
							}
						}
					}
				}
			}
		}
	}

	@Test
	void followsVerticalTransitionAndPassesThroughConnectedNodes() {
		final Position mid = A.offset(0, 5, -50);
		rail(A, Angle.N, mid, Angle.S);
		rail(mid, Angle.N, B, Angle.S);
		final List<OverheadSupport> row = plan(A, B, Mode.SINGLE, true, 180).runs.get(0);
		final OverheadPath path = OverheadPath.find(graph, A, B);
		assertNotNull(path);
		assertTrue(row.size() > 6);
		for (int i = 1; i < row.size(); i++) {
			final Vector a = row.get(i - 1).wire(0);
			final Vector b = row.get(i).wire(0);
			for (int j = 0; j <= 30; j++) {
				final double t = j / 30D;
				assertEquals(path.at(0.5 - a.z - (b.z - a.z) * t).y + OverheadSupport.CONTACT, a.y + (b.y - a.y) * t, 0.019);
			}
		}
	}

	@Test
	void everyHitTargetResolvesToOneRootAtEveryAngle() {
		for (Kind kind : Kind.values()) {
			for (int i = 0; i < 360; i++) {
				final double angle = Math.toRadians(i);
				final OverheadSupport p = new OverheadSupport(kind, new Vector(0.054, 6.276, -2.99), Math.sin(angle), Math.cos(angle), 6.2, 0);
				final Set<Position> visited = new HashSet<>();
				visited.add(p.block);
				for (OverheadSupport.Section section : p.sections()) {
					assertTrue(visited.contains(OverheadSupport.Section.parent(section.position, section.part)));
					assertTrue(visited.add(section.position));
				}
				assertTrue(visited.size() <= (kind.tracks > 2 ? 62 : 48));
			}
		}
	}

	@Test
	void reversedAndAdjacentSelectionsShareTheSameSurveyIncludingShortLastBays() {
		final Position end = A.offset(0, 0, -103);
		final Position across = A.offset(6, 0, 0);
		final Position opposite = end.offset(6, 0, 0);
		rail(A, Angle.N, end, Angle.S);
		rail(across, Angle.N, opposite, Angle.S);
		for (Mode mode : Mode.values()) {
			final Plan first = plan(A, end, mode, true, 180);
			final Plan again = plan(end, A, mode, true, 180);
			for (int i = 0; i < first.runs.size(); i++) {
				final List<OverheadSupport> row = first.runs.get(i);
				assertEquals(7, row.size());
				for (int j = 0; j < row.size(); j++) {
					final OverheadSupport p = row.get(j);
					assertTrue(p.matches(again.runs.get(i).get(row.size() - 1 - j)));
					if (j == 0) continue;
					final double span = row.get(j - 1).foot.distanceTo(p.foot);
					assertTrue(span > 10 && span < 20.00001);
				}
			}
		}
		graph.clear();
		final Position turn = A.offset(60, 0, -60);
		final Position inside = turn.offset(0, 0, 6);
		rail(A, Angle.N, turn, Angle.W);
		rail(across, Angle.N, inside, Angle.W);
		final List<OverheadSupport> outer = plan(A, turn, Mode.GANTRY, true, 180).runs.get(0);
		final List<OverheadSupport> inner = plan(inside, across, Mode.GANTRY, true, 90).runs.get(0);
		assertEquals(outer.size(), inner.size());
		for (int i = 0; i < inner.size(); i++) assertTrue(outer.get(i).matches(inner.get(inner.size() - i - 1)));
	}

	@Test
	void curvedManualConnectionsFollowTheSameLaneInBothDirections() {
		// The inner contact is geometrically closer to the far outer contact on
		// this arc, but the collector travels around the outer curve.
		final double t = Math.PI / 8;
		for (Kind kind : Arrays.asList(Kind.CENTRE, Kind.GANTRY)) {
			final OverheadSupport pair = OverheadSupport.manual(kind, A.offset(kind == Kind.CENTRE ? 3 : -3, 0, 0), 180);
			for (int lane = 0; lane < 2; lane++) {
				final int expected = lane;
				for (int sign : new int[]{-1, 1}) {
					final double x = Math.cos(t), z = Math.sin(t);
					final double r = 60 - lane * 6 + sign * 3;
					final Vector foot = new Vector(60.5 - r * x, A.getY(), 0.5 - r * z);
					final OverheadSupport single = new OverheadSupport(Kind.LEFT, foot, sign * x, sign * z, 6, 0);
					final int[] calls = {0};
					pair.connections(single, (a, b) -> {
						assertEquals(expected, a);
						assertEquals(0, b);
						calls[0]++;
					});
					single.connections(pair, (a, b) -> {
						assertEquals(0, a);
						assertEquals(expected, b);
						calls[0]++;
					});
					assertEquals(2, calls[0]);
				}
			}
		}
	}

	@Test
	void roundedDiagonalNodesStayAlignedWhenEnteringAndLeavingAPair() {
		final Position end = A.offset(41, 0, -99);
		for (int x : new int[]{5, 6}) {
			for (int z : new int[]{2, 3}) {
				graph.clear();
				final Position other = A.offset(x, 0, z);
				final Position across = end.offset(x, 0, z);
				rail(A, Angle.NNE, end, Angle.SSW);
				rail(other, Angle.NNE, across, Angle.SSW);
				final List<OverheadSupport> single = plan(A, end, Mode.SINGLE, false, 202.5F).runs.get(0);
				for (Mode mode : Arrays.asList(Mode.CENTRE, Mode.GANTRY, Mode.OUTSIDE)) {
					final Plan first = plan(A, end, mode, true, 202.5F);
					final Plan again = plan(across, other, mode, true, 22.5F);
					final List<OverheadSupport> row = first.runs.get(0);
					assertEquals(7, row.size());
					for (int i = 0; i < row.size(); i++) {
						final OverheadSupport p = row.get(i);
						final List<OverheadSupport> mirror = again.runs.get(again.runs.size() - 1);
						assertTrue(p.matches(mirror.get(row.size() - 1 - i)));
						if (i == 0 || i == row.size() - 1) {
							final Vector contact = single.get(i).wire(0);
							assertEquals(0, p.wire(p.laneAt(contact)).distanceTo(contact), 1E-5);
						}
						if (i > 0) assertTrue(p.foot.distanceTo(row.get(i - 1).foot) <= 20.001);
					}
				}
			}
		}
	}

	@Test
	void tightBendsKeepMastsOnTheirAlignmentAndMoveOnlyTheClamps() {
		for (int radius : new int[]{18, 20, 22, 60}) {
			graph.clear();
			final Position end = A.offset(radius, 0, -radius);
			final Position startInside = A.offset(6, 0, 0);
			final Position endInside = end.offset(0, 0, 6);
			rail(A, Angle.N, end, Angle.W);
			rail(startInside, Angle.N, endInside, Angle.W);
			for (Mode mode : Arrays.asList(Mode.GANTRY, Mode.OUTSIDE, Mode.CENTRE)) {
				final Plan forward = plan(A, end, mode, true, 180);
				final Plan reverse = plan(endInside, startInside, mode, true, 90);
				for (int j = 0; j < forward.runs.size(); j++) {
					final List<OverheadSupport> row = forward.runs.get(j);
					final List<OverheadSupport> mirror = reverse.runs.get(reverse.runs.size() - 1 - j);
					assertEquals(row.size(), mirror.size());
					for (int i = 0; i < row.size(); i++) {
						final OverheadSupport support = row.get(i);
						assertTrue(support.valid());
						assertTrue(support.matches(mirror.get(row.size() - 1 - i)));
						for (int lane = 0; lane < (support.kind.paired() ? 2 : 1); lane++) {
							final Vector alignment = support.alignment(lane);
							final double r = Math.hypot(alignment.x - radius - 0.5, alignment.z - 0.5);
							assertTrue(Math.abs(r - radius) < 0.001 || Math.abs(r - radius + 6) < 0.001);
							final Vector wire = support.wire(lane);
							final double offset = Math.hypot(wire.x - radius - 0.5, wire.z - 0.5) - r;
							assertEquals(alignment.y, wire.y, 1E-8);
							assertEquals(Math.abs(support.shift(lane)), offset, 1E-5);
							if (r < 20.5) assertTrue(offset > 0 && offset <= OverheadSupport.MAX_SHIFT + 1E-6);
							if (r > 21) assertEquals(0, offset, 1E-6);
						}
					}
				}
			}
		}
	}

	@Test
	void oneStripRemainsInContactAcrossTightCurveTransitions() {
		// Sweep a whole car through the entry, moving arc and exit. Vary
		// the last approach bay so the tangent can fall between supports.
		for (int approach : new int[]{61, 63, 72, 77, 80}) {
			graph.clear();
			final Position entry = A.offset(0, 0, -approach);
			final Position exit = entry.offset(18, 0, -18);
			final Position end = exit.offset(83, 0, 0);
			for (int i : new int[]{0, 6}) {
				rail(A.offset(i, 0, 0), Angle.N, entry.offset(i, 0, 0), Angle.S);
				rail(entry.offset(i, 0, 0), Angle.N, exit.offset(0, 0, i), Angle.W);
				rail(exit.offset(0, 0, i), Angle.E, end.offset(0, 0, i), Angle.W);
			}
			final List<OverheadSupport> row = plan(A, end, Mode.CENTRE, true, 180).runs.get(0);
			final OverheadPath path = OverheadPath.find(graph, A.offset(6, 0, 0), end.offset(0, 0, 6));
			assertNotNull(path);
			for (double[] stock : COLLECTORS) {
				for (double d = approach - 18; d < approach + 38; d += 0.1) {
					final Vector front = Vector.getAverage(path.at(d + stock[0] - 1), path.at(d + stock[0] + 1));
					final Vector back = Vector.getAverage(path.at(d - stock[0] - 1), path.at(d - stock[0] + 1));
					final Vector midpoint = Vector.getAverage(front, back);
					final Vector axis = new Vector(front.x - back.x, 0, front.z - back.z).normalize();
					for (int side : new int[]{-1, 1}) {
						assertTrue(contact(row, midpoint, axis, stock[1] * side, stock[3]) ||
								contact(row, midpoint, axis, stock[2] * side, stock[3]));
					}
				}
			}
		}
	}

	private static boolean contact(List<OverheadSupport> row, Vector midpoint, Vector axis, double offset, double halfWidth) {
		for (int i = 1; i < row.size(); i++) {
			final Vector a = row.get(i - 1).wire(1);
			final Vector b = row.get(i).wire(1);
			final double dx = b.x - a.x, dz = b.z - a.z;
			final double length = dx * axis.x + dz * axis.z;
			if (length <= 1E-8) continue;
			final double x = a.x - midpoint.x, z = a.z - midpoint.z;
			final double t = (offset - x * axis.x - z * axis.z) / length;
			if (t < 0 || t > 1) continue;
			final double lateral = (x + dx * t) * axis.z - (z + dz * t) * axis.x;
			return Math.abs(lateral) + 0.017 * Math.hypot(dx, dz) / length < halfWidth;
		}
		return false;
	}

	@Test
	void cannotBridgeMissingRailsOrReverseAtASwitch() {
		rail(A, Angle.N, B, Angle.S);
		final Position other = A.offset(60, 0, -60);
		rail(A, Angle.N, other, Angle.W);
		assertEquals(OverheadLayout.Failure.NO_RAIL, OverheadLayout.plan(graph, B, other, Mode.SINGLE, false, 0).failure);
		assertEquals(OverheadLayout.Failure.NO_RAIL, OverheadLayout.plan(graph, A, A, Mode.SINGLE, false, 0).failure);
		assertEquals(OverheadLayout.Failure.TOO_LONG, OverheadLayout.plan(graph, A, B.offset(0, 0, -3000), Mode.SINGLE, false, 0).failure);
	}
}
