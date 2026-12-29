package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.End;
import org.mtr.mod.structure.StructureSpan.Frame;

import static org.mtr.mod.structure.StructureMesh.Material.CONCRETE;

/** The rail ends at the centre of a block, but the invert owns the
 * whole block. Close the exposed part of each end cell, including the
 * staircase of triangles along a diagonal. Never extend the excavation. */
final class TunnelApron {
	private static final double EPS = 1E-7;
	private static final int[] X = {0, 0, 1, 1}, Z = {0, 1, 1, 0};
	private final Frame frame;
	private final int x1, x2, z1, z2;
	private final double dx, dz, reach;
	private final Vector[] top = new Vector[5], base = new Vector[5];

	private TunnelApron(Frame f, boolean exit) {
		frame = f;
		final Vector a = f.point(-f.width(), 0), b = f.point(f.width(), 0);
		x1 = (int) Math.floor(Math.min(a.x, b.x) + EPS);
		x2 = (int) Math.ceil(Math.max(a.x, b.x) - EPS);
		z1 = (int) Math.floor(Math.min(a.z, b.z) + EPS);
		z2 = (int) Math.ceil(Math.max(a.z, b.z) - EPS);
		dx = exit ? f.nz : -f.nz;
		dz = exit ? -f.nx : f.nx;
		reach = (Math.abs(dx) + Math.abs(dz)) / 2 - EPS;
	}

	static void build(StructureMesh mesh, Frame frame, boolean exit, End end) {
		final TunnelApron apron = new TunnelApron(frame, exit);
		for (int x = apron.x1; x < apron.x2; x++) {
			for (int z = apron.z1; z < apron.z2; z++) {
				if (apron.crosses(x, z)) apron.fill(mesh, x, z, end);
			}
		}
	}

	private double distance(double x, double z) {
		final double value = (x - frame.centre.x) * dx + (z - frame.centre.z) * dz;
		return Math.abs(value) < EPS ? 0 : value;
	}

	// A tangent face or corner belongs to the next block, not this cut.
	private boolean crosses(int x, int z) {
		return x >= x1 && x < x2 && z >= z1 && z < z2 && Math.abs(distance(x + 0.5, z + 0.5)) < reach;
	}

	private void vertex(int i, double x, double z, double d, End end) {
		final double across = (x - frame.centre.x) * frame.nx + (z - frame.centre.z) * frame.nz;
		final double y = frame.point(across, 0).y;
		// Tuck a continuing joint below the following track bed.
		top[i] = new Vector(x, y - (end == End.CONTINUE ? 0.064 + 0.25 * d : 0.003), z);
		base[i] = new Vector(x, y - 0.999, z);
	}

	private void fill(StructureMesh mesh, int x, int z, End end) {
		// Clip a unit square against the outside of the end plane.
		int n = 0;
		for (int i = 0; i < 4; i++) {
			final int j = (i + 1) % 4;
			final double a = distance(x + X[i], z + Z[i]), b = distance(x + X[j], z + Z[j]);
			if (a >= 0) vertex(n++, x + X[i], z + Z[i], a, end);
			if (a * b < 0) {
				final double t = a / (a - b);
				vertex(n++, x + X[i] + t * (X[j] - X[i]), z + Z[i] + t * (Z[j] - Z[i]), 0, end);
			}
		}
		if (n < 3) return;
		final int k = Math.min(3, n - 1);
		mesh.quad(CONCRETE, top[0], top[1], top[2], top[k]);
		mesh.quad(CONCRETE, base[k], base[2], base[1], base[0]);
		if (n == 5) {
			mesh.quad(CONCRETE, top[0], top[3], top[4], top[4]);
			mesh.quad(CONCRETE, base[4], base[4], base[3], base[0]);
		}
		for (int i = 0; i < n; i++) {
			final int j = (i + 1) % n;
			final Vector a = top[i], b = top[j];
			if (distance(a.x, a.z) == 0 && distance(b.x, b.z) == 0) continue;
			if (a.x == b.x && crosses(x + (a.x == x ? -1 : 1), z)) continue;
			if (a.z == b.z && crosses(x, z + (a.z == z ? -1 : 1))) continue;
			mesh.quad(CONCRETE, base[i], base[j], b, a);
		}
	}
}
