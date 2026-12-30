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

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.overhead.OverheadSupport.*;

class OverheadTracksTest {
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();

	private static Position p(int x, int z) {
		return new Position(x, 40, z);
	}

	private void rail(Position a, Angle from, Position b, Angle to) {
		final Rail rail = Rail.newRail(a, from, b, to, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 110, 110, false, false, true, false, true, TransportMode.TRAIN);
		assertTrue(rail.isValid());
		graph.computeIfAbsent(a, key -> new HashMap<>()).put(b, rail);
		graph.computeIfAbsent(b, key -> new HashMap<>()).put(a, rail);
	}

	private Plan select(Position a, Position b, Mode mode, boolean right, float yaw, GantryTracks count) {
		final Plan plan = OverheadLayout.select(graph, a, b, mode, right, yaw, count);
		assertNull(plan.failure, mode + " " + count);
		final Set<Position> occupied = new HashSet<>();
		for (List<OverheadSupport> row : plan.runs) {
			for (OverheadSupport support : row) {
				assertTrue(support.valid());
				assertTrue(plan.clear(support));
				assertTrue(occupied.add(support.block));
				assertTrue(support.sections().size() < 72);
				for (Section section : support.sections()) assertTrue(occupied.add(section.position));
			}
		}
		return plan;
	}

	private static List<OverheadSupport> gantries(Plan plan, Kind kind) {
		assertEquals(1, plan.runs.size());
		final List<OverheadSupport> row = plan.runs.get(0);
		assertTrue(row.size() >= 2);
		for (OverheadSupport s : row) assertEquals(kind, s.kind);
		assertEquals(kind.lanes * (row.size() - 1), plan.spans.stream().filter(s -> !s.wire.branch).count());
		return row;
	}

	@Test
	void translatedCurvesFromEitherSideAndThroughTheApproach() {
		// Three parallel curves with staggered ends and a second approach
		// entering the middle road through the points at the first node.
		for (int z : new int[]{664, 670, 676}) rail(p(7101, z + 25), Angle.NWW, p(6966, z), Angle.E);
		for (int z : new int[]{626, 632}) rail(p(6771, z), Angle.SEE, p(6966, z + 38), Angle.W);
		for (int z : new int[]{670, 676}) rail(p(6716, z), Angle.E, p(6966, z), Angle.W);
		for (Mode mode : new Mode[]{Mode.OUTSIDE, Mode.CENTRE, Mode.GANTRY}) {
			final Plan run = select(p(6966, 664), p(7101, 689), mode, false, -90, GantryTracks.AUTO);
			final int count = mode == Mode.GANTRY ? 3 : 2;
			if (count == 3) gantries(run, Kind.GANTRY_3);
			for (int i = 0; i < count; i++) checkContact(run, p(6966, 664 + 6 * i), p(7101, 689 + 6 * i));
			final Plan reverse = select(p(7101, 689), p(6966, 664), mode, true, 112.5F, GantryTracks.AUTO);
			assertEquals(run.spans.size(), reverse.spans.size());
			final Plan approach = select(p(6771, 626), p(7101, 689), mode, false, -67.5F, GantryTracks.AUTO);
			for (int i = 0; i < 2; i++) checkContact(approach, p(6771, 626 + 6 * i), p(7101, 689 + 6 * i));
		}
	}

	@Test
	void roundedOffsetsWorkAtEveryRailHeadingOnLeftAndRightBends() {
		final Angle[] angles = Angle.values();
		for (Angle start : angles) {
			for (int turn : new int[]{-2, -1, 1, 2}) {
				final Angle end = angles[Math.floorMod(start.ordinal() + turn, angles.length)];
				final Position a = p(0, 0);
				final Position b = a.offset(Math.round(110 * (start.cos + end.cos)), 0, Math.round(110 * (start.sin + end.sin)));
				graph.clear();
				for (int gap : new int[]{0, 6, 13, 19}) {
					final long x = Math.round(-start.sin * gap), z = Math.round(start.cos * gap);
					rail(a.offset(x, 0, z), start, b.offset(x, 0, z), end.getOpposite());
				}
				gantries(select(a, b, Mode.GANTRY, false, start.angleDegrees - 90, GantryTracks.AUTO), Kind.GANTRY_4_WIDE);
				select(b, a, Mode.OUTSIDE, true, end.angleDegrees + 90, GantryTracks.AUTO);
			}
		}
	}

	@Test
	void whenTheMedianClosesEachOutsidePoleJoinsTheCorrectClampOnTheSharedTruss() {
		for (int z : new int[]{0, 6, 12, 18}) rail(p(0, z), Angle.E, p(188, z - 78), Angle.SW);
		for (Mode mode : new Mode[]{Mode.OUTSIDE, Mode.GANTRY}) {
			final Plan run = select(p(188, -78), p(0, 0), mode, true, 45, GantryTracks.TWO);
			assertTrue(run.runs.stream().flatMap(List::stream).anyMatch(s -> s.kind.isGantry() && Math.max(s.reach, s.farReach) > 12));
			if (mode == Mode.GANTRY) gantries(run, Kind.GANTRY);
			checkContact(run, p(0, 0), p(188, -78));
			checkContact(run, p(0, 6), p(188, -72));
		}
	}

	@Test
	void repeatedOffsetsOnAReverseCurveKeepAllFourWiresOverTheRail() {
		for (int x : new int[]{0, 6, 12, 18}) rail(p(x, 0), Angle.S, p(x - 25, 250), Angle.N);
		final Plan run = select(p(18, 0), p(-7, 250), Mode.GANTRY, false, 0, GantryTracks.AUTO);
		gantries(run, Kind.GANTRY_4);
		for (int x : new int[]{0, 6, 12, 18}) checkContact(run, p(x, 0), p(x - 25, 250));
	}

	@Test
	void exactCountsNeverPickUpAnotherThroughTrackOrFallBackToAFewerTrackModel() {
		for (int z : new int[]{0, 6, 13, 19}) rail(p(0, z), Angle.E, p(100, z), Angle.W);
		for (GantryTracks count : GantryTracks.values()) {
			final int n = count == GantryTracks.AUTO ? 4 : count.count;
			final Kind kind = n == 2 ? Kind.GANTRY : n == 3 ? Kind.GANTRY_3 : Kind.GANTRY_4_WIDE;
			for (boolean right : new boolean[]{false, true}) {
				final int side = right ? 19 : 0;
				final Plan run = select(p(0, side), p(100, side), Mode.GANTRY, right, -90, count);
				for (OverheadSupport s : gantries(run, kind)) {
					assertEquals(n == 2 ? 12 : n == 3 ? 19 : 25, s.width(), 1E-6);
					for (int i = 0; i < n; i++) {
						final int index = right ? 4 - n + i : i;
						assertEquals(0.5 + new int[]{0, 6, 13, 19}[index], s.wire(i).z, 1E-6);
					}
				}
			}
		}
		assertEquals(OverheadLayout.Failure.NO_PARALLEL, OverheadLayout.select(graph, p(0, 6), p(100, 6), Mode.GANTRY, false, -90, GantryTracks.FOUR).failure);
		final Plan pair = select(p(0, 6), p(100, 6), Mode.OUTSIDE, false, -90, GantryTracks.FOUR);
		assertEquals(2, pair.runs.size());
		assertEquals(10, pair.spans.size());
	}

	@Test
	void differentLengthConcentricCurvesPreserveEachLaneAcrossReversedSurveys() {
		for (int gap : new int[]{0, 1}) {
			graph.clear();
			final int[] offsets = {0, 6, 12 + gap, 18 + gap};
			for (int x : offsets) rail(p(x, 0), Angle.N, p(90, x - 90), Angle.W);
			final Kind kind = gap == 0 ? Kind.GANTRY_4 : Kind.GANTRY_4_WIDE;
			final Plan run = select(p(0, 0), p(90, -90), Mode.GANTRY, false, 180, GantryTracks.AUTO);
			final List<OverheadSupport> outer = gantries(run, kind);
			final List<OverheadSupport> inside = gantries(select(p(90, offsets[3] - 90), p(offsets[3], 0), Mode.GANTRY, false, 90, GantryTracks.AUTO), kind);
			assertEquals(outer.size(), inside.size());
			for (int i = 0; i < outer.size(); i++) assertTrue(outer.get(i).matches(inside.get(inside.size() - 1 - i)));
			for (int x : offsets) checkContact(run, p(x, 0), p(90, x - 90));
		}
	}

	@Test
	void onlyContinuousAlignedNeighboursAreIncluded() {
		for (int z : new int[]{0, 6}) rail(p(0, z), Angle.E, p(200, z), Angle.W);
		rail(p(0, 12), Angle.E, p(100, 28), Angle.W);
		rail(p(100, 28), Angle.E, p(200, 12), Angle.W);
		rail(p(0, 18), Angle.E, p(200, 18), Angle.W);
		gantries(select(p(0, 0), p(200, 0), Mode.GANTRY, false, -90, GantryTracks.AUTO), Kind.GANTRY);
		assertEquals(OverheadLayout.Failure.NO_PARALLEL, OverheadLayout.select(graph, p(0, 0), p(200, 0), Mode.GANTRY, false, -90, GantryTracks.THREE).failure);
		assertEquals(OverheadLayout.Failure.NO_PARALLEL, OverheadLayout.select(graph, p(0, 0), p(200, 0), Mode.GANTRY, true, -90, GantryTracks.AUTO).failure);
	}

	@Test
	void crossoversOnTheFarPairUseTheSameFourTrackTruss() {
		for (int z : new int[]{0, 6, 12, 18}) rail(p(0, z), Angle.E, p(100, z), Angle.W);
		rail(p(0, 12), Angle.E, p(100, 18), Angle.W);
		final Plan run = select(p(0, 0), p(100, 0), Mode.GANTRY, false, -90, GantryTracks.AUTO);
		gantries(run, Kind.GANTRY_4);
		assertEquals(5, run.spans.stream().filter(s -> s.wire.branch).count());
		assertTrue(run.spans.stream().anyMatch(s -> s.fromArm != null && s.fromArm.fits(s.a)));
	}

	@Test
	void wideManualVariantsShareTheBeamAndKeepOnlyTheMiddleGapWider() {
		for (int i = 0; i < 16; i++) {
			final OverheadSupport powered = manual(Kind.GANTRY_4_WIDE, p(0, 0), i * 22.5F);
			final OverheadSupport regional = manual(Kind.REGIONAL_4_WIDE, p(0, 0), i * 22.5F);
			assertEquals(25, powered.width(), 1E-8);
			assertEquals(powered.beamCells(), regional.beamCells());
			assertEquals(0, regional.connections(powered));
			assertEquals(0, regional.kind.lanes);
			for (int lane = 0; lane < 4; lane++) {
				assertEquals(new int[]{3, 9, 16, 22}[lane], powered.across(lane), 1E-8);
				assertEquals(lane < 2 ? 6 : 19, powered.drop(lane), 1E-8);
			}
		}
	}

	// Check the actual contact path, including the interior of every bay.
	private void checkContact(Plan plan, Position from, Position to) {
		final OverheadPath path = OverheadPath.find(graph, from, to);
		assertNotNull(path);
		for (int i = 0; i <= Math.ceil(path.length * 2); i++) {
			final Vector rail = path.contact(Math.min(i / 2D, path.length));
			double nearest = Double.POSITIVE_INFINITY;
			for (Span span : plan.spans) {
				if (span.wire.branch) continue;
				Vector a = span.from();
				for (int j = 0; j <= span.wire.size(); j++) {
					final Vector b = j == span.wire.size() ? span.to() : span.wire.knot(j);
					final double x = b.x - a.x, z = b.z - a.z;
					final double t = Math.max(0, Math.min(1, ((rail.x - a.x) * x + (rail.z - a.z) * z) / (x * x + z * z)));
					nearest = Math.min(nearest, rail.distanceTo(a.add(x * t, (b.y - a.y) * t, z * t)));
					a = b;
				}
			}
			assertTrue(nearest <= OverheadLayout.LATERAL_ERROR + 0.001, "Wire error " + nearest + " at " + i / 2D);
		}
	}
}
