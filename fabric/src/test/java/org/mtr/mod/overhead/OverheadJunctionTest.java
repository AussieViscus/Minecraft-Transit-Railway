package org.mtr.mod.overhead;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.overhead.OverheadLayout.Plan;
import org.mtr.mod.overhead.OverheadLayout.Span;
import org.mtr.mod.overhead.OverheadSupport.Kind;
import org.mtr.mod.overhead.OverheadSupport.Mode;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.overhead.OverheadSupport.*;

class OverheadJunctionTest {
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();
	private static final Position A = at(0, 0);

	private static Position at(int x, int d) {
		return new Position(x, -60, -d);
	}

	private void add(Position a, Position b) {
		rail(a, Angle.N, b, Angle.S);
	}

	private void rail(Position a, Angle from, Position b, Angle to) {
		final Rail rail = Rail.newRail(a, from, b, to, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
		assertTrue(rail.isValid());
		graph.computeIfAbsent(a, k -> new HashMap<>()).put(b, rail);
		graph.computeIfAbsent(b, k -> new HashMap<>()).put(a, rail);
	}

	private void crossing(int d, boolean scissors) {
		graph.clear();
		for (int x : new int[]{0, 6}) {
			add(at(x, -40), at(x, 0));
			add(at(x, 0), at(x, d));
			add(at(x, d), at(x, d + 40));
		}
		add(A, at(6, d));
		if (scissors) add(at(6, 0), at(0, d));
	}

	private Plan plan(Position a, Position b, Mode mode, boolean right, float yaw) {
		return plan(a, b, mode, right, yaw, GantryTracks.AUTO);
	}

	private Plan plan(Position a, Position b, Mode mode, boolean right, float yaw, GantryTracks count) {
		final Plan plan = OverheadLayout.plan(graph, a, b, mode, right, yaw, count);
		assertNull(plan.failure, mode.toString());
		final Set<Position> occupied = new HashSet<>();
		for (List<OverheadSupport> run : plan.runs) {
			for (OverheadSupport s : run) {
				assertTrue(s.kind.isWired() && s.valid() && plan.clear(s));
				assertTrue(occupied.add(s.block));
				for (OverheadSupport.Section part : s.sections()) assertTrue(occupied.add(part.position));
			}
		}
		for (Span span : plan.spans) {
			assertTrue(occupied.contains(span.a.block) && occupied.contains(span.b.block));
			assertNotEquals(span.a.block, span.b.block);
			assertTrue(span.a.foot.distanceTo(span.b.foot) <= MAX_LINK);
		}
		return plan;
	}

	@Test
	void uncatchableShortSwitchIsNotPartlyBuiltInAnyMode() {
		for (int d : new int[]{6, 7}) {
			crossing(d, false);
			for (Mode mode : Mode.values()) {
				for (int x : mode == Mode.SINGLE ? new int[]{6} : new int[]{0, 6}) {
					final Plan p = OverheadLayout.plan(graph, A, at(x, d), mode, true, 180);
					assertEquals(OverheadLayout.Failure.TOO_TIGHT, p.failure, d + " " + mode + " " + x);
					assertTrue(p.spans.isEmpty() && p.runs.isEmpty());
				}
			}
		}
	}

	@Test
	void auxiliarySlotsTransposeWithoutOverwritingLegacyChannels() {
		long mask = 0;
		for (int from = 0; from < 4; from++) {
			for (int to = 0; to < 4; to++) {
				final long bit = lanePair(from, to);
				assertEquals(1, Long.bitCount(bit));
				assertEquals(0, bit & mask);
				assertEquals(lanePair(to, from), reverseLanes(bit));
				if (from < 2 && to < 2) assertEquals(1 << (2 * from + to), bit);
				mask |= bit;
			}
		}
		assertEquals(65535, mask);
		for (int i = 0; i <= mask; i++) assertEquals(i, reverseLanes(reverseLanes(i)));
	}

	@Test
	void pairedSurveyWiresOneOrBothDiagonalsFromSharedSupports() {
		for (boolean scissors : new boolean[]{false, true}) {
			for (int d : new int[]{16, 20, 26, 40, 48}) {
				crossing(d, scissors);
				for (Mode mode : new Mode[]{Mode.CENTRE, Mode.GANTRY, Mode.OUTSIDE}) {
					final Plan forward = plan(A, at(0, d), mode, true, 180);
					final Plan reverse = plan(at(6, d), at(6, 0), mode, true, 0);
					final int bays = mode == Mode.CENTRE ? 1 : (int) Math.ceil(d / 20D);
					assertEquals(bays * (scissors ? 4 : 3), forward.spans.size());
					assertEquals(bays * (scissors ? 2 : 1), forward.spans.stream().filter(s -> s.wire.branch).count());
					assertEquals((bays - 1) * (scissors ? 2 : 1), forward.spans.stream().filter(s -> s.fromArm != null).count());
					assertEquals(forward.spans.size(), reverse.spans.size());
					assertEquals((mode == Mode.OUTSIDE ? 2 : 1) * (bays + 1), forward.runs.stream().mapToInt(List::size).sum());
					long mask = 0;
					for (Span span : forward.spans) {
						final Vector a = span.from(), b = span.to();
						if (span.wire.branch) assertTrue(Math.abs(a.x - b.x) > 0.3);
						else assertEquals(0, Math.abs(a.x - b.x), 1E-6);
						if (span.fromArm != null) assertTrue(span.fromArm.fits(span.a));
						if (span.toArm != null) assertTrue(span.toArm.fits(span.b));
						mask |= a.z > b.z ? lanePair(span.first, span.second) : lanePair(span.second, span.first);
						assertTrue(reverse.spans.stream().anyMatch(other -> (other.from().distanceTo(a) < 1E-6 &&
								other.to().distanceTo(b) < 1E-6 && span.wire.equals(other.wire)) ||
								(other.to().distanceTo(a) < 1E-6 && other.from().distanceTo(b) < 1E-6 && span.wire.reverse().equals(other.wire))));
					}
					if (scissors && mode != Mode.OUTSIDE && bays == 1) assertEquals(15, mask);
					if (mode == Mode.CENTRE && d >= 36) assertEquals(Kind.CENTRE, forward.runs.get(0).get(0).kind);
				}
			}
		}
	}

	@Test
	void directCrossoverUsesOnlyItsOwnTwoAnchorsInEveryToolMode() {
		crossing(24, false);
		for (Mode mode : Mode.values()) {
			final Plan p = plan(A, at(6, 24), mode, true, 180);
			assertEquals(1, p.spans.size());
			final Span span = p.spans.get(0);
			assertTrue(span.wire.branch);
			assertTrue(span.wire.size() > 4);
			assertEquals(2, p.runs.get(0).size());
			assertEquals(6, Math.abs(span.a.wire(0).x - span.b.wire(0).x), 1E-6);
		}
	}

	@Test
	void aTerminatingRoadWithNoExitStillHasBothThroughWiresAndTheReturn() {
		for (int x : new int[]{0, 6}) {
			add(at(x, -40), at(x, 0));
			add(at(x, 0), at(x, 32));
		}
		add(A, at(6, 32));
		final Plan p = plan(at(0, -40), at(0, 32), Mode.CENTRE, true, 180);
		assertEquals(7, p.spans.size());
		assertEquals(4, p.runs.get(0).size());
		assertEquals(1, p.spans.stream().filter(s -> s.wire.branch).count());
	}

	@Test
	void alsoFindsAnUnambiguousMultiEdgeReturnButLeavesTheSidingAlone() {
		for (int x : new int[]{0, 6}) {
			add(at(x, -36), at(x, 0));
			add(at(x, 0), at(x, 30));
			add(at(x, 30), at(x, 66));
		}
		rail(A, Angle.N, at(3, 15), Angle.SSW);
		rail(at(3, 15), Angle.NNE, at(6, 30), Angle.S);
		add(at(6, 0), at(12, 30));
		final Plan through = plan(at(0, -36), at(0, 66), Mode.CENTRE, true, 180);
		assertEquals(1, through.spans.stream().filter(s -> s.wire.branch).count());
		final Span diag = through.spans.stream().filter(s -> s.wire.branch).findFirst().orElseThrow();
		assertEquals(30, Math.abs(diag.b.wire(diag.second).z - diag.a.wire(diag.first).z), 1E-4);
		assertTrue(diag.wire.size() >= 4);
		final Plan siding = plan(at(6, 0), at(12, 30), Mode.SINGLE, true, 180);
		assertEquals(1, siding.spans.size());
		assertEquals(2, siding.runs.get(0).size());
	}

	@Test
	void crossesASeparateRailBetweenItsNodesButSkipsAnUnderpass() {
		for (int y : new int[]{0, -10, 14}) {
			graph.clear();
			add(A, at(0, 80));
			rail(at(-90, 40).offset(0, y, 0), Angle.E, at(90, 40).offset(0, y, 0), Angle.W);
			final Plan p = plan(A, at(0, 80), Mode.SINGLE, false, 180);
			assertEquals(y == 0 ? 4 : 5, p.runs.get(0).size());
			for (OverheadSupport s : p.runs.get(0)) if (y == 0) assertNotEquals(-40, s.block.getZ());
		}
	}

	@Test
	void neverForcesASupportThroughAFouledEnd() {
		add(A, at(0, 80));
		rail(at(-90, 80), Angle.E, at(90, 80), Angle.W);
		final Plan p = OverheadLayout.plan(graph, A, at(0, 80), Mode.SINGLE, false, 180);
		assertEquals(OverheadLayout.Failure.NO_CLEARANCE, p.failure);
		assertTrue(p.runs.isEmpty() && p.spans.isEmpty());
	}

	@Test
	void sweepRigidCarsOverRenderedContactSegmentsInBothDirections() {
		for (int d : new int[]{8, 9, 10, 11, 12, 14, 16, 18, 20, 24, 30, 40, 48, 60, 80, 100, 140}) {
			crossing(d, false);
			sweep(d, true);
		}
	}

	private void split(int d, Angle heading) {
		crossing(d, false);
		graph.get(A).remove(at(6, d));
		graph.get(at(6, d)).remove(A);
		rail(A, Angle.N, at(3, d / 2), heading.getOpposite());
		rail(at(3, d / 2), heading, at(6, d), Angle.S);
	}

	@Test
	void splitJunctionChecksActualCurveEvenBetweenLongStraightApproaches() {
		split(6, Angle.NEE);
		for (Mode mode : Mode.values()) {
			final Position end = at(mode == Mode.SINGLE ? 6 : 0, 6);
			assertEquals(OverheadLayout.Failure.TOO_TIGHT, OverheadLayout.plan(graph, A, end, mode, true, 180).failure);
		}
		for (int d : new int[]{8, 12, 24, 40, 50, 70, 90, 96, 98, 120}) {
			for (Angle heading : new Angle[]{Angle.NE, Angle.NEE}) {
				split(d, heading);
				sweep(d, false);
			}
		}
	}

	@Test
	void everyHeadingKeepsBothScissorsDiagonalsOnARepeatSurvey() {
		for (Angle angle : Angle.values()) {
			final float yaw = (float) Math.toDegrees(Math.atan2(-angle.cos, angle.sin));
			for (double stagger : new double[]{0, 0.62}) {
				graph.clear();
				final Position b = A.offset(Math.round(40 * angle.cos), 0, Math.round(40 * angle.sin));
				final long x = Math.round(stagger * angle.cos - 6 * angle.sin);
				final long z = Math.round(stagger * angle.sin + 6 * angle.cos);
				final Position c = A.offset(x, 0, z), end = b.offset(x, 0, z);
				for (Position u : new Position[]{A, c}) {
					for (Position v : new Position[]{b, end}) rail(u, angle, v, angle.getOpposite());
				}
				for (Mode mode : new Mode[]{Mode.CENTRE, Mode.GANTRY, Mode.OUTSIDE}) {
					final Plan p = plan(A, b, mode, true, yaw);
					final Plan q = plan(end, c, mode, true, yaw + 180);
					assertEquals(2, p.spans.stream().filter(s -> s.wire.branch && s.fromArm == null).count());
					assertEquals(p.spans.size(), q.spans.size());
					for (Span s : p.spans) {
						assertTrue(q.spans.stream().anyMatch(r -> s.a.block.equals(r.a.block) && s.b.block.equals(r.b.block) &&
								s.from().distanceTo(r.from()) < 1E-5 && s.to().distanceTo(r.to()) < 1E-5 && s.wire.equals(r.wire)));
					}
				}
			}
		}
	}

	private void ladder(int length, int gap, int side) {
		graph.clear();
		final int finish = length * 2 + gap;
		for (int x : side == 0 ? new int[]{0, 6} : new int[]{0, 6, side < 0 ? -6 : 12}) {
			add(at(x, -10), at(x, 0));
			add(at(x, 0), at(x, length));
			if (gap > 0) add(at(x, length), at(x, length + gap));
			add(at(x, length + gap), at(x, finish));
			add(at(x, finish), at(x, finish + 10));
		}
		final int outer = side < 0 ? 6 : 0, inner = 6 - outer;
		add(at(outer, 0), at(inner, length));
		add(at(inner, length + gap), at(outer, finish));
		if (side == 0) {
			add(at(inner, 0), at(outer, length));
			add(at(outer, length + gap), at(inner, finish));
		} else add(at(side < 0 ? -6 : 12, 0), at(inner, length));
	}

	private Plan repeat(int finish, Mode mode) {
		final Plan p = plan(at(0, -10), at(0, finish), mode, true, 180, GantryTracks.TWO);
		final Plan q = plan(at(6, finish), at(6, -10), mode, true, 0, GantryTracks.TWO);
		assertEquals(p.spans.size(), q.spans.size());
		for (Span s : p.spans) {
			assertTrue(q.spans.stream().anyMatch(r -> s.a.matches(r.a) && s.b.matches(r.b) &&
					s.from().distanceTo(r.from()) < 1E-5 && s.to().distanceTo(r.to()) < 1E-5 && s.wire.equals(r.wire)));
		}
		return p;
	}

	@Test
	void outsideRowsDoNotCompeteForTheSameFootOnConsecutiveScissors() {
		for (int d : new int[]{8, 9, 10, 20}) {
			for (int gap : new int[]{0, 4, 20}) {
				ladder(d, gap, 0);
				final Plan p = repeat(2 * d + gap + 10, Mode.OUTSIDE);
				assertEquals(4, p.spans.stream().filter(s -> s.wire.branch).count());
				for (List<OverheadSupport> row : p.runs) for (OverheadSupport s : row) {
					assertTrue(s.foot.x < 0 || s.foot.x > 7);
				}
			}
		}
	}

	@Test
	void aThirdRoadCanMoveOneLegButCannotAcquireTheSelectedPairOfWires() {
		for (int side : new int[]{-1, 1}) {
			for (int d : new int[]{8, 16, 20, 40, 60, 96}) {
				ladder(d, 10, side);
				for (Mode mode : new Mode[]{Mode.OUTSIDE, Mode.CENTRE, Mode.GANTRY}) {
					final Plan p = repeat(2 * d + 20, mode);
					assertTrue(p.spans.stream().filter(s -> s.wire.branch).count() >= 2);
					int extended = 0;
					for (List<OverheadSupport> row : p.runs) for (OverheadSupport s : row) {
						if (s.kind == Kind.GANTRY && Math.max(s.reach, s.farReach) > MAX_REACH) {
							assertTrue(Math.min(s.reach, s.farReach) <= MAX_REACH);
							assertEquals(3.5, s.point(s.railMidpoint(), 0, 0).x, 1E-6);
							assertEquals(3, s.hangingLanes(-1));
							assertTrue(s.sections().size() < 72);
							assertTrue(s.beamCells().size() < 64);
							extended++;
						}
					}
					if (d <= 16) assertTrue(extended > 0);
					for (Span s : p.spans) {
						assertTrue(s.from().x > 0 && s.from().x < 7 && s.to().x > 0 && s.to().x < 7);
						if (!s.wire.branch) assertEquals(s.from().x, s.to().x, 1E-6);
					}
				}
			}
		}
	}

	private void sweep(int d, boolean direct) {
		// Half bogie distance, two strip positions and usable half width.
		final double[][] cars = {{7.55, 6.566, 6.914, 0.700}, {8.16, 8.0745, 8.5575, 0.473},
				{8.16, 7.8895, 8.3725, 0.473}, {7.82, 7.9585, 8.4415, 0.473}};
		for (Mode mode : Mode.values()) {
			final Plan p = plan(A, at(mode == Mode.SINGLE ? 6 : 0, d), mode, true, 180);
			final OverheadPath path = OverheadPath.find(graph, at(0, -40), at(6, d + 40));
			assertNotNull(path);
			final List<Vector[]> lines = new ArrayList<>();
			lines.add(new Vector[]{path.at(0), path.at(40)});
			lines.add(new Vector[]{path.at(path.length - 40), path.at(path.length)});
			for (Span span : p.spans) {
				if (!span.wire.branch && mode != Mode.SINGLE) continue;
				if (direct) assertEquals(d < 12, span.wire.spread > 0);
				final long pair = lanePair(span.fromArm == null ? span.first : 2, span.toArm == null ? span.second : 2);
				final OverheadMesh mesh = OverheadMesh.span(span.a, span.b, pair, Collections.singletonMap(pair, span.wire), 0, 0,
						span.fromArm == null ? Collections.emptyMap() : Collections.singletonMap(2, span.fromArm),
						span.toArm == null ? Collections.emptyMap() : Collections.singletonMap(2, span.toArm));
				final int[] faces = {0};
				mesh.draw((v, start, u, w, u2, v2, face, color) -> {
					if ((int) (4 * u) + 4 * (int) (4 * w) != 7 || faces[0]++ % 6 != 0) return;
					lines.add(new Vector[]{centre(span.a.block, v, start), centre(span.a.block, v, start + 6)});
				});
				assertEquals(6 * (span.wire.size() + 1) * (span.wire.spread > 0 ? 2 : 1), faces[0]);
			}
			assertTrue(lines.size() > 2, "Missing crossing at " + d);
			for (double[] car : cars) {
				for (double l = 22; l <= path.length - 22; l += 0.08) {
					final Vector f = Vector.getAverage(path.at(l + car[0] - 1), path.at(l + car[0] + 1));
					final Vector r = Vector.getAverage(path.at(l - car[0] - 1), path.at(l - car[0] + 1));
					final Vector m = Vector.getAverage(f, r);
					final Vector t = new Vector(f.x - r.x, 0, f.z - r.z).normalize();
					for (List<OverheadSupport> row : p.runs) {
						for (OverheadSupport s : row) {
							clearance(m, t, s.foot, car[0]);
							if (s.kind.isGantry()) clearance(m, t, s.point(s.width(), 0, 0), car[0]);
						}
					}
					for (int side : new int[]{-1, 1}) {
						boolean touches = false;
						for (Vector[] line : lines) {
							if (touches(line, m, t, side * car[1], car[3]) || touches(line, m, t, side * car[2], car[3])) {
								touches = true;
								break;
							}
						}
						if (!touches) fail(mode + " lost strip at " + d + " m, distance " + l + ", bogie " + car[0] + ", direction " + side);
					}
				}
			}
		}
	}

	private static Vector centre(Position origin, float[] v, int index) {
		// First bar face is its top face. Average the two edges.
		final double x = (v[index] + v[index + 3]) / 2;
		final double z = (v[index + 2] + v[index + 5]) / 2;
		return new Vector(origin.getX() + x, origin.getY() + CONTACT, origin.getZ() + z);
	}

	private static void clearance(Vector m, Vector t, Vector foot, double bogie) {
		final double along = Math.abs((foot.x - m.x) * t.x + (foot.z - m.z) * t.z);
		final double lateral = Math.abs((foot.x - m.x) * t.z - (foot.z - m.z) * t.x);
		// Cab/coach dimensions from the supplied meshes, plus post clearance.
		if (along <= (bogie == 8.16 ? 13.12 : 11.56)) {
			final double body = bogie == 8.16 ? (along < 11.75 ? 1.82 : along < 12.74 ? 1.69 : 0.56) : 1.65;
			assertTrue(lateral > body + 0.25, "Body intersects mast");
		}
	}

	private static boolean touches(Vector[] line, Vector m, Vector axis, double offset, double half) {
		final double dx = line[1].x - line[0].x, dz = line[1].z - line[0].z;
		final double length = dx * axis.x + dz * axis.z;
		if (Math.abs(length) < 1E-8) return false;
		final double x = line[0].x - m.x, z = line[0].z - m.z;
		final double f = (offset - x * axis.x - z * axis.z) / length;
		if (f < -1E-6 || f > 1.000001) return false;
		return Math.abs((x + dx * f) * axis.z - (z + dz * f) * axis.x) + 0.017 * Math.hypot(dx, dz) / Math.abs(length) < half;
	}

	@Test
	void relativePackedWiresSurviveReverseCopiesAndWorldBorderCoordinates() {
		for (int x : new int[]{-29999930, 0, 29999930}) {
			final Position origin = new Position(x, -63, -x);
			final List<Vector> bends = new ArrayList<>();
			for (int i = 0; i < 64; i++) bends.add(new Vector(x + i - 30.5, -57 + Math.sin(i), -x - i + 17.8));
			final OverheadWire wire = OverheadWire.between(bends, true, 0.21);
			final long[] data = wire.encode(origin);
			assertEquals(wire, OverheadWire.decode(origin, data));
			assertEquals(wire, wire.reverse().reverse());
			final OverheadWire moved = OverheadWire.decode(origin.offset(10, 4, -12), data);
			assertNotNull(moved);
			for (int i = 0; i < wire.size(); i++) assertEquals(0, moved.knot(i).distanceTo(bends.get(i).add(10, 4, -12)), 0.00022);
		}
		assertNull(OverheadWire.decode(A, new long[66]));
		assertNull(OverheadWire.decode(A, new long[]{0, 1L << 20}));
		assertNull(OverheadWire.decode(A, new long[]{-1}));
	}

	@Test
	void shortenedPortalsHaveTheSameDetailsAndMountsAsOriginals() {
		for (Kind kind : new Kind[]{Kind.GANTRY, Kind.REGIONAL}) {
			final OverheadSupport s = manual(kind, A, 180);
			final OverheadSupport legacy = new OverheadSupport(kind, s.foot, s.dx, s.dz, s.spacing, 0, 0, 0, LEGACY_BEAM);
			assertEquals(9, s.beamHeight);
			assertEquals(11, legacy.beamHeight);
			assertEquals(4, legacy.sections().size() - s.sections().size());
			assertEquals(s.beamCells().size(), legacy.beamCells().size());
			for (int i = 0; i < s.beamCells().size(); i++) assertEquals(s.beamCells().get(i).offset(0, 2, 0), legacy.beamCells().get(i));
			assertEquals(s.wire(0).y, legacy.wire(0).y);
			assertEquals(0, legacy.hangingLanes(1L << 3));
			assertEquals(kind == Kind.GANTRY ? 3 : 0, s.hangingLanes((1L << 3) | (1L << 9)));
			for (boolean detailed : new boolean[]{false, true}) {
				final int[] before = new int[16], after = new int[16];
				OverheadMesh.structure(legacy, detailed).draw((v, i, u, w, u2, v2, f, c) -> before[(int) (u * 4) + 4 * (int) (w * 4)]++);
				OverheadMesh.structure(s, detailed, 0, s.hangingLanes(~0L)).draw((v, i, u, w, u2, v2, f, c) -> after[(int) (u * 4) + 4 * (int) (w * 4)]++);
				assertArrayEquals(before, after);
			}
		}
	}
}
