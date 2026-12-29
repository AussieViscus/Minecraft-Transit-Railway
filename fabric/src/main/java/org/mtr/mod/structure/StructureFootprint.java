package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSpan.Frame;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Voxelise the swept cross-section. Clip both triangles of each roof and
 * invert panel against each candidate block in X/Z, interpolating height.
 * A tangent corner or an exact face touch removes nothing. */
public final class StructureFootprint {
	private static final double EPS = 1E-7;
	private final Map<Long, Column> last = new HashMap<>();
	private final List<Column> columns = new ArrayList<>();
	private final Vertex[] a = buffer(), b = buffer();

	public static Collection<Column> survey(List<StructureSpan> spans) {
		final StructureFootprint result = new StructureFootprint();
		for (int i = 0; i < spans.size(); i++) {
			final StructureSpan span = spans.get(i);
			for (int j = 1; j < span.frames.length; j++) {
				result.ring(i, span, span.frames[j - 1], span.frames[j]);
			}
		}
		final double groundEnd = groundEnd(spans);
		for (Column c : result.columns) {
			c.endpoint = c.distance < EPS || c.distance + EPS >= spans.get(c.owner).length;
			if (c.distance < groundEnd) {
				final Frame start = spans.get(0).frames[0];
				final double level = start.point(c.side() * start.half, 0).y;
				if (c.rail >= level - EPS) c.bank = (int) Math.floor(level + EPS) - 1;
			}
		}
		return result.columns;
	}

	// Follow the actual surveyed grade, including an arbitrarily long
	// level lead-in. Once the underside has risen clear of the first bank,
	// a later dip or hill must not turn back into an excavation permit.
	private static double groundEnd(List<StructureSpan> spans) {
		if (spans.isEmpty() || spans.get(0).settings.bridgeStart != StructureSettings.BridgeStart.GROUND) return 0;
		final Frame first = spans.get(0).frames[0];
		for (StructureSpan span : spans) {
			for (Frame frame : span.frames) {
				final double rise = frame.centre.y - first.centre.y;
				final double difference = Math.abs(frame.rise - first.rise) / 2;
				if (rise - difference >= 2 - EPS || rise + difference < -EPS) return frame.s;
			}
		}
		return Double.POSITIVE_INFINITY;
	}

	public static final class Column {
		public final int x, z;
		/** Y range of intersected blocks, inclusive. */
		public int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
		public int owner;
		public double rail, across, width, distance;
		private double roadDistance;
		private boolean endpoint;
		private int bank = Integer.MIN_VALUE;
		private double score = Double.POSITIVE_INFINITY;

		@Nullable private final Column previous;
		private double lastDistance;

		private Column(int x, int z, @Nullable Column previous) {
			this.previous = previous;
			this.x = x;
			this.z = z;
		}

		/** Separate visits to the same X/Z must never excavate the rock
		 * between two levels of a spiral or a grade-separated crossing. */
		public boolean overlaps() {
			for (Column other = previous; other != null; other = other.previous) {
				if (low <= other.high && high >= other.low) return true;
			}
			return false;
		}

		private void include(int index, Frame from, Frame to, double base, double top, boolean bottom) {
			if (bottom) low = Math.min(low, (int) Math.floor(base + EPS));
			else high = Math.max(high, (int) Math.ceil(top - EPS) - 1);
			final double dx = to.centre.x - from.centre.x, dz = to.centre.z - from.centre.z;
			final double t = ((x + 0.5 - from.centre.x) * dx + (z + 0.5 - from.centre.z) * dz) / (dx * dx + dz * dz);
			final Frame f = from.lerp(to, Math.max(0, Math.min(1, t)));
			final double px = x + 0.5 - f.centre.x, pz = z + 0.5 - f.centre.z;
			final double d = px * px + pz * pz;
			if (d >= score) return;
			score = d;
			owner = index;
			across = px * f.nx + pz * f.nz;
			width = f.width();
			roadDistance = Math.abs(Math.abs(across) - f.half);
			distance = f.s;
			rail = f.point(across, 0).y;
		}

		public int side() {
			return across < 0 ? -1 : 1;
		}

		public boolean seatsInBank(int y) {
			return y <= bank && y <= deck();
		}

		public boolean edge() {
			return Math.abs(across) > width - 0.74;
		}

		public int deck() {
			// In the post rows a support can be on the lower, fractional
			// part of the grade while the cell centre is one course higher.
			// At the high bank of a Two Radii grade, even a very small fall
			// can put the cut's lower corner a full block below the node.
			// Seat the end and the parapet at the actual local rail height.
			return roadDistance > 1.9 && !edge() && !endpoint ? low : (int) Math.floor(rail + EPS) - 1;
		}

		public int sixteenths() {
			return Math.min(32, Math.max(16, (int) Math.round((rail - deck()) * 16)));
		}
	}

	private void ring(int index, StructureSpan span, Frame from, Frame to) {
		final boolean tunnel = span.settings.tunnel();
		final double rise = tunnel ? span.crown() : 0;
		// Match both the vertex order AND the diagonal of each rendered
		// quad. On a graded curve the four corners need not be coplanar.
		if (span.settings.pair()) {
			panel(index, from, to, from.point(from.gap(), -1), from.point(-from.gap(), -1),
					to.point(-to.gap(), -1), to.point(to.gap(), -1), true);
			panel(index, from, to, from.point(-from.half, rise), from.point(from.half, rise),
					to.point(to.half, rise), to.point(-to.half, rise), false);
		}
		for (int side = -1; side <= 1; side += 2) {
			panel(index, from, to, from.point(side < 0 ? -from.gap() : from.width(), -1),
					from.point(side < 0 ? -from.width() : from.gap(), -1), to.point(side < 0 ? -to.width() : to.gap(), -1),
					to.point(side < 0 ? -to.gap() : to.width(), -1), true);
			Vector p = from.point(side * from.half, rise), q = to.point(side * to.half, rise);
			for (int arc = 1; arc <= (tunnel ? StructureSpan.ARC : 1); arc++) {
				final Vector r = tunnel ? span.roof(from, side, arc, false) : from.point(side * from.width(), 0);
				final Vector s = tunnel ? span.roof(to, side, arc, false) : to.point(side * to.width(), 0);
				if (side < 0) panel(index, from, to, r, p, q, s, false);
				else panel(index, from, to, p, r, s, q, false);
				p = r;
				q = s;
			}
		}
	}

	private void panel(int index, Frame from, Frame to, Vector p, Vector q, Vector r, Vector s, boolean bottom) {
		final Vertex v1 = new Vertex(p), v2 = new Vertex(q), v3 = new Vertex(r), v4 = new Vertex(s);
		triangle(index, from, to, v1, v2, v3, bottom);
		triangle(index, from, to, v1, v3, v4, bottom);
	}

	private void triangle(int index, Frame from, Frame to, Vertex p, Vertex q, Vertex r, boolean bottom) {
		final int x1 = (int) Math.floor(Math.min(p.x, Math.min(q.x, r.x)) + EPS);
		final int x2 = (int) Math.ceil(Math.max(p.x, Math.max(q.x, r.x)) - EPS);
		final int z1 = (int) Math.floor(Math.min(p.z, Math.min(q.z, r.z)) + EPS);
		final int z2 = (int) Math.ceil(Math.max(p.z, Math.max(q.z, r.z)) - EPS);
		for (int x = x1; x < x2; x++) {
			for (int z = z1; z < z2; z++) {
				a[0].copy(p);
				a[1].copy(q);
				a[2].copy(r);
				int n = clip(a, b, 3, true, x, 1);
				n = clip(b, a, n, true, x + 1, -1);
				n = clip(a, b, n, false, z, 1);
				n = clip(b, a, n, false, z + 1, -1);
				if (n < 3) continue;
				double area = 0, min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
				for (int j = 0; j < n; j++) {
					final Vertex v = a[j], w = a[(j + 1) % n];
					// Translate before taking the determinant near the world border.
					area += (v.x - x) * (w.z - z) - (v.z - z) * (w.x - x);
					min = Math.min(min, v.y);
					max = Math.max(max, v.y);
				}
				if (Math.abs(area) <= 1E-10) continue;
				final long key = ((long) x << 32) | (z & 0xFFFFFFFFL);
				Column column = last.get(key);
				if (column == null || from.s - column.lastDistance > 4) {
					column = new Column(x, z, column);
					last.put(key, column);
					columns.add(column);
				}
				column.lastDistance = to.s;
				column.include(index, from, to, min, max, bottom);
			}
		}
	}

	private static int clip(Vertex[] input, Vertex[] output, int count, boolean x, double boundary, int sign) {
		if (count == 0) return 0;
		Vertex previous = input[count - 1];
		double d = ((x ? previous.x : previous.z) - boundary) * sign;
		int n = 0;
		for (int i = 0; i < count; i++) {
			final Vertex current = input[i];
			final double e = ((x ? current.x : current.z) - boundary) * sign;
			if (d < 0 && e > 0 || d > 0 && e < 0) output[n++].lerp(previous, current, d / (d - e));
			if (e >= 0) output[n++].copy(current);
			previous = current;
			d = e;
		}
		return n;
	}

	private static Vertex[] buffer() {
		final Vertex[] result = new Vertex[8];
		for (int i = 0; i < result.length; i++) result[i] = new Vertex();
		return result;
	}

	private static final class Vertex {
		double x, z, y;

		Vertex() {
		}

		Vertex(Vector v) {
			x = v.x;
			z = v.z;
			y = v.y;
		}

		void copy(Vertex v) {
			x = v.x;
			z = v.z;
			y = v.y;
		}

		void lerp(Vertex v, Vertex w, double t) {
			x = v.x + t * (w.x - v.x);
			z = v.z + t * (w.z - v.z);
			y = v.y + t * (w.y - v.y);
		}
	}
}
