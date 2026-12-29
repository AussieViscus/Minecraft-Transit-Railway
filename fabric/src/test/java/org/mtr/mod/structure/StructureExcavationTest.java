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

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Independent check against the actual rendered shell. The server clips
 * polygons. Here we find candidate voxels by separating axes, then evaluate
 * height at the three kinds of vertex of a triangle/square intersection. */
class StructureExcavationTest {
	private static final double EPS = 1E-7;
	private final Map<Long, Range> shell = new HashMap<>();

	@Test
	void everyCutMatchesTheRenderedShellOnGradedStraightsAndCurves() {
		for (boolean curve : new boolean[]{false, true}) {
			final Position a = new Position(1300062, 61, -1008);
			final Position b = a.offset(curve ? 64 : 0, curve ? 5 : 7, -64);
			final Map<Position, Map<Position, Rail>> graph = new HashMap<>();
			for (int offset : new int[]{0, 6}) {
				final Position from = a.offset(offset, 0, 0);
				final Position to = curve ? b.offset(0, 0, offset) : b.offset(offset, 0, 0);
				final Rail rail = Rail.newRail(from, Angle.N, to, curve ? Angle.W : Angle.S, Rail.Shape.TWO_RADII, curve ? 105 : 120,
						new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
				assertTrue(rail.isValid());
				graph.computeIfAbsent(from, k -> new HashMap<>()).put(to, rail);
				graph.computeIfAbsent(to, k -> new HashMap<>()).put(from, rail);
			}
			for (Kind kind : new Kind[]{Kind.CITY_LOOP, Kind.METRO}) {
				for (Tracks tracks : Tracks.values()) {
					for (boolean reverse : new boolean[]{false, true}) {
						if (tracks == (reverse ? Tracks.SECOND_RIGHT : Tracks.SECOND_LEFT)) continue;
						for (Open open : Open.values()) {
							for (Clearance clearance : Clearance.values()) {
								final StructureSettings settings = new StructureSettings(kind, tracks, Bed.SLAB, open, Pier.NONE, 24, End.ENTRANCE, End.STATION, clearance);
								final StructureSurvey.Plan plan = StructureSurvey.plan(graph, reverse ? b : a, reverse ? a : b, settings);
								assertNull(plan.failure);
								compare(plan, kind + " " + tracks + " " + open + " " + clearance + " curve=" + curve + " reverse=" + reverse);
							}
						}
					}
				}
			}
		}
	}

	private void compare(StructureSurvey.Plan plan, String layout) {
		for (StructureSpan span : plan.spans) {
			StructureModel.build(span, 2).draw(false, (vertices, i, tile, normal, shade) -> {
				if (tile != StructureMesh.Material.FORM.ordinal()) return;
				final Vector[] q = new Vector[4];
				for (int k = 0; k < 4; k++) {
					final int j = i + k * 3;
					q[k] = new Vector(span.anchor.getX() + (double) vertices[j], span.anchor.getY() + (double) vertices[j+1], span.anchor.getZ() + (double) vertices[j+2]);
				}
				triangle(q[0], q[1], q[2]);
				triangle(q[0], q[2], q[3]);
			});
		}
		assertFalse(shell.isEmpty());
		for (StructureFootprint.Column cell : StructureFootprint.survey(plan.spans)) {
			final Range range = shell.remove(key(cell.x, cell.z));
			final String location = layout + " at " + cell.x + ", " + cell.z;
			assertNotNull(range, location);
			assertEquals((int) Math.floor(range.low + EPS), cell.low, location);
			assertEquals((int) Math.ceil(range.high - EPS) - 1, cell.high, location);
		}
		assertTrue(shell.isEmpty(), layout);
	}

	private void triangle(Vector a, Vector b, Vector c) {
		final double dx = b.x-a.x, dz = b.z-a.z, ex = c.x-a.x, ez = c.z-a.z;
		final double area = cross(dx, dz, ex, ez);
		if (Math.abs(area) < EPS) return;
		final Vector[] vertices = {a, b, c};
		final int x0 = (int) Math.floor(Math.min(a.x, Math.min(b.x, c.x)) + EPS);
		final int x1 = (int) Math.ceil(Math.max(a.x, Math.max(b.x, c.x)) - EPS);
		final int z0 = (int) Math.floor(Math.min(a.z, Math.min(b.z, c.z)) + EPS);
		final int z1 = (int) Math.ceil(Math.max(a.z, Math.max(b.z, c.z)) - EPS);
		for (int x = x0; x < x1; x++) {
			for (int z = z0; z < z1; z++) {
				if (separated(vertices, area, x, z)) continue;
				final Range range = shell.computeIfAbsent(key(x, z), k -> new Range());
				// Triangle corners inside the cell, and crossings of grid lines.
				for (int i = 0; i < 3; i++) {
					final Vector p = vertices[i], q = vertices[(i+1)%3];
					if (unit(p.x-x) && unit(p.z-z)) range.add(p.y);
					for (int k = 0; k <= 1; k++) {
						if (q.x != p.x) {
							final double t = (x+k-p.x)/(q.x-p.x);
							if (unit(t) && unit(p.z+t*(q.z-p.z)-z)) range.add(p.y+t*(q.y-p.y));
						}
						if (q.z != p.z) {
							final double t = (z+k-p.z)/(q.z-p.z);
							if (unit(t) && unit(p.x+t*(q.x-p.x)-x)) range.add(p.y+t*(q.y-p.y));
						}
					}
				}
				// Grid corners inside the triangle, using barycentric coordinates.
				for (int j = 0; j <= 1; j++) for (int k = 0; k <= 1; k++) {
					final double u = cross(x+j-a.x, z+k-a.z, ex, ez)/area;
					final double w = cross(dx, dz, x+j-a.x, z+k-a.z)/area;
					if (unit(u) && unit(w) && unit(u+w)) range.add(a.y+u*(b.y-a.y)+w*(c.y-a.y));
				}
			}
		}
	}

	private static boolean separated(Vector[] vertices, double area, int x, int z) {
		for (int i = 0; i < 3; i++) {
			final Vector p = vertices[i], q = vertices[(i+1)%3];
			final double ux = q.x-p.x, uz = q.z-p.z;
			final double bound = 0.5 * (Math.abs(ux) + Math.abs(uz));
			if (Math.signum(area) * cross(ux, uz, x+0.5-p.x, z+0.5-p.z) + bound < 1E-8) return true;
		}
		return false;
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xFFFFFFFFL;
	}

	private static double cross(double x, double z, double a, double b) {
		return x*b-z*a;
	}

	private static boolean unit(double t) {
		return t >= -1E-9 && t <= 1 + 1E-9;
	}

	private static final class Range {
		double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;

		void add(double y) {
			low = Math.min(low, y);
			high = Math.max(high, y);
		}
	}
}
