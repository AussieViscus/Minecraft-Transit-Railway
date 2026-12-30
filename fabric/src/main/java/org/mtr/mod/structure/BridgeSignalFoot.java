package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSpan.Frame;

import static org.mtr.mod.structure.StructureMesh.Material.*;

/** The signal stays vertical at the block centre. Its foot follows the
 * surveyed deck, which can be several tenths of a block to either side. */
public final class BridgeSignalFoot {

	private BridgeSignalFoot() {
	}

	public static void add(StructureMesh mesh, StructureSpan span, double x, double bottom, double z, boolean barePole) {
		final Frame f = span.nearest(x, z);
		final double across = (x - f.centre.x) * f.nx + (z - f.centre.z) * f.nz;
		final int side = across < 0 ? -1 : 1;
		final double edge = Math.abs(across) - f.width();
		final double y = f.point(across, 0).y;
		final double gap = bottom - y;
		final Vector centre = new Vector(x, y, z);
		final Frame foot = new Frame(0, centre, side*f.nx, side*f.nz, 0, 0);

		// A corner of a curved deck can reserve a cell whose centre is
		// entirely in air. Carry the seat back into the fascia, including
		// the along-track displacement at the ends of a sampled section.
		final Vector anchor = f.point(side * Math.min(Math.abs(across), f.width() - 0.22), 0);
		final double dx = x - anchor.x, dz = z - anchor.z;
		final double reach = Math.hypot(dx, dz);
		if (reach > 0.17) {
			final Frame arm = new Frame(0, centre, dx / reach, dz / reach, 0, 0);
			if (edge > 0.05 && gap < -0.08) {
				// A post overhanging an open, climbing deck can start
				// below its top even when placed with an upward click.
				if (barePole) {
					clamp(mesh, arm, reach, gap + 0.093, Math.min(gap + 0.81, Math.max(-0.09, gap + 0.48)));
				} else {
					// Fit a short spigot under the trimmed stem. Keep both
					// arms below the housing and clear of the lenses.
					mesh.rod(ZINC, centre.add(0, gap - 0.35, 0), centre.add(0, gap, 0), 0.25);
					clamp(mesh, arm, reach, gap - 0.29, gap - 0.07);
				}
				return;
			}
			mesh.box(STEEL, arm, (0.25 - reach) / 2, -0.115, 0, reach + 0.25, 0.15, 0.45);
			for (int sign = -1; sign <= 1; sign += 2) {
				mesh.bar(WEB, arm.local(-reach, -0.40, sign*0.158), arm.local(0.12, -0.14, sign*0.158), 0.061, 0.091);
			}
		}

		// Keep the socket level even on a grade. Sink its lower face into
		// the deck or bearer and put the fixing plate above the coping.
		final boolean kerb = !span.settings.open(side) && edge >= -0.59 && edge <= 0.16;
		final double seat = kerb ? 0.315 : 0.077;
		mesh.box(STEEL, foot, 0, (seat - 0.15)/2, 0, 0.365, seat + 0.03, 0.365);
		mesh.box(PLATE, foot, 0, seat - 0.034, 0, 0.51, 0.068, 0.51);
		for (int i = -1; i <= 1; i += 2) {
			for (int j = -1; j <= 1; j += 2) {
				mesh.box(ZINC, foot, i*0.2, seat + 0.014, j*0.2, 0.05, 0.033, 0.05);
			}
		}
		// The baked square stem is aligned with the grid. A slightly wider
		// collar hides its joint without a coplanar face on the signal.
		if (gap > seat + 0.06) {
			mesh.rod(ZINC, centre.add(0, seat, 0), centre.add(0, gap, 0), 0.25);
			mesh.rod(CLAMP, centre.add(0, gap - 0.043, 0), centre.add(0, gap + 0.035, 0), 0.286);
		}
		mesh.rod(CLAMP, centre.add(0, seat - 0.008, 0), centre.add(0, seat + 0.095, 0), 0.318);
	}

	// Two collars braced back to the web, even on steeply graded spans.
	private static void clamp(StructureMesh mesh, Frame arm, double reach, double low, double high) {
		mesh.bar(STEEL, arm.local(-reach, -0.10, 0), arm.local(-0.084, high, 0), 0.23, 0.118);
		mesh.bar(STEEL, arm.local(-reach, -0.365, 0), arm.local(-0.084, low, 0), 0.23, 0.098);
		mesh.bar(WEB, arm.local(-reach, -0.11, 0), arm.local(-0.10, low, 0), 0.098, 0.077);
		for (double height : new double[]{low, high}) {
			mesh.rod(CLAMP, arm.centre.add(0, height - 0.08, 0), arm.centre.add(0, height + 0.08, 0), 0.31);
			mesh.box(BOLTS, arm, 0.145, height, 0, 0.066, 0.096, 0.182);
		}
	}
}
