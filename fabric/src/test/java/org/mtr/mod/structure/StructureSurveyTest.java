package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.overhead.StructureSurvey;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class StructureSurveyTest {
	private static final Position START = new Position(0, 65, 0);
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();

	private Rail add(Position a, Angle from, Position b, Angle to, double radius) {
		final Rail rail = Rail.newRail(a, from, b, to, radius < 0 ? Rail.Shape.QUADRATIC : Rail.Shape.TWO_RADII, Math.max(0, radius), new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
		assertTrue(rail.isValid());
		graph.computeIfAbsent(a, k -> new HashMap<>()).put(b, rail);
		graph.computeIfAbsent(b, k -> new HashMap<>()).put(a, rail);
		return rail;
	}

	private static StructureSettings style(Kind kind, Tracks tracks, Open open) {
		return new StructureSettings(kind, tracks, Bed.SLAB, open, Pier.STEEL, 24, End.CONTINUE, End.CONTINUE, Clearance.BORE);
	}

	private List<StructureSpan> plan(Position start, Position end, StructureSettings settings) {
		final StructureSurvey.Plan result = StructureSurvey.plan(graph, start, end, settings);
		assertNull(result.failure);
		assertFalse(result.spans.isEmpty());
		for (StructureSpan span : result.spans) {
			final StructureSpan saved = StructureSpan.decode(span.anchor, span.encode(), span.foundations);
			assertNotNull(saved);
			assertArrayEquals(span.encode(), saved.encode());
		}
		return result.spans;
	}

	@Test
	void usesTheSavedTwoRadiiAndBothRailOrders() {
		final Position end = START.offset(0, 12, -120);
		final Set<Long> levels = new HashSet<>();
		for (int radius : new int[]{-1, 25, 105, 220, 295}) {
			final Rail rail = add(end, Angle.S, START, Angle.N, radius);
			if (radius > 0) assertEquals(radius, rail.railMath.getVerticalRadius(), 1E-5);
			for (boolean reverse : new boolean[]{false, true}) {
				for (Kind kind : Kind.values()) {
					final List<StructureSpan> spans = plan(reverse ? end : START, reverse ? START : end, style(kind, Tracks.SINGLE, Open.CLOSED));
					for (StructureSpan span : spans) {
						for (double s = span.frames[0].s; s < span.last().s; s += 0.0375) {
							final Vector expected = rail.railMath.getPosition(s, reverse);
							assertEquals(expected.y, span.at(s).centre.y, 0.0031);
						}
					}
					if (!reverse) levels.add(Math.round(spans.get(1).at(10).centre.y * 100000));
				}
			}
		}
		assertEquals(5, levels.size());
	}

	@Test
	void straightCutDoesNotTakeAnyBlockBesideTheProfileOrBeyondTheNodes() {
		final Position end = START.offset(0, 0, -37);
		add(START, Angle.N, end, Angle.S, 0);
		add(START.offset(6, 0, 0), Angle.N, end.offset(6, 0, 0), Angle.S, 0);
		for (Kind kind : new Kind[]{Kind.CITY_LOOP, Kind.METRO}) {
			for (Tracks tracks : new Tracks[]{Tracks.SINGLE, Tracks.SECOND_RIGHT}) {
				final List<StructureSpan> run = plan(START, end, style(kind, tracks, Open.CLOSED));
				final Collection<StructureFootprint.Column> cut = StructureFootprint.survey(run);
				final int maxX = tracks == Tracks.SINGLE ? 4 : 10;
				assertEquals(38 * (maxX + 5), cut.size());
				for (StructureFootprint.Column c : cut) {
					assertTrue(c.x >= -4 && c.x <= maxX && c.z >= -37 && c.z <= 0);
					assertEquals(64, c.low);
					assertEquals(64, c.deck());
					assertEquals(16, c.sixteenths());
					final int top = 70;
					assertTrue(c.high <= top);
					if (c.x == 0) assertEquals(top, c.high);
					if (c.x == -4 || c.x == maxX) {
						final StructureSpan s = run.get(c.owner);
						assertEquals(kind == Kind.METRO ? 68.65 : 68.45, s.roof(s.at(c.distance), c.side(), StructureSpan.ARC, false).y, 1E-6);
					}
					assertEquals(c.x == -4 || c.x == maxX, c.edge());
				}
			}
		}
	}

	@Test
	void translatedDualCurvesKeepBothBedsAndCompleteEndCellsInEitherDirection() {
		for (int turn : new int[]{-2, -1, 1, 2}) {
			final Angle heading = Angle.values()[Math.floorMod(Angle.E.ordinal() + turn, 16)];
			final Position end = START.offset(Math.round(110 * (1 + heading.cos)), 5, Math.round(110 * heading.sin));
			graph.clear();
			final Rail left = add(START, Angle.E, end, heading.getOpposite(), -1);
			final Rail right = add(START.offset(0, 0, 6), Angle.E, end.offset(0, 0, 6), heading.getOpposite(), -1);
			for (Kind kind : Kind.values()) for (boolean reverse : new boolean[]{false, true}) {
				final List<StructureSpan> spans = plan(reverse ? end : START, reverse ? START : end,
						style(kind, reverse ? Tracks.SECOND_LEFT : Tracks.SECOND_RIGHT, Open.CLOSED));
				final Frame terminal = reverse ? spans.get(0).frames[0] : spans.get(spans.size() - 1).last();
				assertEquals(6 * heading.sin, terminal.stagger, 1E-6);
				assertEquals(3 * heading.cos, terminal.half, 1E-6);
				for (StructureSpan span : spans) {
					assertTrue(StructureModel.build(span, 1).size() > 0);
					for (Frame f : span.frames) {
						final Vector p = f.point(reverse ? f.half : -f.half, 0);
						final Vector q = f.point(reverse ? -f.half : f.half, 0);
						for (int side : new int[]{-1, 1}) {
							final Vector post = f.point(side * (f.width() - 0.45), 0);
							assertEquals(f.s, span.nearest(post.x, post.z).s, 1E-6);
						}
						assertEquals(0, left.railMath.getPosition(f.s, reverse).distanceTo(p), 1E-6);
						double d = f.s;
						for (int i = 0; i < 8; i++) {
							final Vector candidate = right.railMath.getPosition(d, reverse);
							d = Math.max(0, Math.min(right.railMath.getLength(), d + (q.x - candidate.x)*f.nz - (q.z - candidate.z)*f.nx));
						}
						assertEquals(0, right.railMath.getPosition(d, reverse).distanceTo(q), 0.001);
						if (f.s > 22 && f.s < span.length - 22) assertEquals(0, f.stagger);
					}
				}
				for (StructureFootprint.Column c : StructureFootprint.survey(spans)) {
					assertTrue(c.low <= c.high && c.high - c.low <= 24, "Incomplete end cell at " + c.x + ", " + c.z);
					assertFalse(c.overlaps());
				}
			}
		}
	}

	@Test
	void concentricCurvesUseEachRoadAndKeepTheStationFloor() {
		final Position end = START.offset(60, 5, -60);
		final Rail left = add(START, Angle.N, end, Angle.W, 110);
		final Rail right = add(START.offset(6, 0, 0), Angle.N, end.offset(0, 0, 6), Angle.W, 110);
		for (Kind kind : Kind.values()) {
			Collection<StructureFootprint.Column> closed = null;
			for (Open open : Open.values()) {
				final List<StructureSpan> spans = plan(START, end, style(kind, Tracks.SECOND_RIGHT, open));
				for (StructureSpan span : spans) {
					for (Frame f : span.frames) {
						assertTrue(f.point(-f.half, 0).distanceTo(left.railMath.getPosition(f.s, false)) < 1E-6);
						assertTrue(f.point(f.half, 0).distanceTo(right.railMath.getPosition(f.s * 0.9, false)) < 0.001);
						if (span.settings.tunnel() && span.settings.open(-1)) assertEquals(0, span.haunch(f, -1));
					}
				}
				final Collection<StructureFootprint.Column> cells = StructureFootprint.survey(spans);
				if (closed == null) closed = cells;
				assertEquals(closed.size(), cells.size());
				final Iterator<StructureFootprint.Column> previous = closed.iterator();
				for (StructureFootprint.Column c : cells) {
					final StructureFootprint.Column other = previous.next();
					assertEquals(other.x, c.x);
					assertEquals(other.z, c.z);
					assertEquals(other.deck(), c.deck());
				}
			}
		}
		assertEquals(StructureSurvey.Failure.NO_PARALLEL, StructureSurvey.plan(graph, START, end, style(Kind.STEEL, Tracks.SECOND_LEFT, Open.CLOSED)).failure);
	}

	@Test
	void diagonalCutsAndHighClearanceAtWorldCoordinates() {
		for (int x : new int[]{0, -12000000, 24000000}) {
			final Position a = new Position(x, -30, x), b = a.offset(64, 0, -64);
			add(a, Angle.NE, b, Angle.SW, -1);
			final StructureSettings s = new StructureSettings(Kind.METRO, Tracks.SINGLE, Bed.SLAB, Open.CLOSED, Pier.NONE, 16, End.ENTRANCE, End.STATION, Clearance.GANTRY);
			final List<StructureSpan> spans = plan(a, b, s);
			for (StructureFootprint.Column cell : StructureFootprint.survey(spans)) {
				final int u = cell.x - x, v = cell.z - x;
				assertTrue(Math.abs(u + v) < 4.5 * Math.sqrt(2) + 1);
				assertTrue(u - v >= 0 && u - v <= 128);
				assertEquals(-31, cell.low);
			}
		}
	}

	@Test
	void diagonalCutMatchesAnIndependentDiamondIntersectionTest() {
		final Position p = new Position(215, -30, -172);
		final Position q = p.offset(29, 0, -29);
		add(p, Angle.NE, q, Angle.SW, -1);
		final List<StructureSpan> run = plan(p, q, style(Kind.METRO, Tracks.SINGLE, Open.CLOSED));
		final Set<Position> result = new HashSet<>();
		for (StructureFootprint.Column column : StructureFootprint.survey(run)) {
			result.add(new Position(column.x, -30, column.z));
			assertEquals(-31, column.low);
			assertTrue(column.high >= -27 && column.high <= -25);
		}
		// (x-z, x+z) maps each unit voxel to a diamond of radius one.
		// Its centre's L1 distance from the rectangle must be strictly
		// less than one. This also covers the two diagonal end faces.
		for (int x = -10; x < 40; x++) for (int z = -40; z < 10; z++) {
			final int along = x-z, across = x+z;
			final double miss = Math.max(0, Math.abs(across)-4.5*Math.sqrt(2)) + Math.max(0, Math.max(-along, along-58));
			assertEquals(miss < 1, result.contains(p.offset(x, 0, z)));
		}
	}

	@Test
	void curvedCatenarySetbacksWidenOnlyTheAffectedVergeAndDoNotMoveTheRails() {
		final Position start = START.offset(0, 0, 60);
		final Position end = START.offset(60, 5, -60);
		add(start, Angle.N, START, Angle.S, 0);
		add(start.offset(6, 0, 0), Angle.N, START.offset(6, 0, 0), Angle.S, 0);
		add(START, Angle.N, end, Angle.W, 105);
		add(START.offset(6, 0, 0), Angle.N, end.offset(0, 0, 6), Angle.W, 105);
		final StructureSettings settings = new StructureSettings(Kind.METRO, Tracks.SECOND_RIGHT, Bed.SLAB, Open.CLOSED, Pier.NONE, 24, End.CONTINUE, End.CONTINUE, Clearance.MASTS);
		final List<StructureSpan> widened = plan(start, end, settings);
		final List<StructureSpan> compact = plan(start, end, style(Kind.METRO, Tracks.SECOND_RIGHT, Open.CLOSED));
		assertEquals(4.5, widened.get(0).frames[0].margin);
		assertEquals(5, widened.get(widened.size()-1).last().margin, 0.001);
		for (int i = 0; i < widened.size(); i++) {
			final StructureSpan span = widened.get(i);
			assertEquals(Clearance.GANTRY, span.settings.clearance);
			for (Frame frame : span.frames) {
				assertEquals(4.5, compact.get(i).at(frame.s).margin);
				assertTrue(frame.centre.distanceTo(compact.get(i).at(frame.s).centre) < 0.016);
			}
		}
	}

	@Test
	void aGradedBridgeSeatsBothParapetsAboveTheBankInEitherDirection() {
		final Position low = new Position(6, -54, 214), high = new Position(6, -47, 278);
		for (int dx : new int[]{0, -6}) add(high.offset(dx, 0, 0), Angle.N, low.offset(dx, 0, 0), Angle.S, 120);
		for (boolean reverse : new boolean[]{false, true}) {
			for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) {
				final StructureSettings settings = style(kind, reverse ? Tracks.SECOND_LEFT : Tracks.SECOND_RIGHT, Open.CLOSED);
				final List<StructureSpan> run = plan(reverse ? high : low, reverse ? low : high, settings);
				int highCells = 0, edges = 0;
				for (StructureFootprint.Column c : StructureFootprint.survey(run)) {
					if (c.z != high.getZ()) continue;
					assertEquals(-49, c.low);
					assertEquals(-48, c.deck());
					assertEquals(16, c.sixteenths());
					if (c.edge()) edges++;
					highCells++;
				}
				assertEquals(15, highCells);
				assertEquals(2, edges);
			}
		}
	}

	@Test
	void crossingAtAnotherHeightKeepsTheRockBetweenBores() {
		final StructureSettings tunnel = style(Kind.METRO, Tracks.SINGLE, Open.CLOSED);
		final StructureSpan bottom = new StructureSpan(tunnel, Arrays.asList(
				new Frame(0, new Vector(0.5, 50, 2.5), 1, 0, 0, 0),
				new Frame(4, new Vector(0.5, 50, -1.5), 1, 0, 0, 0)), 200, -1);
		for (int y : new int[]{55, 64}) {
			final StructureSpan top = new StructureSpan(tunnel, Arrays.asList(
					new Frame(170, new Vector(-1.5, y, 0.5), 0, 1, 0, 0),
					new Frame(174, new Vector(2.5, y, 0.5), 0, 1, 0, 0)), 200, -1);
			int count = 0;
			for (StructureFootprint.Column c : StructureFootprint.survey(Arrays.asList(bottom, top))) {
				if (c.x == 0 && c.z == 0) {
					assertEquals(count == 0 ? 49 : y-1, c.low);
					assertEquals(count == 0 ? 55 : y+5, c.high);
					assertEquals(count == 1 && y == 55, c.overlaps());
					count++;
				}
			}
			assertEquals(2, count);
		}
	}

	@Test
	void onlySurveyEndsFindTheAdjacentOwnersAfterSavingAcrossAChunkBoundary() {
		final Position start = new Position(48, -42, 64), joint = start.offset(0, 0, -2048), station = joint.offset(0, 0, -32);
		for (int offset : new int[]{0, 6}) {
			for (int i = 0; i < 2048; i += 64) {
				add(start.offset(offset, 0, -i), Angle.N, start.offset(offset, 0, -i-64), Angle.S, 222);
			}
			add(joint.offset(offset, 0, 0), Angle.N, station.offset(offset, 0, 0), Angle.S, 172);
		}
		final StructureSettings bore = style(Kind.METRO, Tracks.SECOND_RIGHT, Open.CLOSED);
		final List<StructureSpan> spans = plan(start, joint, bore);
		assertEquals(256, spans.size());
		assertEquals(2, spans.stream().filter(StructureSpan::touchesEnd).count());
		assertEquals(StructureSurvey.Failure.TOO_LONG, StructureSurvey.plan(graph, start, station, bore).failure);
		final StructureSpan end = spans.get(spans.size() - 1);
		final StructureSpan saved = Objects.requireNonNull(StructureSpan.decode(end.anchor, end.encode(), end.foundations));
		final StructureSpan next = plan(joint, station, style(Kind.METRO, Tracks.SECOND_RIGHT, Open.RIGHT)).get(0);
		assertNotEquals(saved.anchor.getZ() >> 4, next.anchor.getZ() >> 4);
		assertTrue(saved.joins(next));
		assertTrue(next.joins(saved));
		assertFalse(spans.get(0).joins(next));
		assertFalse(spans.get(1).joins(next));
		final List<StructureSpan> reversed = plan(station, joint, style(Kind.METRO, Tracks.SECOND_LEFT, Open.LEFT));
		assertTrue(saved.joins(reversed.get(reversed.size() - 1)));
	}

	@Test
	void invalidCodesAndOversizedDataAreRejected() {
		assertNull(StructureSettings.decode(-1));
		assertNull(StructureSettings.decode(0));
		final StructureSettings settings = StructureSettings.DEFAULT;
		assertEquals(settings.encode(), Objects.requireNonNull(StructureSettings.decode(settings.encode())).encode());
		assertNull(StructureSpan.decode(START, new long[100000], new int[0]));
	}
}
