package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.Kind;
import org.mtr.mod.structure.StructureSettings.Pier;
import org.mtr.mod.structure.StructureSpan.Frame;

import static org.mtr.mod.structure.StructureMesh.Material.*;
import static org.mtr.mod.structure.StructureMesh.rectangle;

/** Precast segmental boxes and flared crossheads, or riveted plate
 * girders with intercostal bracing and four-leg lattice trestles. */
final class BridgeModel extends StructureModel {
	private final boolean steel;

	BridgeModel(StructureSpan span, int detail) {
		super(span, detail);
		steel = settings.kind == Kind.STEEL;
	}

	@Override
	void section() {
		for (int road : roads) {
			final double x = road*a.half, y = road*b.half;
			if (steel) {
				for (int side : sides) {
					final double one = x + side * 1.17, two = y + side * 1.17;
					band(WEB, one, two, -1.13, 0.15, 1.37);
					band(STEEL, one, two, -0.49, 0.52, 0.125);
					band(STEEL, one, two, -1.82, 0.49, 0.135);
				}
			} else {
				mesh.loft(BOX, girder(a, x), girder(b, y), start, end);
				if (detail > 0) {
					band(JOINT, x, y, -1.837, 2.78, 0.07);
					for (int side : sides) band(FORM, x + side*2.12, y + side*2.12, -0.50, 0.89, 0.16);
				}
			}
		}
		for (int side : sides) {
			// Even at a station, keep the outside fascia below the platform.
			edge(steel ? STEEL : KERB, side, 0.08, -0.25, 0.18, 0.48);
			if (settings.open(side)) continue;
			edge(steel ? WEB : FORM, side, 0.194, 0.10, 0.39, 0.26);
			edge(steel ? STEEL : COPING, side, 0.194, 0.24, 0.405, 0.07);
			edge(TREAD, side, 0.95, 0.007, 0.98, 0.024);
			edge(ZINC, side, 0.201, 1.365, 0.069, 0.068);
			edge(ZINC, side, 0.201, 0.779, 0.045, 0.05);
			if (detail > 0) {
				edge(RAIL, side, 0.201, 0.49, 0.038, 0.04);
				edge(RAIL, side, 0.201, 1.08, 0.038, 0.04);
				edge(JOINT, side, 0.021, -0.104, 0.095, 0.053);
			}
		}
	}

	private static Vector[] girder(Frame f, double x) {
		final double top = Math.min(2.57, f.half == 0 ? 2.57 : f.half - 0.08);
		return new Vector[]{f.point(x-top, -0.42), f.point(x+top, -0.42), f.point(x+1.48, -1.84), f.point(x-1.48, -1.84)};
	}

	@Override
	void fittings() {
		if (steel) {
			atIntervals(detail > 0 ? 2 : 4, 0.5, f -> {
				for (int road : roads) {
					final double x = f.half * road;
					for (int side : sides) {
						mesh.box(STEEL, f, x+side*1.17, -1.14, 0, 0.414, 1.31, 0.087);
						if (detail == 2) mesh.box(BOLTS, f, x+side*1.367, -1.14, 0, 0.033, 1.243, 0.148);
					}
					mesh.box(TRUSS, f, x, -0.62, 0, 2.25, 0.167, 0.17);
					if (detail > 0) {
						for (int side : sides) mesh.rod(TRUSS, f.point(x+side*1.1, -1.70), f.point(x-side*1.1, -0.59), 0.074);
					}
				}
				if (settings.pair()) mesh.box(STEEL, f, 0, -0.71, 0, 2*f.half - 2.26, 0.36, 0.27);
			});
		} else if (detail > 0) {
			atIntervals(3, 0.36, f -> {
				for (int road : roads) {
					final double x = road*f.half;
					for (int side : sides) mesh.bar(SEAM, f.point(x+side*1.49, -1.84), f.point(x+side*2.58, -0.43), 0.024, 0.022);
				}
			});
		}
		atIntervals(detail > 0 ? 1.9 : 3.8, 0.14, this::railPost);
		if (span.last().s == span.length && span.length > 1) railPost(span.at(span.length - 0.12));
		if (span.support >= 0 && span.foundations.length > 0) {
			final Frame f = span.frames[span.support];
			if (settings.pier == Pier.STEEL) trestle(f);
			else crosshead(f);
		}
	}

	private void railPost(Frame f) {
		for (int side : sides) {
			if (settings.open(side)) continue;
			final double x = side * (f.width()-0.201);
			mesh.box(ZINC, f, x, 0.79, 0, 0.068, 1.16, 0.076);
			if (detail == 2) {
				mesh.box(CLAMP, f, x, 0.298, 0, 0.225, 0.052, 0.172);
				mesh.box(BOLTS, f, x, 0.11, 0, 0.41, 0.21, 0.272);
			}
		}
	}

	private void bearings(Frame f) {
		for (int road : roads) {
			for (int side : sides) {
				final double x = f.half*road + side*1.17;
				mesh.box(BEARING, f, x, -1.955, 0, 0.72, 0.234, 0.79);
				if (detail > 0) mesh.box(PLATE, f, x, -2.031, 0, 0.81, 0.081, 0.913);
			}
		}
	}

	private void crosshead(Frame f) {
		bearings(f);
		final double width = 2*f.width() - 1.06;
		mesh.box(FORM, f, 0, -2.233, 0, width, 0.374, 2.35);
		int index = 0;
		for (int road : roads) {
			final double x = f.half*road;
			final double ground = span.foundations[index++] - f.point(x, 0).y;
			final double flare = Math.min(6.25, settings.pair() ? 2*f.half - 0.2 : 6.25);
			final double h = Math.min(1.59, Math.max(0.05, -2.42 - ground));
			final Vector[] front = rectangle(f, x, -2.42-h/2, flare, h, -1.08);
			final Vector[] back = rectangle(f, x, -2.42-h/2, flare, h, 1.08);
			front[2] = f.local(x+1.098, -2.42-h, -0.93);
			front[3] = f.local(x-1.098, -2.42-h, -0.93);
			back[2] = f.local(x+1.098, -2.42-h, 0.93);
			back[3] = f.local(x-1.098, -2.42-h, 0.93);
			mesh.loft(TAPER, front, back, true, true);
			double top = -2.42 - h;
			while (top > ground + 0.01) {
				final double bottom = Math.max(ground, top - 3.5);
				mesh.box(CONCRETE, f, x, (top + bottom)/2, 0, 2.194, top-bottom, 1.86);
				if (detail > 0 && bottom > ground) mesh.box(SEAM, f, x, bottom, 0, 2.20, 0.021, 1.865);
				top = bottom;
			}
			if (ground < -4.7) {
				mesh.box(FOOTING, f, x, ground + 0.22, 0, 2.75, 0.53, 2.5);
				mesh.box(FORM, f, x, ground + 0.526, 0, 2.51, 0.13, 2.23);
			}
		}
	}

	private void trestle(Frame f) {
		bearings(f);
		final double leg = f.half + 1.85;
		for (int sign : sides) {
			mesh.box(STEEL, f, 0, -2.255, sign*1.12, leg*2+0.85, 0.49, 0.40);
			mesh.box(STEEL, f, sign*leg, -2.255, 0, 0.41, 0.48, 2.61);
		}
		for (int road : roads) mesh.box(WEB, f, f.half*road, -2.232, 0, 3.14, 0.37, 1.97);
		final double[] levels = new double[4];
		for (int i = 0; i < 4; i++) {
			final int side = i%2 == 0 ? -1 : 1, along = i < 2 ? -1 : 1;
			final double x = side*leg, z = 1.12*along;
			final double ground = span.foundations[i] - f.point(x, 0).y;
			levels[i] = Math.min(-2.29, ground + 0.36);
			final double height = -2.24 - levels[i];
			mesh.box(TRUSS, f, x, -2.24-height/2, z, 0.28, height, 0.28);
			if (ground < -2.81) {
				mesh.box(FOOTING, f, x, ground+0.16, z, 0.96, 0.45, 0.96);
				mesh.box(RUST, f, x, ground+0.426, z, 0.59, 0.10, 0.59);
			}
		}
		for (int i = 0; i < 4; i++) {
			// Each face has its own last bracing bay on uneven terrain.
			final int j = i ^ (i == 0 || i == 3 ? 1 : 2);
			final double bottom = Math.max(levels[i], levels[j]);
			final int bays = (int) Math.ceil((-2.35-bottom)/4.2);
			final double x1 = i%2 == 0 ? -leg : leg, x2 = j%2 == 0 ? -leg : leg;
			final double z1 = i < 2 ? -1.12 : 1.12, z2 = j < 2 ? -1.12 : 1.12;
			for (int k = 0; k < bays; k++) {
				final double top = -2.35 + (bottom+2.35)*k/bays, low = -2.35 + (bottom+2.35)*(k+1)/bays;
				mesh.rod(TRUSS, f.local(x1, top, z1), f.local(x2, low, z2), 0.117);
				mesh.rod(TRUSS, f.local(x1, low, z1), f.local(x2, top, z2), 0.117);
				mesh.rod(STEEL, f.local(x1, low, z1), f.local(x2, low, z2), 0.125);
				if (detail > 0) mesh.box(BOLTS, f, x1, low, z1, 0.39, 0.422, 0.39);
			}
		}
	}
}
