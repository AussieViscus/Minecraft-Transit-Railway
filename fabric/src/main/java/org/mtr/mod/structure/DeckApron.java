package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.End;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Collections;
import java.util.Set;

import static org.mtr.mod.structure.StructureMesh.Material.CONCRETE;

/** Rails end at block centres. Close just the exposed fraction of each
 * end cell, including the staircase of triangles along a diagonal. */
final class DeckApron {
	private static final double EPS = 1E-7;
	private static final int[] X = {0, 0, 1, 1}, Z = {0, 1, 1, 0};
	private final Frame frame;
	private final int x1, x2, z1, z2;
	private final double sign, recess, fall, depth;
	private final Vector[] cut;
	// A square clipped against two shoulders and the end can have seven vertices.
	private final Vector[] top = new Vector[7], base = new Vector[7];
	private final Vector[] a = new Vector[7], b = new Vector[7];

	private DeckApron(Frame f, boolean exit, double recess, double fall, double depth) {
		frame = f;
		this.recess = recess;
		this.fall = fall;
		this.depth = depth;
		sign = exit ? 1 : -1;
		final Vector left = f.point(-f.width(), 0), right = f.point(f.width(), 0);
		cut = f.stagger == 0 ? new Vector[]{left, right} : new Vector[]{left, f.point(-f.gap(), 0), f.point(f.gap(), 0), right};
		double minX = left.x, maxX = left.x, minZ = left.z, maxZ = left.z;
		for (Vector point : cut) {
			minX = Math.min(minX, point.x);
			maxX = Math.max(maxX, point.x);
			minZ = Math.min(minZ, point.z);
			maxZ = Math.max(maxZ, point.z);
		}
		x1 = (int) Math.floor(minX + EPS);
		x2 = (int) Math.ceil(maxX - EPS);
		z1 = (int) Math.floor(minZ + EPS);
		z2 = (int) Math.ceil(maxZ - EPS);
	}

	static void tunnel(StructureMesh mesh, Frame frame, boolean exit, End end) {
		final boolean joint = end == End.CONTINUE;
		new DeckApron(frame, exit, joint ? 0.064 : 0.003, joint ? 0.25 : 0, 0.999).draw(mesh, Collections.emptySet());
	}

	static void bridge(StructureMesh mesh, Frame frame, boolean exit, Set<Position> bank) {
		// Stay just below a joining track bed and inside the slab soffit.
		// Tunnel portal choices can persist in the tool but never apply here.
		new DeckApron(frame, exit, 0.01, 0.025, StructureModel.BRIDGE_DEPTH - 0.001).draw(mesh, bank);
	}

	private void draw(StructureMesh mesh, Set<Position> bank) {
		for (int x = x1; x < x2; x++) {
			for (int z = z1; z < z2; z++) {
				if (!crosses(x, z)) continue;
				// A ground start may already have a cast seat under this
				// square. Meet its top without duplicating its exposed sides.
				final int y = (int) Math.floor(frame.centre.y + EPS) - 1;
				final boolean seated = !bank.isEmpty() && bank.contains(new Position(x, y, z));
				fill(mesh, x, z, seated ? BridgeModel.BANK_RECESS : depth);
			}
		}
	}

	private double across(Vector v) {
		return frame.across(v.x, v.z);
	}

	private double distance(Vector v) {
		final double value = sign * frame.along(v.x, v.z);
		return Math.abs(value) < EPS ? 0 : value;
	}

	// Test each finite segment of the cut. A tangent face or corner
	// belongs to the next block, not to this construction.
	private boolean crosses(int x, int z) {
		if (x < x1 || x >= x2 || z < z1 || z >= z2) return false;
		for (int i = 1; i < cut.length; i++) {
			final Vector p = cut[i - 1], q = cut[i];
			if (Math.max(p.x, q.x) <= x + EPS || Math.min(p.x, q.x) >= x + 1 - EPS ||
					Math.max(p.z, q.z) <= z + EPS || Math.min(p.z, q.z) >= z + 1 - EPS) continue;
			final double dx = q.z - p.z, dz = p.x - q.x;
			final double centre = (x + 0.5 - p.x) * dx + (z + 0.5 - p.z) * dz;
			if (Math.abs(centre) < (Math.abs(dx) + Math.abs(dz)) * (0.5 - EPS)) return true;
		}
		return false;
	}

	private int clip(Vector[] in, Vector[] out, int count, int side, double edge) {
		if (count == 0) return 0;
		int n = 0;
		Vector p = in[count - 1];
		double d = side == 0 ? distance(p) : side * across(p) - edge;
		for (int i = 0; i < count; i++) {
			final Vector q = in[i];
			final double e = side == 0 ? distance(q) : side * across(q) - edge;
			if (d * e < 0) {
				final double t = d / (d - e);
				out[n++] = p.add(t * (q.x - p.x), 0, t * (q.z - p.z));
			}
			if (e >= 0) out[n++] = q;
			p = q;
			d = e;
		}
		return n;
	}

	private void fill(StructureMesh mesh, int x, int z, double bottom) {
		// The end is straight over each bed. Split the square at the
		// shoulders before clipping it against a staggered median.
		final int limit = frame.stagger == 0 ? 0 : 1;
		for (int part = -limit; part <= limit; part++) {
			for (int i = 0; i < 4; i++) a[i] = new Vector(x + X[i], 0, z + Z[i]);
			final int n;
			if (part != 0) {
				n = clip(b, a, clip(a, b, 4, part, frame.gap()), 0, 0);
				emit(mesh, x, z, bottom, a, n);
			} else {
				final int corners = limit == 0 ? 4 : clip(b, a, clip(a, b, 4, -1, -frame.gap()), 1, -frame.gap());
				n = clip(a, b, corners, 0, 0);
				emit(mesh, x, z, bottom, b, n);
			}
		}
	}

	private void emit(StructureMesh mesh, int x, int z, double bottom, Vector[] vertices, int n) {
		if (n < 3) return;
		for (int i = 0; i < n; i++) {
			final Vector v = vertices[i];
			final double y = frame.point(across(v), 0).y;
			top[i] = new Vector(v.x, y - (recess + fall * distance(v)), v.z);
			base[i] = new Vector(v.x, y - bottom, v.z);
		}
		for (int i = 1; i < n - 1; i += 2) {
			final int k = Math.min(i + 2, n - 1);
			mesh.quad(CONCRETE, top[0], top[i], top[i+1], top[k]);
			mesh.quad(CONCRETE, base[k], base[i+1], base[i], base[0]);
		}
		for (int i = 0; i < n; i++) {
			final int j = (i + 1) % n;
			final Vector p = top[i], q = top[j];
			if (distance(p) == 0 && distance(q) == 0) continue;
			if (p.x == q.x && (p.x == x || p.x == x+1)) {
				if (crosses(x + (p.x == x ? -1 : 1), z)) continue;
			} else if (p.z == q.z && (p.z == z || p.z == z+1)) {
				if (crosses(x, z + (p.z == z ? -1 : 1))) continue;
			} else continue;
			mesh.quad(CONCRETE, base[i], base[j], q, p);
		}
	}
}
