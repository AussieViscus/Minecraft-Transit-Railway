package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.Kind;
import org.mtr.mod.structure.StructureSettings.Pier;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Set;

import static org.mtr.mod.structure.StructureMesh.Material.*;
import static org.mtr.mod.structure.StructureMesh.rectangle;

/** Precast segmental boxes and flared crossheads, or riveted plate
 * girders with intercostal bracing and four-leg lattice trestles. */
final class BridgeModel extends StructureModel {
	static final double BANK_RECESS = 0.064;
	private final boolean steel;

	BridgeModel(StructureSpan span, int detail) {
		super(span, detail);
		steel = settings.kind == Kind.STEEL;
	}

	// Cast the occupied portion of the bank up to just below the track
	// bed. Use only the original solid cells, even on a skewed approach.
	static void bank(StructureMesh mesh, Set<Position> cells) {
		for (Position p : cells) {
			final boolean covered = cells.contains(p.offset(0, 1, 0));
			final double y = p.getY() + (covered ? 1 : 1 - BANK_RECESS);
			final Vector a = new Vector(p.getX(), y, p.getZ()), b = a.add(0, 0, 1);
			final Vector c = b.add(1, 0, 0), d = a.add(1, 0, 0);
			if (!covered) mesh.quad(CONCRETE, a, b, c, d);
			final double drop = p.getY() - y;
			final Vector u = a.add(0, drop, 0), v = b.add(0, drop, 0);
			final Vector w = c.add(0, drop, 0), x = d.add(0, drop, 0);
			if (!cells.contains(p.offset(0, -1, 0))) mesh.quad(FORM, x, w, v, u);
			if (!cells.contains(p.offset(-1, 0, 0))) mesh.quad(FORM, u, v, b, a);
			if (!cells.contains(p.offset(0, 0, 1))) mesh.quad(FORM, v, w, c, b);
			if (!cells.contains(p.offset(1, 0, 0))) mesh.quad(FORM, w, x, d, c);
			if (!cells.contains(p.offset(0, 0, -1))) mesh.quad(FORM, x, u, a, d);
		}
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
			if (!steel && settings.pier == Pier.CONCRETE) {
				// Each concrete box has its own flared pier head. The two
				// track levels can differ even at a shared survey station.
				int i = 0;
				for (int road : roads) concretePier(f, road, span.foundations[i++]);
				return;
			}
			// Keep the whole crosshead level. Interpolating the height of
			// the two outer corners across the beam leaves a gap over one
			// column when the inside and outside tracks rise differently.
			final Frame cap = f.rise == 0 ? f : new Frame(f.s, f.centre.add(0, -Math.abs(f.rise)/2, 0), f.nx, f.nz, f.half, 0, f.margin, f.stagger);
			bearings(f, cap);
			if (settings.pier == Pier.STEEL) trestle(cap);
			else crosshead(cap);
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

	private void bearings(Frame f, Frame cap) {
		// A full-width seat for each box or pair of flanges. Its base
		// overlaps the level cap. Both ends of its upper face run into
		// the sloping girder, even at the most distant detail level.
		for (int road : roads) {
			final double centre = f.half * road;
			final double lift = f.point(centre, 0).y - cap.centre.y;
			mesh.loft(settings.pier == Pier.STEEL ? STEEL : CONCRETE,
					seatEnd(f, cap, road, lift, -1), seatEnd(f, cap, road, lift, 1), true, true);
			if (detail > 0) for (int side : sides) {
				final double x = centre + side*1.17;
				mesh.box(BEARING, cap, x, -2.006, 0, 0.72, 0.092, 0.79);
				mesh.box(PLATE, cap, x, -2.036, 0, 0.81, 0.055, 0.913);
			}
		}
	}

	private double grade(Frame f, int road, int side) {
		final int adjacent = span.support + side;
		// A support right at a span boundary has just one local tangent.
		final Frame other = span.frames[adjacent < 0 || adjacent >= span.frames.length ? span.support - side : adjacent];
		final Vector a = f.point(f.half*road, 0), b = other.point(other.half*road, 0);
		final double run = (b.x-a.x)*f.nz - (b.z-a.z)*f.nx;
		return Math.abs(run) < 1E-7 ? 0 : Math.max(-1, Math.min(1, (b.y-a.y)/run));
	}

	private Vector[] seatEnd(Frame f, Frame cap, int road, double lift, int side) {
		final double along = side * 0.95;
		final double top = Math.max(-1.99, lift + along*grade(f, road, side) - (steel ? 1.82 : 1.74));
		return rectangle(cap, f.half*road, (top-2.08)/2, steel ? 2.88 : 2.97, top+2.08, along);
	}

	private void concretePier(Frame f, int road, int foundation) {
		final Frame axis = new Frame(f.s, f.point(road*f.half, 0), f.nx, f.nz, 0, 0);
		final double ground = foundation - axis.centre.y;
		final double back = grade(f, road, -1), front = grade(f, road, 1);
		final double neck = Math.min(-2.14 - Math.max(0, Math.max(back, -front))*1.5, Math.max(-4.22, ground));
		Vector[] ring = pierRing(axis, neck, 1.097, 0.93, 0.19, 0, 0);
		Vector[] shaft = ring;
		for (double y = neck; y > ground + 1E-7;) {
			y = Math.max(ground, y - (detail == 0 ? 12 : 3.5));
			final Vector[] lower = pierRing(axis, y, 1.097, 0.93, 0.19, 0, 0);
			join(CONCRETE, lower, shaft);
			shaft = lower;
		}
		cap(CONCRETE, shaft, false);
		// Ease into the flare from the straight shaft. The last section
		// rolls in slightly at the edge, leaving a small bearing recess.
		final int steps = detail == 0 ? 2 : 4;
		for (int j = 1; j <= steps; j++) {
			final double t = (double) j / steps;
			final double flare = t*t*(2-t);
			final Vector[] upper = pierRing(axis, neck + (-1.986-neck)*t, 1.097 + 0.535*flare,
					0.93 + 0.54*flare, 0.19 + 0.14*flare, back*t, front*t);
			join(TAPER, ring, upper);
			ring = upper;
		}
		final Vector[] crown = pierRing(axis, -1.893, 1.581, 1.413, 0.31, back, front);
		join(TAPER, ring, crown);
		cap(TAPER, crown, true);
		// The bearing is inset on every face. Its ends overlap both the
		// head and the box, leaving only a thin line visible at the joint.
		final Vector[] base = pierRing(axis, -1.953, 1.405, 1.255, 0.17, back, front);
		final Vector[] top = pierRing(axis, -1.724, 1.405, 1.255, 0.17, back, front);
		join(BEARING, base, top);
		cap(BEARING, base, false);
		cap(BEARING, top, true);
		if (ground < -4.7) {
			mesh.box(FOOTING, axis, 0, ground + 0.22, 0, 2.75, 0.53, 2.5);
			mesh.box(FORM, axis, 0, ground + 0.526, 0, 2.51, 0.13, 2.23);
		}
	}

	private static Vector[] pierRing(Frame axis, double y, double w, double d, double bevel, double back, double front) {
		final double u = w-bevel, v = d-bevel;
		return new Vector[]{
				axis.local(-u, y-d*back, -d), axis.local(u, y-d*back, -d),
				axis.local(w, y-v*back, -v), axis.local(w, y+v*front, v),
				axis.local(u, y+d*front, d), axis.local(-u, y+d*front, d),
				axis.local(-w, y+v*front, v), axis.local(-w, y-v*back, -v)
		};
	}

	private void join(StructureMesh.Material m, Vector[] lower, Vector[] upper) {
		for (int i = 0; i < 8; i++) {
			final int j = (i+1)%8;
			mesh.quad(m, lower[i], lower[j], upper[j], upper[i]);
		}
	}

	private void cap(StructureMesh.Material m, Vector[] p, boolean top) {
		mesh.strip(m, p[0], p[1], p[2], p[7], !top);
		mesh.strip(m, p[7], p[2], p[3], p[6], !top);
		mesh.strip(m, p[6], p[3], p[4], p[5], !top);
	}

	private void crosshead(Frame f) {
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
			while (top > ground + 1E-7) {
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
