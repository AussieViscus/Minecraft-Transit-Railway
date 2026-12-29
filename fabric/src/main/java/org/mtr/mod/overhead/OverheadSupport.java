package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** A surveyed cross-section. Coordinates are in blocks, at the foot of the
 * structure, with the X axis pointing to the right of the selected track.
 * The actual attachment points retain the fractional rail position. */
public final class OverheadSupport {

	// Uppermost carbon strip in all five powered OBJ meshes in the Metro pack.
	public static final double CONTACT = 5.268263;
	public static final double MESSENGER = CONTACT + 1.30;
	public static final double FEEDER = 6.90;
	public static final double OFFSET = 3;
	public static final double MAX_REACH = 6;
	// Only a portal can span a neighbouring road to reach the next verge.
	public static final double MAX_PORTAL_REACH = MAX_REACH + 2 * OFFSET;
	public static final double TRACK_CENTRES = 2 * OFFSET;
	public static final int BEAM = 9;
	public static final int LEGACY_BEAM = 11;
	static final double MAX_SHIFT = 0.28;
	private static final double MAST_TOP = 7.36;
	public static final int MAX_LINK = 64;
	public static final int MAX_NEIGHBOURS = 8;

	public enum Kind {
		LEFT, RIGHT, CENTRE, GANTRY, REGIONAL;

		public final String id = "vr_overhead_" + name().toLowerCase(Locale.ROOT);

		public boolean isGantry() {
			return this == GANTRY || this == REGIONAL;
		}

		public boolean isWired() {
			return this != REGIONAL;
		}

		/** Two independent contact wires, regardless of the shape of the support. */
		public boolean paired() {
			return this == CENTRE || this == GANTRY;
		}
	}

	public enum Mode {
		SINGLE, OUTSIDE, CENTRE, GANTRY;

		public final String id = name().toLowerCase(Locale.ROOT);
	}

	public final Kind kind;
	public final int beamHeight;
	public final Vector foot;
	/** Unit cross-track vector, looking in the direction chosen by the player. */
	public final double dx, dz;
	public final double spacing, rise;
	/** Actual setback of a single mast or portal leg on a restricted site. */
	public final double reach, farReach;
	/** Signed offsets of the contact clamps along the two arms. */
	public final double shift0, shift1;
	public final Position block;

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise) {
		this(kind, foot, dx, dz, spacing, rise, 0, 0);
	}

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise, double shift0, double shift1) {
		this(kind, foot, dx, dz, spacing, rise, shift0, shift1, BEAM);
	}

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise, double shift0, double shift1, int beamHeight) {
		this(kind, foot, dx, dz, spacing, rise, shift0, shift1, beamHeight, OFFSET);
	}

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise, double shift0, double shift1, int beamHeight, double reach) {
		this(kind, foot, dx, dz, spacing, rise, shift0, shift1, beamHeight, reach, reach);
	}

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise, double shift0, double shift1, int beamHeight, double reach, double farReach) {
		this.kind = kind;
		this.reach = kind == Kind.CENTRE || !kind.isWired() || reach == 0 ? OFFSET : reach;
		this.farReach = kind == Kind.GANTRY && farReach != 0 ? farReach : this.reach;
		this.beamHeight = kind.isGantry() && beamHeight == LEGACY_BEAM ? LEGACY_BEAM : BEAM;
		this.shift0 = shift0;
		this.shift1 = shift1;
		this.foot = foot;
		final double norm = Math.hypot(dx, dz);
		this.dx = dx / norm;
		this.dz = dz / norm;
		this.spacing = spacing;
		this.rise = rise;
		block = blockAt(foot);
	}

	public static OverheadSupport manual(Kind kind, Position position, float playerYaw) {
		final double yaw = Math.round(playerYaw / 22.5) * Math.PI / 8;
		return new OverheadSupport(kind, new Vector(position.getX() + 0.5, position.getY(), position.getZ() + 0.5),
				-Math.cos(yaw), -Math.sin(yaw), TRACK_CENTRES, 0);
	}

	public static Position blockAt(Vector point) {
		return new Position((long) Math.floor(point.x + 1E-7), (long) Math.floor(point.y + 1E-7), (long) Math.floor(point.z + 1E-7));
	}

	public boolean valid() {
		return Double.isFinite(dx) && Double.isFinite(dz) && Double.isFinite(foot.y) &&
				Math.abs(foot.x) < 30000000 && Math.abs(foot.z) < 30000000 &&
				Math.abs(spacing - TRACK_CENTRES) <= 1.25 && Math.abs(rise) <= 0.8 &&
				reach >= OFFSET && reach <= (kind == Kind.GANTRY ? MAX_PORTAL_REACH : MAX_REACH) &&
				farReach >= OFFSET && farReach <= MAX_PORTAL_REACH && Math.abs(shift0) <= MAX_SHIFT && Math.abs(shift1) <= MAX_SHIFT;
	}

	double mastTop() {
		return MAST_TOP + Math.abs(rise) / 2;
	}

	public double width() {
		return spacing + reach + farReach;
	}

	double railMidpoint() {
		return reach + spacing / 2;
	}

	/** A neighbouring single might already use this median foot. */
	public OverheadSupport oppositeSide() {
		return kind.paired() || !kind.isWired() ? this : setback(kind == Kind.LEFT ? Kind.RIGHT : Kind.LEFT, OFFSET);
	}

	/** Move the steel clear without moving the track datum, contact or grade. */
	OverheadSupport setback(Kind type, double distance) {
		if (type == Kind.GANTRY) return portal(distance, distance);
		final double across = type == Kind.RIGHT ? -distance : distance;
		final Vector base = point(centre(0) - across, 0, 0);
		return new OverheadSupport(type, base, dx, dz, spacing, rise, shift0, shift1, beamHeight, distance);
	}

	/** Leave both registrations fixed. Either leg can stand outside
	 * a neighbouring turnout without widening the other side as well. */
	OverheadSupport portal(double left, double right) {
		final Vector base = point(centre(0) - left, 0, 0);
		final Vector outer = point(centre(0) + spacing + right, 0, 0);
		if (blockAt(base).compareTo(blockAt(outer)) > 0) {
			return new OverheadSupport(Kind.GANTRY, outer, -dx, -dz, spacing, -rise, -shift1, -shift0, beamHeight, right, left);
		}
		return new OverheadSupport(Kind.GANTRY, base, dx, dz, spacing, rise, shift0, shift1, beamHeight, left, right);
	}

	public Vector point(double across, double high, double along) {
		return foot.add(dx * across + dz * along, high, dz * across - dx * along);
	}

	public double across(int lane) {
		return centre(lane) + shift(lane);
	}

	public double shift(int lane) {
		return lane == 0 ? shift0 : shift1;
	}

	private double centre(int lane) {
		switch (kind) {
			case CENTRE: return (lane == 0 ? -0.5 : 0.5) * spacing;
			case GANTRY: return reach + lane * spacing;
			case RIGHT: return -reach;
			default: return reach;
		}
	}

	public double level(int lane) {
		return kind.paired() ? (lane == 0 ? -0.5 : 0.5) * rise : 0;
	}

	public double feederOffset(int lane) {
		switch (kind) {
			case CENTRE: return lane == 0 ? -0.63 : 0.63;
			case GANTRY: return lane == 0 ? -0.63 : width() + 0.63;
			case RIGHT: return 0.63;
			default: return -0.63;
		}
	}

	/** Reference point over the rail centre before any bend adjustment. */
	public Vector alignment(int lane) {
		return point(centre(lane), level(lane) + CONTACT, 0);
	}

	public Vector wire(int lane) {
		return point(across(lane), level(lane) + CONTACT, 0);
	}

	/** A VR indicator below the shorter truss can occupy the usual
	 * messenger seat. Swing that seat inboard at this socket only, keeping
	 * the registration clamp directly over the track. */
	public int hangingLanes(long sockets) {
		if (kind != Kind.GANTRY || sockets == 0 || beamHeight != BEAM) return 0;
		int mask = 0;
		for (Position cell : beamCells()) {
			if ((sockets & 1) != 0) {
				final double x = (cell.getX() + 0.5 - foot.x) * dx + (cell.getZ() + 0.5 - foot.z) * dz;
				for (int lane = 0; lane < 2; lane++) {
					if (Math.abs(x - across(lane)) < 0.95) mask |= 1 << lane;
				}
			}
			sockets >>>= 1;
			if (sockets == 0) break;
		}
		return mask;
	}

	double messengerOffset(int lane, int hanging) {
		if ((hanging & (1 << lane)) == 0) return 0;
		final double arm = railMidpoint() - across(lane);
		return Math.copySign(Math.min(1.28, Math.abs(arm) * 0.52), arm);
	}

	public Vector feeder(int lane) {
		return point(feederOffset(lane), FEEDER, 0);
	}

	/** Connect the closest physical lanes, independent of which way either
	 * block was placed. This also permits a change of support type mid-run. */
	public int connections(OverheadSupport other) {
		if (!kind.isWired() || !other.kind.isWired()) return 0;
		final boolean two = kind.paired();
		final boolean both = two && other.kind.paired();
		int a = 0;
		int b = 0;
		if (both) {
			b = dx * other.dx + dz * other.dz < 0 ? 1 : 0;
		} else if (two) {
			a = nearest(other);
		} else if (other.kind.paired()) {
			b = other.nearest(this);
		}
		return lanePair(a, b) | (both ? lanePair(1, 1 - b) : 0);
	}

	/** A manual link uses all matching lanes. A survey can select just one
	 * route between two existing portals. The four low bits hold the lane
	 * pairs 0 to 0, 0 to 1, 1 to 0 and 1 to 1 in that order. */
	public static int lanePair(int first, int second) {
		// Four 2x2 tiles. The original through lanes still occupy bits 0-3.
		// Slots 2 and 3 are reserved for surveyed turnout registrations.
		return 1 << ((first & 2) * 4 + (second & 2) * 2 + 2 * (first & 1) + (second & 1));
	}

	public int laneAt(Vector point) {
		return kind.paired() && wire(1).distanceTo(point) < wire(0).distanceTo(point) ? 1 : 0;
	}

	public static int reverseLanes(int lanes) {
		final int flipped = (lanes & 0x9999) | (lanes & 0x2222) << 1 | (lanes & 0x4444) >> 1;
		return (flipped & 0xF00F) | (flipped & 0x00F0) << 4 | (flipped & 0x0F00) >> 4;
	}

	public void connections(OverheadSupport other, Connection visitor) {
		connections(other, connections(other), visitor);
	}

	public void connections(OverheadSupport other, int lanes, Connection visitor) {
		if (!kind.isWired() || !other.kind.isWired()) return;
		for (int a = 0; a <= (kind.paired() ? 1 : 0); a++) {
			for (int b = 0; b <= (other.kind.paired() ? 1 : 0); b++) {
				if ((lanes & lanePair(a, b)) != 0) visitor.accept(a, b);
			}
		}
	}

	private int nearest(OverheadSupport single) {
		// On a bend the inside lane can be closer in straight-line distance
		// even though the wire is over the outside track. Measure across the
		// chord using both support headings, including a reversed placement.
		final Vector point = single.alignment(0);
		final Vector middle = Vector.getAverage(alignment(0), alignment(1));
		final double sign = dx * single.dx + dz * single.dz < 0 ? -1 : 1;
		final double x = dx + sign * single.dx;
		final double z = dz + sign * single.dz;
		return (point.x - middle.x) * x + (point.z - middle.z) * z > 0 ? 1 : 0;
	}

	public boolean matches(OverheadSupport other) {
		if (kind.paired() != other.kind.paired() || kind.isGantry() != other.kind.isGantry() || !block.equals(other.block)) return false;
		final boolean flip = dx * other.dx + dz * other.dz < 0 && kind.paired();
		return (!kind.isGantry() || Math.abs(width() - other.width()) < 0.06) && foot.distanceTo(other.foot) < 0.06 && wire(0).distanceTo(other.wire(flip ? 1 : 0)) < 0.06 &&
				(!kind.paired() || wire(1).distanceTo(other.wire(flip ? 0 : 1)) < 0.06);
	}

	/** One placed item owns all of these hit targets. Every invisible section
	 * knows one step back towards the root, including on diagonal portals.
	 * No block entity, tick or independent drops are needed on a section. */
	public List<Section> sections() {
		final List<Section> result = new ArrayList<>();
		final int top = kind.isGantry() ? beamHeight : (int) Math.floor(foot.y - block.getY() + mastTop() + 0.032);
		for (int y = 1; y <= top; y++) {
			result.add(new Section(block.offset(0, y, 0), y == beamHeight ? Section.CORNER : Section.DOWN));
		}
		if (kind.isGantry()) {
			Position previous = block.offset(0, beamHeight, 0);
			final int steps = (int) Math.ceil(width() * 3);
			for (int i = 1; i <= steps; i++) {
				final Position pos = blockAt(point(width() * i / steps, beamHeight, 0));
				if (!pos.equals(previous)) {
					final int x = (int) (previous.getX() - pos.getX());
					final int z = (int) (previous.getZ() - pos.getZ());
					result.add(new Section(pos, Section.BEAM_START + x + 1 + 3 * (z + 1)));
					previous = pos;
				}
			}
			for (int y = 1; y <= beamHeight; y++) {
				result.add(new Section(previous.offset(0, -y, 0), Section.UP));
			}
		}
		return Collections.unmodifiableList(result);
	}

	/** Ordered sockets along the truss, including both ends. On a diagonal
	 * their centres need not fall on whole metres along the walkway. */
	public List<Position> beamCells() {
		if (!kind.isGantry()) return Collections.emptyList();
		final List<Position> result = new ArrayList<>();
		for (Section section : sections()) {
			if (section.part >= Section.CORNER) result.add(section.position);
		}
		return result;
	}

	public static final class Section {
		public static final int DOWN = 0, UP = 1, CORNER = 2, BEAM_START = 3, LAST = BEAM_START + 8;
		public final Position position;
		public final int part;

		private Section(Position position, int part) {
			this.position = position;
			this.part = part;
		}

		public static Position parent(Position pos, int part) {
			if (part < BEAM_START) return pos.offset(0, part == UP ? 1 : -1, 0);
			final int id = part - BEAM_START;
			return pos.offset(id % 3 - 1, 0, id / 3 - 1);
		}
	}

	@FunctionalInterface
	public interface Connection {
		void accept(int first, int second);
	}
}
