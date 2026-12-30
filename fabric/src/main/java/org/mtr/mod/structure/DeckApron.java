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
	private final double dx, dz, reach;
	private final double recess, fall, depth;
	private final Vector[] top = new Vector[5], base = new Vector[5];

	private DeckApron(Frame f, boolean exit, double recess, double fall, double depth) {
		frame = f;
		this.recess = recess;
		this.fall = fall;
		this.depth = depth;
		final Vector a = f.point(-f.width(), 0), b = f.point(f.width(), 0);
		x1 = (int) Math.floor(Math.min(a.x, b.x) + EPS);
		x2 = (int) Math.ceil(Math.max(a.x, b.x) - EPS);
		z1 = (int) Math.floor(Math.min(a.z, b.z) + EPS);
		z2 = (int) Math.ceil(Math.max(a.z, b.z) - EPS);
		dx = exit ? f.nz : -f.nz;
		dz = exit ? -f.nx : f.nx;
		reach = (Math.abs(dx) + Math.abs(dz)) / 2 - EPS;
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

	private double distance(double x, double z) {
		final double value = (x - frame.centre.x) * dx + (z - frame.centre.z) * dz;
		return Math.abs(value) < EPS ? 0 : value;
	}

	// A tangent face or corner belongs to the next block, not this cut.
	private boolean crosses(int x, int z) {
		return x >= x1 && x < x2 && z >= z1 && z < z2 && Math.abs(distance(x + 0.5, z + 0.5)) < reach;
	}

	private void vertex(int i, double x, double z, double d, double bottom) {
		final double across = (x - frame.centre.x) * frame.nx + (z - frame.centre.z) * frame.nz;
		final double y = frame.point(across, 0).y;
		top[i] = new Vector(x, y - (recess + fall * d), z);
		base[i] = new Vector(x, y - bottom, z);
	}

	private void fill(StructureMesh mesh, int x, int z, double bottom) {
		// Clip a unit square against the outside of the end plane.
		int n = 0;
		for (int i = 0; i < 4; i++) {
			final int j = (i + 1) % 4;
			final double a = distance(x + X[i], z + Z[i]), b = distance(x + X[j], z + Z[j]);
			if (a >= 0) vertex(n++, x + X[i], z + Z[i], a, bottom);
			if (a * b < 0) {
				final double t = a / (a - b);
				vertex(n++, x + X[i] + t * (X[j] - X[i]), z + Z[i] + t * (Z[j] - Z[i]), 0, bottom);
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
