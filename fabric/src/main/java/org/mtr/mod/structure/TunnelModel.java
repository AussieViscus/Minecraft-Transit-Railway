package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureMesh.Material;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import static org.mtr.mod.structure.StructureMesh.Material.*;
import static org.mtr.mod.structure.StructureSpan.ARC;
import static org.mtr.mod.structure.StructureSpan.LINING;

/** Running bores, cut-and-cover entrances and square station throats.
 * All interior fittings are inside the volume used for excavation. */
final class TunnelModel extends StructureModel {
	private static final double CONTACT = OverheadSupport.CONTACT;
	private static final double MESSENGER = CONTACT + 0.155;
	private final boolean metro, compact;
	private final Material lining;
	private final double crown, soffit;

	TunnelModel(StructureSpan span, int detail) {
		super(span, detail);
		metro = settings.kind == Kind.METRO;
		compact = settings.clearance == Clearance.BORE;
		lining = metro ? METRO : LOOP;
		crown = span.crown();
		soffit = span.soffit();
	}

	@Override
	void light() {
		if (settings.open != Open.CLOSED) return;
		// Slight falls in brightness between fittings, strongest in the old
		// bore. Keep the portal in daylight and station openings unshaded.
		final double d = (a.s + b.s) / 2;
		final double dip = (1 - Math.cos((d - 1.45) * Math.PI / 3)) * (metro ? 0.064 : 0.094);
		final double end = Math.min(settings.start == End.CONTINUE ? 8 : d, settings.end == End.CONTINUE ? 8 : span.length - d);
		mesh.shade(1 - Math.min(1, end / 7) * (dip + 0.044));
	}

	@Override
	void section() {
		if (settings.pair()) {
			final int panels = a.roofPanels(b);
			for (int i = 0; i < panels; i++) {
				mesh.strip(FORM, a.roofEdge(i, panels, crown), a.roofEdge(i+1, panels, crown),
						b.roofEdge(i+1, panels, crown), b.roofEdge(i, panels, crown), false);
				mesh.strip(lining, a.roofEdge(i, panels, soffit), a.roofEdge(i+1, panels, soffit),
						b.roofEdge(i+1, panels, soffit), b.roofEdge(i, panels, soffit), true);
				if (start) centreCap(a, i, panels, false);
				if (end) centreCap(b, i, panels, true);
			}
			band(metro ? CONCRETE : RIB, 0, 0, soffit-0.14, 0.8, 0.3);
		}
		for (int side : sides) {
			for (int j = 0; j < ARC; j++) {
				final Vector p = span.roof(a, side, j, false), q = span.roof(a, side, j+1, false);
				final Vector r = span.roof(b, side, j+1, false), s = span.roof(b, side, j, false);
				final Vector u = span.roof(a, side, j, true), v = span.roof(a, side, j+1, true);
				final Vector w = span.roof(b, side, j+1, true), x = span.roof(b, side, j, true);
				mesh.strip(FORM, p, q, r, s, side < 0);
				mesh.strip(lining, u, v, w, x, side > 0);
				if (start) mesh.strip(FORM, p, q, v, u, side > 0);
				if (end) mesh.strip(FORM, s, r, w, x, side < 0);
			}
			if (settings.open(side)) {
				final Vector p = span.roof(a, side, ARC, false), q = span.roof(a, side, ARC, true);
				final Vector r = span.roof(b, side, ARC, true), s = span.roof(b, side, ARC, false);
				mesh.strip(KERB, p, q, r, s, side < 0);
				edge(metro ? BLUE : BAND, side, 0.2, soffit-0.03, 0.382, 0.118);
				continue;
			}
			wall(side);
			services(side);
		}
		if (compact) {
			for (int road : roads) {
				final double x = a.half*road, y = b.half*road;
				if (metro) {
					band(ZINC, x, y, CONTACT+0.116, 0.124, 0.137);
					band(CLAMP, x, y, CONTACT+0.18, 0.17, 0.029);
				} else band(CABLE, x, y, MESSENGER, 0.034, 0.034);
				band(RAIL, x, y, CONTACT+0.021, 0.042, 0.042);
			}
		}
	}

	private void centreCap(Frame f, int i, int panels, boolean exit) {
		mesh.strip(FORM, f.roofEdge(i, panels, crown), f.roofEdge(i+1, panels, crown),
				f.roofEdge(i+1, panels, soffit), f.roofEdge(i, panels, soffit), !exit);
	}

	private void wall(int side) {
		final double x = a.width()*side, y = b.width()*side;
		final double u = x-side*LINING, v = y-side*LINING;
		final Vector p = span.roof(a, side, ARC, false), q = span.roof(a, side, ARC, true);
		final Vector r = span.roof(b, side, ARC, true), s = span.roof(b, side, ARC, false);
		mesh.strip(FORM, p, a.point(x, -0.05), b.point(y, -0.05), s, side < 0);
		mesh.strip(metro ? WALL : SOOT, a.point(u, 1.15), a.point(u, -0.05), b.point(v, -0.05), b.point(v, 1.15), side > 0);
		final int courses = compact ? 1 : 3;
		Vector left = a.point(u, 1.15), right = b.point(v, 1.15);
		for (int i = 1; i <= courses; i++) {
			final Vector l = a.point(u, 1.15 + (q.y - a.point(u, 1.15).y)*i/courses);
			final Vector h = b.point(v, 1.15 + (r.y - b.point(v, 1.15).y)*i/courses);
			mesh.strip(lining, l, left, right, h, side > 0);
			left = l;
			right = h;
		}
		if (start) mesh.strip(FORM, q, p, a.point(x, -0.05), a.point(u, -0.05), side > 0);
		if (end) mesh.strip(FORM, r, s, b.point(y, -0.05), b.point(v, -0.05), side < 0);
	}

	private void services(int side) {
		final boolean walkway = side == (metro ? -1 : 1);
		if (compact) {
			// Inclined invert up to the cable trough. The running rails and
			// the walkable side both remain level across the cross-section.
			final double inset = walkway ? 0.89 : 0.61;
			final double high = walkway ? 0.38 : 0.63;
			final Vector p = a.point(side*(a.width()-1.871), -0.011);
			final Vector q = a.point(side*(a.width()-inset), high);
			final Vector r = b.point(side*(b.width()-inset), high);
			final Vector s = b.point(side*(b.width()-1.871), -0.011);
			final Material finish = metro ? WALL : LOOP;
			mesh.strip(finish, p, q, r, s, side < 0);
			if (start) mesh.strip(finish, p, q, a.point(side*(a.width()-inset), -0.02), p, side > 0);
			if (end) mesh.strip(finish, s, r, b.point(side*(b.width()-inset), -0.02), s, side < 0);
			if (detail > 0 && !walkway) edge(metro ? RED : CABLE, side, 0.981, 0.502, 0.077, 0.069);
			// High-level ladder tray follows the shoulder through the box
			// transition, including the service runs above each luminaire.
			final Vector u = shoulder(a, side), v = shoulder(b, side);
			mesh.bar(metro ? TRAY : DARK, u, v, 0.285, 0.13);
			if (detail > 0) mesh.rod(CONDUIT, u.add(0, -0.09, 0), v.add(0, -0.09, 0), 0.077);
		}
		if (compact && walkway) {
			edge(SHADOW, side, 1.13, 0.45, 1.344, 0.24);
			edge(TREAD, side, 1.13, 0.595, 1.371, 0.06);
			edge(ZINC, side, 1.811, 0.534, 0.047, 0.19);
			edge(metro ? MARK : KERB, side, 1.757, 0.63, 0.079, 0.012);
		}
		if (!walkway || !compact) {
			edge(metro ? CHANNEL : SOOT, side, 0.60, 0.32, 0.45, 0.65);
			edge(TRAY, side, 0.58, 0.815, 0.39, 0.163);
			edge(TRAY, side, 0.58, 1.118, 0.39, 0.163);
			if (detail > 0) {
				for (int i = 0; i < 3; i++) edge(i == 0 && metro ? RED : CABLE, side, 0.77, (compact ? 0.583 : 0.246)+0.093*i, 0.077, 0.076);
				edge(TRAY, side, 0.58, 1.413, 0.39, 0.167);
			}
		}
		edge(metro ? PIPE : DARK, side, 0.589, walkway ? 1.516 : 1.89, 0.139, 0.139);
		edge(metro ? ZINC : TRUSS, side, 0.647, walkway ? 1.741 : 2.087, 0.055, 0.057);
		if (detail > 0) {
			edge(metro ? TRAY : DARK, side, 0.592, 2.84, 0.328, 0.154);
			edge(metro && !walkway ? FIRE : CONDUIT, side, 0.542, 2.654, 0.098, 0.098);
		}
	}

	@Override
	void fittings() {
		if (detail == 2) atIntervals(2, 0.8, this::brackets);
		if (!metro && detail > 0) atIntervals(4, 0.6, this::rib);
		atIntervals(6, 1.45, this::lamp);
		if (compact) atIntervals(6, 1.01, this::hanger);
		if (detail > 0) atIntervals(18, 5.4, f -> {
			final int side = metro ? -1 : 1;
			if (settings.open(side)) return;
			final double x = side * (f.width()-0.505);
			mesh.box(LAMP_CASE, f, x, 2.364, 0, 0.19, 0.416, 0.921);
			final double board = x-side*0.101;
			mesh.quad(EXIT, f.local(board, 2.193, side*0.412), f.local(board, 2.193, -side*0.412),
					f.local(board, 2.535, -side*0.412), f.local(board, 2.535, side*0.412));
			mesh.box(metro ? RED : RUST, f, x, 1.12, 0, 0.23, 0.53, 0.43);
		});
		if (span.frames[0].s == 0) {
			DeckApron.tunnel(mesh, span.frames[0], false, settings.start);
			if (settings.start != End.CONTINUE) finish(false, settings.start);
		}
		if (span.last().s == span.length) {
			DeckApron.tunnel(mesh, span.last(), true, settings.end);
			if (settings.end != End.CONTINUE) finish(true, settings.end);
		}
	}

	private Vector shoulder(Frame f, int side) {
		return span.roof(f, side, 4, true).add(-side*0.097*f.nx, -0.158, -side*0.097*f.nz);
	}

	private void brackets(Frame f) {
		for (int side : sides) {
			if (settings.open(side)) continue;
			if (compact) {
				final Vector tray = shoulder(f, side);
				mesh.rod(ZINC, span.roof(f, side, 4, true), tray.add(0, -0.125, 0), 0.057);
				mesh.box(PLATE, f, side*(f.width()-LINING)*0.866-0.107*side, tray.y-f.centre.y-0.107, 0, 0.388, 0.075, 0.099);
			}
			final double x = side*(f.width()-0.44);
			mesh.box(CLAMP, f, x, 1.78, 0, 0.107, 2.45, 0.089);
			for (double h : new double[]{0.701, 1.013, 1.301, 1.88, 2.745}) {
				mesh.box(metro ? ZINC : TRUSS, f, x-side*0.145, h, 0, 0.38, 0.064, 0.072);
			}
			if (compact && side == (metro ? -1 : 1)) {
				mesh.rod(TRUSS, f.point(x, 0.034), f.point(x-side*1.1, 0.357), 0.109);
			}
		}
	}

	private void rib(Frame f) {
		for (int side : sides) {
			for (int i = 0; i < ARC; i++) {
				mesh.rod(RIB, span.roof(f, side, i, true), span.roof(f, side, i+1, true), 0.096);
			}
			if (!settings.open(side)) {
				mesh.rod(RIB, span.roof(f, side, ARC, true), f.point(side*(f.width()-LINING), 0.61), 0.096);
			}
		}
	}

	private void lamp(Frame f) {
		for (int side : sides) {
			if (settings.open(side)) continue;
			final double x = side * (compact ? (f.width()-LINING)*0.866 - 0.203 : f.width()-0.735);
			final double y = compact ? shoulder(f, side).y - f.point(x, 0).y - 0.193 : 4.114;
			mesh.box(LAMP_CASE, f, x+side*0.11, y, 0, 0.49, 0.21, 1.285);
			mesh.box(metro ? LIGHT : AMBER, f, x-side*0.15, y-0.032, 0, 0.177, 0.133, 1.15);
			if (detail == 2) {
				for (int sign : sides) mesh.box(ZINC, f, x-side*0.143, y-0.032, sign*0.49, 0.19, 0.144, 0.037);
			}
		}
	}

	private void hanger(Frame f) {
		for (int road : roads) {
			final double x = road*f.half;
			final double low = metro ? CONTACT + 0.185 : MESSENGER;
			final double base = low + 0.032, top = soffit - 0.036;
			mesh.box(PLATE, f, x, soffit-0.009, 0, 0.426, 0.062, 0.19);
			mesh.box(TRUSS, f, x, (top+base)/2, 0, 0.067, top-base, 0.07);
			if (!metro) mesh.box(RAIL, f, x, CONTACT+0.094, 0, 0.028, 0.13, 0.028);
			mesh.box(CLAMP, f, x, low+0.012, 0, 0.243, 0.06, 0.13);
			if (detail > 0) {
				for (int i = 1; i <= 2; i++) mesh.box(DARK, f, x, base+(top-base)*i/3, 0, 0.125, 0.018, 0.129);
				for (int side : sides) mesh.rod(ZINC, f.point(x+0.16*side, top), f.point(x, base+0.024), 0.028);
			}
		}
	}

	// Match the break in the roof at the shoulders so each track's
	// entrance sign sits on the face even when the two ends are offset.
	private void headwall(Material material, Frame f, double y, double z, double width, double height, double depth) {
		if (f.stagger == 0) {
			mesh.box(material, f, 0, y, z, width, height, depth);
		} else {
			mesh.box(material, f, 0, y, z, 2*f.gap(), height, depth);
			for (int side : sides) {
				mesh.box(material, f, side*(width/2+f.gap())/2, y, z, width/2-f.gap(), height, depth);
			}
		}
	}

	/** A portal includes the reinforced headwall and the first length of
	 * box tunnel. A station throat ends in a recessed, banded soffit. */
	private void finish(boolean exit, End type) {
		final int sign = exit ? -1 : 1;
		final boolean portal = type == End.ENTRANCE;
		final double d = Math.min(portal ? 0.64 : 0.38, span.length/3);
		final Frame f = span.at(exit ? span.length - d/2 : d/2);
		final double height = compact ? crown - soffit : portal ? 0.937 : 0.617;
		final double width = 2*f.width()-0.012;
		final Material face = portal ? (metro ? HOOD : WEATHER) : (metro ? COPING : FORM);
		headwall(face, f, crown-height/2-0.009, 0, width, height, d);
		headwall(metro ? BLUE : BAND, f, crown-height+0.058, -sign*(d/2 + 0.004), width-0.041, 0.117, 0.018);
		headwall(portal ? SHADOW : LAMP_CASE, f, crown-height-(compact ? 0.024 : 0.053), sign*d*0.26, width-0.85, compact ? 0.043 : 0.102, d*0.21);
		for (int side : sides) {
			if (settings.open(side)) continue;
			final double x = side*(f.width() - 0.347);
			mesh.box(face, f, x, (crown-height)/2, 0, 0.682, crown-height, d);
			mesh.box(portal ? STRIPE : metro ? BLUE : BAND, f, x, portal ? 1.42 : 2.15, -sign*(d/2 + 0.004), 0.581, portal ? 1.48 : 0.25, 0.017);
			mesh.box(JOINT, f, x-side*0.338, (crown-height)/2, 0, 0.065, crown-height, d);
		}
		for (int road : roads) {
			final double x = road*f.half;
			if (portal) {
				final double z = -sign*(d/2 + 0.023);
				final double scale = Math.min(1, height / 0.75);
				final double half = 1.14*sign*scale, bottom = crown-0.695*scale, top = crown-0.191*scale;
				mesh.box(LAMP_CASE, f, x, crown-0.443*scale, -sign*(d/2 + 0.007), 2.326*scale, 0.536*scale, 0.023);
				mesh.quad(metro ? METRO_SIGN : LOOP_SIGN, f.local(x-half, bottom, z), f.local(x+half, bottom, z),
						f.local(x+half, top, z), f.local(x-half, top, z));
				for (int side : sides) mesh.box(LAMP_CASE, f, x + 1.72*side, crown-0.536*scale, 0, 0.265, 0.22*scale, d+0.012);
			} else {
				mesh.box(LIGHT, f, x, crown-height-(compact ? 0.027 : 0.058), 0, 2.42, compact ? 0.046 : 0.093, 0.135);
			}
		}
	}
}
