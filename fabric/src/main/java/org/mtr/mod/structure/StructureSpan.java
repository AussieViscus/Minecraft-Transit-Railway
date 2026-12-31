package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureSettings.*;

import javax.annotation.Nullable;
import java.util.List;

/** A short, immutable piece of surveyed track. The renderer and excavator
 * consume the very same rings, including cut-and-cover transitions. */
public final class StructureSpan {
	public static final double HALF_WIDTH = 4.5;
	public static final double LINING = 0.38;
	public static final double BED_HALF_WIDTH = 1.67;
	public static final int ARC = 6;
	public static final int MAX_FRAMES = 65;
	private static final int FIELDS = 9;
	// Existing saves stored the tool word in the low 32 bits. Leave that
	// part readable for older removal tools. The extra flags distinguish
	// the excavation already present in a world from a newly cut bore.
	private static final long COMPACT_SHELL = 1L << 32;
	private static final long GROUND_START = 1L << 33;
	private static final long STAGGERED = 1L << 34;
	private static final double FITTED_CROWN = 6;
	private final boolean legacyBore;

	public final StructureSettings settings;
	public final Position anchor;
	public final Frame[] frames;
	public final double length;
	/** Index in frames of an optional crosshead. */
	public final int support;
	public final int[] foundations;

	public StructureSpan(StructureSettings settings, List<Frame> frames, double length, int support) {
		this(settings, frames.toArray(new Frame[0]), length, support, new int[0], false);
	}

	private StructureSpan(StructureSettings settings, Frame[] frames, double length, int support, int[] foundations, boolean legacyBore) {
		this.settings = settings;
		this.frames = frames;
		this.length = length;
		this.support = support;
		this.foundations = foundations;
		this.legacyBore = legacyBore;
		final Frame mid = at((frames[0].s + last().s) / 2);
		anchor = OverheadSupport.blockAt(mid.point(-mid.half, 0)).offset(0, -1, 0);
	}

	public StructureSpan supported(int[] bottoms) {
		return new StructureSpan(settings, frames, length, support, bottoms, legacyBore);
	}

	/** Two rows of braced steel legs or one concrete column per road. */
	public Vector[] feet() {
		if (support < 0) return new Vector[0];
		final Frame f = frames[support];
		if (settings.pier == Pier.STEEL) {
			final double leg = f.half + 1.85;
			return new Vector[]{f.local(-leg, 0, -1.12), f.local(leg, 0, -1.12), f.local(-leg, 0, 1.12), f.local(leg, 0, 1.12)};
		}
		return settings.pair() ? new Vector[]{f.point(-f.half, 0), f.point(f.half, 0)} : new Vector[]{f.centre};
	}

	public Frame last() {
		return frames[frames.length - 1];
	}

	/** A diagonal projection can narrow the median, but the two level
	 * sleeper beds still need a positive space between their shoulders. */
	public static boolean validSeparation(double width) {
		return width > 2 * BED_HALF_WIDTH + 1E-4 && width <= OverheadSupport.TRACK_CENTRES + 1.25;
	}

	/** Only the two ends of a survey can share excavated cells with
	 * another survey. Interior spans need no additional chunk loads. */
	public boolean touchesEnd() {
		return frames[0].s == 0 || last().s == length;
	}

	public boolean joins(StructureSpan other) {
		if (!touchesEnd() || !other.touchesEnd()) return false;
		for (Frame x : new Frame[]{frames[0], last()}) {
			if (x.s != 0 && x.s != length) continue;
			for (Frame y : new Frame[]{other.frames[0], other.last()}) {
				if (y.s != 0 && y.s != other.length) continue;
				for (int i : new int[]{-1, 1}) for (int j : new int[]{-1, 1}) {
					if (x.point(i * x.half, 0).distanceTo(y.point(j * y.half, 0)) < 0.02) return true;
				}
			}
		}
		return false;
	}

	public Frame at(double distance) {
		for (int i = 1; i < frames.length; i++) {
			final Frame a = frames[i - 1], b = frames[i];
			if (distance <= a.s) return a;
			if (distance < b.s) return a.lerp(b, (distance - a.s) / (b.s - a.s));
		}
		return last();
	}

	/** The cross-section under a fitting, including its own side's
	 * longitudinal offset near a staggered end. */
	public Frame nearest(double x, double z) {
		Frame best = frames[0];
		double score = Double.POSITIVE_INFINITY;
		for (int i = 1; i < frames.length; i++) {
			final Frame f = frames[i - 1].project(frames[i], x, z);
			final double d = Math.abs(f.along(x, z));
			if (d < score) {
				best = f;
				score = d;
			}
		}
		return best;
	}

	public double crown() {
		switch (settings.clearance) {
			case GANTRY: return 13;
			case MASTS: return 10;
			default: return settings.fittedBore() && !legacyBore ? FITTED_CROWN : settings.kind == Kind.CITY_LOOP ? 7 : 8;
		}
	}

	// The contact plane is shared with the open-air overhead. Lower only
	// the lining in older fitted tunnels so the existing cut stays sealed.
	public double soffit() {
		return (settings.fittedBore() ? FITTED_CROWN : crown()) - LINING;
	}

	/** The open side of a platform section has a flat soffit above it.
	 * Other sides retain the radiused tunnel shoulder. */
	public double haunch(Frame frame, int side) {
		return haunch(frame, side, false);
	}

	private double haunch(Frame frame, int side, boolean inside) {
		if (settings.open(side)) return 0;
		double d = Double.MAX_VALUE;
		if (settings.start != End.CONTINUE) d = frame.s;
		if (settings.end != End.CONTINUE) d = Math.min(d, length - frame.s);
		final double u = Math.min(1, Math.max(0, (d - 2) / 4));
		// Maintain the spring line and its service trays at their old levels.
		final double depth = settings.clearance != Clearance.BORE ? 2.15 :
				(inside ? soffit() + LINING : crown()) - (settings.kind == Kind.CITY_LOOP ? 3.45 : 3.65);
		return depth * u * u * (3 - 2 * u);
	}

	/** Index 0 is directly over the rail. ARC is the spring line. */
	public Vector roof(Frame frame, int side, int index, boolean inside) {
		final double angle = index * (Math.PI / 2 / ARC);
		final double r = Math.sin(angle);
		// The older lining has a flatter crown and steeper haunches.
		final double drop = (1 - Math.cos(angle)) * (settings.kind == Kind.CITY_LOOP ? r : 1);
		final double inset = inside ? LINING : 0;
		return frame.point(side * (frame.half + (frame.margin - inset) * r), (inside ? soffit() : crown()) - haunch(frame, side, inside) * drop);
	}

	/** Store doubles relative to the anchor. No dependence on live rail
	 * objects or their lifetime. Keep sub-pixel alignment at large X/Z. */
	public long[] encode() {
		boolean staggered = false;
		for (Frame frame : frames) staggered |= frame.stagger != 0;
		final long[] values = new long[frames.length * (staggered ? FIELDS + 1 : FIELDS) + 3];
		values[0] = (settings.encode() & ~StructureSettings.GROUND_FLAG) |
				(staggered ? STAGGERED : 0) |
				(settings.fittedBore() && !legacyBore ? COMPACT_SHELL : 0) |
				(settings.bridgeStart == BridgeStart.GROUND ? GROUND_START : 0);
		values[1] = support;
		values[2] = Double.doubleToLongBits(length);
		int i = 3;
		for (final Frame f : frames) {
			for (double value : new double[]{f.s, f.centre.x - anchor.getX(), f.centre.y - anchor.getY(), f.centre.z - anchor.getZ(), f.nx, f.nz, f.half, f.rise, f.margin}) {
				values[i++] = Double.doubleToLongBits(value);
			}
			if (staggered) values[i++] = Double.doubleToLongBits(f.stagger);
		}
		return values;
	}

	@Nullable
	public static StructureSpan decode(Position pos, long[] data, int[] foundations) {
		if (data.length < 3 || data[0] >>> 35 != 0) return null;
		final boolean staggered = (data[0] & STAGGERED) != 0;
		final int fields = staggered ? FIELDS + 1 : FIELDS;
		if (data.length < 3 + fields * 2 || data.length > 3 + fields * MAX_FRAMES || (data.length - 3) % fields != 0) return null;
		final StructureSettings settings = StructureSettings.decode((int) data[0] | ((data[0] & GROUND_START) != 0 ? StructureSettings.GROUND_FLAG : 0));
		final double length = Double.longBitsToDouble(data[2]);
		final Frame[] frames = new Frame[(data.length - 3) / fields];
		if (settings == null || !(length > 0 && length <= 2048.01) || data[1] < -1 || data[1] >= frames.length) return null;
		if (foundations.length != 0 && (data[1] < 0 || settings.tunnel() || settings.pier == Pier.NONE ||
				foundations.length != (settings.pier == Pier.STEEL ? 4 : settings.pair() ? 2 : 1))) return null;
		for (int bottom : foundations) if (bottom > pos.getY() || bottom < pos.getY() - 512) return null;
		for (int i = 0; i < frames.length; i++) {
			final double[] v = new double[FIELDS + 1];
			for (int j = 0; j < fields; j++) {
				v[j] = Double.longBitsToDouble(data[i * fields + j + 3]);
				if (!Double.isFinite(v[j])) return null;
			}
			if (v[0] < 0 || v[0] > length + 1E-6 || Math.abs(v[1]) > 10 || Math.abs(v[2]) > 12 || Math.abs(v[3]) > 10 ||
					Math.abs(Math.hypot(v[4], v[5]) - 1) > 0.001 || Math.abs(v[7]) > 0.8 || v[8] < HALF_WIDTH || v[8] > HALF_WIDTH + 2 ||
					(settings.pair() ? !validSeparation(2 * v[6]) || Math.abs(v[9]) > 7.25 : v[6] != 0 || v[7] != 0 || staggered) ||
					i > 0 && v[0] <= frames[i - 1].s) return null;
			frames[i] = new Frame(v[0], new Vector(pos.getX() + v[1], pos.getY() + v[2], pos.getZ() + v[3]), v[4], v[5], v[6], v[7], v[8], v[9]);
		}
		if ((data[0] & COMPACT_SHELL) != 0 && !settings.fittedBore()) return null;
		final StructureSpan span = new StructureSpan(settings, frames, length, (int) data[1], foundations, settings.fittedBore() && (data[0] & COMPACT_SHELL) == 0);
		return pos.equals(span.anchor) && span.last().s - frames[0].s <= 9 ? span : null;
	}

	public static final class Frame {
		public final double s, nx, nz, half, rise, margin, stagger;
		public final Vector centre;

		public Frame(double s, Vector centre, double nx, double nz, double half, double rise) {
			this(s, centre, nx, nz, half, rise, HALF_WIDTH);
		}

		public Frame(double s, Vector centre, double nx, double nz, double half, double rise, double margin) {
			this(s, centre, nx, nz, half, rise, margin, 0);
		}

		public Frame(double s, Vector centre, double nx, double nz, double half, double rise, double margin, double stagger) {
			this.s = s;
			this.margin = margin;
			this.stagger = stagger;
			this.centre = centre;
			this.nx = nx;
			this.nz = nz;
			this.half = half;
			this.rise = rise;
		}

		public double width() {
			return half + margin;
		}

		/** Half-width of the service strip between the two bed shoulders. */
		public double gap() {
			return Math.max(0, half - BED_HALF_WIDTH);
		}

		/** At a staggered tie-in the plan of the roof must turn at the
		 * same shoulders as the floor. Otherwise a corner can have a roof
		 * with no invert (or vice versa) in the excavation. */
		public int roofPanels(Frame next) {
			return stagger == 0 && next.stagger == 0 ? 1 : 3;
		}

		public Vector roofEdge(int edge, int panels, double up) {
			if (edge == 0 || edge == panels) return point(edge == 0 ? -half : half, up);
			final int side = edge == 1 ? -1 : 1;
			return point(side * gap(), up + side * (gap() / half - 1) * rise / 2);
		}

		// Confine the change in level and longitudinal offset to the
		// service strip. A sleeper bed is level over its entire width.
		private double side(double across) {
			return half == 0 ? 0 : Math.max(-1, Math.min(1, across / gap())) / 2;
		}

		public double across(double x, double z) {
			return (x - centre.x) * nx + (z - centre.z) * nz;
		}

		double along(double x, double z) {
			return (x - centre.x) * nz - (z - centre.z) * nx - side(across(x, z)) * stagger;
		}

		Frame project(Frame next, double x, double z) {
			final double start = along(x, z);
			if (start <= 0) return this;
			final double end = next.along(x, z);
			return end >= 0 ? next : lerp(next, start / (start - end));
		}

		public Vector point(double across, double up) {
			final double side = side(across);
			return centre.add(across * nx + side * stagger * nz, side * rise + up, across * nz - side * stagger * nx);
		}

		public Vector local(double across, double up, double along) {
			return point(across, up).add(nz * along, 0, -nx * along);
		}

		public Frame lerp(Frame b, double t) {
			final double x = nx + (b.nx - nx) * t, z = nz + (b.nz - nz) * t;
			final double n = Math.hypot(x, z);
			return new Frame(s + (b.s - s) * t, centre.add((b.centre.x - centre.x) * t, (b.centre.y - centre.y) * t, (b.centre.z - centre.z) * t),
					x / n, z / n, half + (b.half - half) * t, rise + (b.rise - rise) * t, margin + (b.margin - margin) * t,
					stagger + (b.stagger - stagger) * t);
		}
	}
}
