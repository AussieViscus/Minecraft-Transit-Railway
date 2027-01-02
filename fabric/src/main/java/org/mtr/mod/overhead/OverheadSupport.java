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
	public static final double TRACK_CENTRES = 2 * OFFSET;
	public static final double MAX_REACH = 6;
	// A two-track portal can reach across two more tracks to a safe
	// verge without adding any registrations over the unselected tracks.
	public static final double MAX_PORTAL_REACH = MAX_REACH + 2 * TRACK_CENTRES;
	static final double MAX_GAP = TRACK_CENTRES + 1.25;
	// Even a diagonal legacy truss must fit the 72-step section lookup.
	static final double MAX_WIDTH = 2 * MAX_REACH + 3 * MAX_GAP;
	public static final int BEAM = 9;
	public static final int LEGACY_BEAM = 11;
	private static final int RENDER_DISTANCE = 256;
	// Minecraft measures from the foot. Allow for a face bracket and cell rounding
	// at the far end of the widest beam, or a full signal pole above a legacy beam.
	private static final int MAX_SIGNAL_OFFSET = (int) Math.ceil(Math.hypot(MAX_WIDTH + 3, 2 * LEGACY_BEAM));
	static final double MAX_SHIFT = 0.28;
	private static final double MAST_TOP = 7.36;
	public static final int MAX_LINK = 64;
	public static final int MAX_NEIGHBOURS = 8;

	// Four through tracks and up to two extra turnout arms per truss.
	public static final int SLOTS = 6;

	public enum Kind {
		LEFT(1, true), RIGHT(1, true), CENTRE(2, true), GANTRY(2, true), REGIONAL(2, false),
		GANTRY_3(3, true), GANTRY_4(4, true), REGIONAL_3(3, false), REGIONAL_4(4, false),
		GANTRY_4_WIDE(4, true), REGIONAL_4_WIDE(4, false);

		public final String id = "vr_overhead_" + name().toLowerCase(Locale.ROOT);
		public final int tracks, lanes;

		Kind(int tracks, boolean powered) {
			this.tracks = tracks;
			lanes = powered ? tracks : 0;
		}

		public boolean isGantry() {
			return tracks > 1 && this != CENTRE;
		}

		public int renderDistance(int signalDistance) {
			return isGantry() ? Math.max(RENDER_DISTANCE, signalDistance + MAX_SIGNAL_OFFSET) : RENDER_DISTANCE;
		}

		public boolean wideCentre() {
			return this == GANTRY_4_WIDE || this == REGIONAL_4_WIDE;
		}

		double maxReach() {
			return isGantry() && isWired() ? MAX_PORTAL_REACH - (tracks - 2) * TRACK_CENTRES : MAX_REACH;
		}

		public boolean isWired() {
			return lanes > 0;
		}

		public boolean paired() {
			return lanes >= 2;
		}

		public int firstArm() {
			return Math.max(2, lanes);
		}

		public int limit() {
			return firstArm() + (isGantry() ? 2 : 1);
		}
	}

	public enum Mode {
		SINGLE, OUTSIDE, CENTRE, GANTRY;

		public final String id = name().toLowerCase(Locale.ROOT);
	}

	/** Auto is also the default on wiring tools saved before this option existed. */
	public enum GantryTracks {
		AUTO(0), TWO(2), THREE(3), FOUR(4);

		public final int count;

		GantryTracks(int count) {
			this.count = count;
		}

		public static GantryTracks fromCount(int count) {
			for (GantryTracks choice : values()) if (choice.count == count) return choice;
			return AUTO;
		}
	}

	/** Measured relative to the first track and the truss. Rounding rail
	 * nodes on a diagonal can also stagger an inner clamp along the line. */
	public static final class Lane {
		public final double distance, level, along, shift;

		public Lane(double distance, double level, double along, double shift) {
			this.distance = distance;
			this.level = level;
			this.along = along;
			this.shift = shift;
		}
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
	private final Lane[] lanes;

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

	public OverheadSupport(Kind kind, Vector foot, double dx, double dz, double spacing, double rise, double shift0, double shift1, int beamHeight, double reach, double farReach, Lane... measured) {
		this.kind = kind;
		this.reach = kind == Kind.CENTRE || !kind.isWired() || reach == 0 ? OFFSET : reach;
		this.farReach = kind.isGantry() && kind.isWired() && farReach != 0 ? farReach : this.reach;
		this.beamHeight = kind.isGantry() && beamHeight == LEGACY_BEAM ? LEGACY_BEAM : BEAM;
		lanes = new Lane[Math.max(2, kind.tracks)];
		for (int i = 0; i < lanes.length; i++) {
			lanes[i] = measured.length == lanes.length ? measured[i] : new Lane(i * spacing + (kind.wideCentre() && i >= 2 ? 1 : 0),
					kind.paired() ? (i / (kind.lanes - 1D) - 0.5) * rise : 0, 0, i == 0 ? shift0 : i == 1 ? shift1 : 0);
		}
		this.shift0 = lanes[0].shift;
		this.shift1 = lanes[1].shift;
		this.foot = foot;
		final double norm = Math.hypot(dx, dz);
		this.dx = dx / norm;
		this.dz = dz / norm;
		this.spacing = spacing;
		this.rise = rise;
		block = blockAt(foot);
	}

	/** The beam is square to the track even when its end nodes are staggered.
	 * Centre it between the two outer clamps so neither arm has to carry
	 * the entire longitudinal offset. */
	static OverheadSupport paired(Kind kind, Vector[] points, double[] shifts, double dx, double dz) {
		final Vector first = points[0], last = points[points.length - 1];
		final double rise = last.y - first.y;
		final double stagger = ((last.x - first.x) * dz - (last.z - first.z) * dx) / 2;
		final Vector foot = kind == Kind.CENTRE ? Vector.getAverage(first, last) :
				first.add(-dx * OFFSET + dz * stagger, rise / 2, -dz * OFFSET - dx * stagger);
		final Lane[] lanes = new Lane[points.length];
		for (int i = 0; i < points.length; i++) {
			final double x = points[i].x - first.x, z = points[i].z - first.z;
			lanes[i] = new Lane(x * dx + z * dz, points[i].y - foot.y, x * dz - z * dx - stagger, shifts[i]);
		}
		final double spacing = lanes[lanes.length - 1].distance / (lanes.length - 1);
		final OverheadSupport frame = new OverheadSupport(kind, foot, dx, dz, spacing, rise, 0, 0, BEAM, OFFSET, OFFSET, lanes);
		return kind == Kind.CENTRE ? frame : frame.portal(OFFSET, OFFSET);
	}

	public Lane lane(int lane) {
		return lanes[lane];
	}

	public OverheadSupport withShift(int lane, double shift) {
		final Lane[] adjusted = lanes.clone();
		final Lane old = lanes[lane];
		adjusted[lane] = new Lane(old.distance, old.level, old.along, shift);
		return new OverheadSupport(kind, foot, dx, dz, spacing, rise, 0, 0, beamHeight, reach, farReach, adjusted);
	}

	public static OverheadSupport manual(Kind kind, Position position, float playerYaw) {
		return atYaw(kind, position, Math.round(playerYaw / 22.5) * 22.5);
	}

	public static OverheadSupport atYaw(Kind kind, Position position, double degrees) {
		final double yaw = Math.toRadians(degrees);
		return new OverheadSupport(kind, new Vector(position.getX() + 0.5, position.getY(), position.getZ() + 0.5),
				-Math.cos(yaw), -Math.sin(yaw), TRACK_CENTRES, 0);
	}

	public static Position blockAt(Vector point) {
		return new Position((long) Math.floor(point.x + 1E-7), (long) Math.floor(point.y + 1E-7), (long) Math.floor(point.z + 1E-7));
	}

	public boolean valid() {
		for (int i = 0; i < lanes.length; i++) {
			final Lane lane = lanes[i];
			if (!(Math.abs(lane.shift) <= MAX_SHIFT && Math.abs(lane.level) <= 0.8 && Math.abs(lane.along) <= maxStagger(kind.tracks))) return false;
			if (i == 0 ? lane.distance != 0 : !validGap(lane.distance - lanes[i - 1].distance)) return false;
		}
		final double max = kind.maxReach();
		return Double.isFinite(dx) && Double.isFinite(dz) && Double.isFinite(foot.y) &&
				Math.abs(foot.x) < 30000000 && Math.abs(foot.z) < 30000000 &&
				validGap(spacing) && Math.abs(rise) <= 0.8 &&
				reach >= OFFSET && reach <= max && farReach >= OFFSET && farReach <= max && width() <= MAX_WIDTH;
	}

	static boolean validGap(double gap) {
		return gap >= OverheadTracks.MIN_ACROSS && gap <= MAX_GAP;
	}

	public static double maxStagger(int tracks) {
		// At most half of the group span can lie on either side of
		// the beam. The node search bounds each successive offset.
		return (tracks - 1) * MAX_GAP / 2;
	}

	double mastTop() {
		return MAST_TOP + Math.abs(rise) / 2;
	}

	public double width() {
		return lanes[lanes.length - 1].distance + reach + farReach;
	}

	double railMidpoint() {
		return reach + lanes[kind.tracks - 1].distance / 2;
	}

	/** A neighbouring single might already use this median foot. */
	public OverheadSupport oppositeSide() {
		return kind.paired() || !kind.isWired() ? this : setback(kind == Kind.LEFT ? Kind.RIGHT : Kind.LEFT, OFFSET);
	}

	/** Move the steel clear without moving the track datum, contact or grade. */
	OverheadSupport setback(Kind type, double distance) {
		if (type.isGantry()) return portal(distance, distance);
		final double across = type == Kind.RIGHT ? -distance : distance;
		final Vector base = point(centre(0) - across, 0, 0);
		return new OverheadSupport(type, base, dx, dz, spacing, rise, shift0, shift1, beamHeight, distance, distance, lanes);
	}

	/** Leave all registrations fixed. Either leg can stand outside
	 * a neighbouring turnout without widening the other side as well. */
	OverheadSupport portal(double left, double right) {
		final Vector base = point(centre(0) - left, 0, 0);
		final double span = lanes[lanes.length - 1].distance;
		final Vector outer = point(centre(0) + span + right, 0, 0);
		final Kind type = kind == Kind.CENTRE ? Kind.GANTRY : kind;
		if (blockAt(base).compareTo(blockAt(outer)) > 0) {
			final Lane[] reversed = new Lane[lanes.length];
			for (int i = 0; i < lanes.length; i++) {
				final Lane lane = lanes[lanes.length - i - 1];
				reversed[i] = new Lane(span - lane.distance, lane.level, -lane.along, -lane.shift);
			}
			return new OverheadSupport(type, outer, -dx, -dz, spacing, -rise, 0, 0, beamHeight, right, left, reversed);
		}
		return new OverheadSupport(type, base, dx, dz, spacing, rise, 0, 0, beamHeight, left, right, lanes);
	}

	public Vector point(double across, double high, double along) {
		return foot.add(dx * across + dz * along, high, dz * across - dx * along);
	}

	public double across(int lane) {
		return centre(lane) + shift(lane);
	}

	public double shift(int lane) {
		return lanes[lane].shift;
	}

	private double centre(int lane) {
		switch (kind) {
			case CENTRE: return (lane == 0 ? -0.5 : 0.5) * spacing;
			case RIGHT: return -reach;
			default: return reach + lanes[lane].distance;
		}
	}

	public double level(int lane) {
		return lanes[lane].level;
	}

	public double feederOffset(int lane) {
		switch (kind) {
			case CENTRE: return lane == 0 ? -0.63 : 0.63;
			case RIGHT: return 0.63;
			default: return kind.isGantry() && lane * 2 >= kind.lanes ? width() + 0.63 : -0.63;
		}
	}

	/** Reference point over the rail centre before any bend adjustment. */
	public Vector alignment(int lane) {
		return point(centre(lane), level(lane) + CONTACT, lanes[lane].along);
	}

	public Vector wire(int lane) {
		return point(across(lane), level(lane) + CONTACT, lanes[lane].along);
	}

	/** A VR indicator below the shorter truss can occupy the usual
	 * messenger seat. Swing that seat inboard at this socket only, keeping
	 * the registration clamp directly over the track. */
	public int hangingLanes(long sockets) {
		if (!kind.isGantry() || !kind.isWired() || sockets == 0 || beamHeight != BEAM) return 0;
		int mask = 0;
		for (Position cell : beamCells()) {
			if ((sockets & 1) != 0) {
				final double x = (cell.getX() + 0.5 - foot.x) * dx + (cell.getZ() + 0.5 - foot.z) * dz;
				for (int lane = 0; lane < kind.lanes; lane++) {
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
		final double arm = drop(lane) - across(lane);
		return Math.copySign(Math.min(1.28, Math.abs(arm) * 0.52), arm);
	}

	/** Pair adjacent cantilevers. A third track has its own one-sided
	 * suspension instead of a steel column above the centre rail. */
	double drop(int lane) {
		if (kind.tracks <= 2) return railMidpoint();
		final int left = lane < 2 ? 0 : kind.tracks - 2;
		return (centre(left) + centre(left + 1)) / 2;
	}

	public Vector feeder(int lane) {
		return point(feederOffset(lane), FEEDER, 0);
	}

	/** Match a narrower portal to the nearest consecutive lanes of the
	 * wider one. Use the mean normal so that the outside rail stays on its
	 * own side around bends. Opposite placement reverses the order. */
	public long connections(OverheadSupport other) {
		if (!kind.isWired() || !other.kind.isWired()) return 0;
		if (kind.lanes < other.kind.lanes) return reverseLanes(other.connections(this));
		final boolean flip = dx * other.dx + dz * other.dz < 0;
		int offset = 0;
		if (kind.lanes > other.kind.lanes) {
			final double nx = dx + (flip ? -other.dx : other.dx), nz = dz + (flip ? -other.dz : other.dz);
			final Vector target = Vector.getAverage(other.alignment(0), other.alignment(other.kind.lanes - 1));
			double best = Double.POSITIVE_INFINITY;
			for (int i = 0; i <= kind.lanes - other.kind.lanes; i++) {
				final Vector mid = Vector.getAverage(alignment(i), alignment(i + other.kind.lanes - 1));
				final double cost = Math.abs((target.x - mid.x) * nx + (target.z - mid.z) * nz);
				if (cost < best) {
					best = cost;
					offset = i;
				}
			}
		}
		long result = 0;
		for (int i = 0; i < other.kind.lanes; i++) {
			result |= lanePair(i + offset, flip ? other.kind.lanes - i - 1 : i);
		}
		return result;
	}

	/** Preserve the original four 2x2 tiles in bits 0..15. The remaining
	 * bits hold two 2x4 strips and a final 2x2 tile for extra arms. */
	public static long lanePair(int first, int second) {
		if (first < 0 || first >= SLOTS || second < 0 || second >= SLOTS) throw new IllegalArgumentException("Invalid overhead lane");
		if (first >= 4 && second >= 4) return 1L << (32 + (first - 4) * 2 + second - 4);
		if (first >= 4) return 1L << (16 + (first - 4) * 4 + second);
		if (second >= 4) return 1L << (24 + (second - 4) * 4 + first);
		return 1L << ((first & 2) * 4 + (second & 2) * 2 + 2 * (first & 1) + (second & 1));
	}

	public int laneAt(Vector point) {
		int nearest = 0;
		for (int i = 1; i < kind.lanes; i++) {
			if (wire(i).distanceTo(point) < wire(nearest).distanceTo(point)) nearest = i;
		}
		return nearest;
	}

	public static long reverseLanes(long lanes) {
		final long flipped = (lanes & 0x9999) | (lanes & 0x2222) << 1 | (lanes & 0x4444) >> 1;
		return (flipped & 0xF00F) | (flipped & 0x00F0) << 4 | (flipped & 0x0F00) >> 4 |
				(lanes & 0x00FF0000L) << 8 | (lanes & 0xFF000000L) >> 8 |
				(lanes & 0x900000000L) | (lanes & 0x200000000L) << 1 | (lanes & 0x400000000L) >> 1;
	}

	public void connections(OverheadSupport other, Connection visitor) {
		connections(other, connections(other), visitor);
	}

	public void connections(OverheadSupport other, long lanes, Connection visitor) {
		for (int a = 0; a < kind.lanes; a++) {
			for (int b = 0; b < other.kind.lanes; b++) {
				if ((lanes & lanePair(a, b)) != 0) visitor.accept(a, b);
			}
		}
	}

	public boolean matches(OverheadSupport other) {
		if (kind.tracks != other.kind.tracks || kind.isWired() != other.kind.isWired() || kind.isGantry() != other.kind.isGantry() || !block.equals(other.block)) return false;
		final boolean flip = dx * other.dx + dz * other.dz < 0 && kind.paired();
		if (kind.isGantry() && (kind != other.kind || Math.abs(width() - other.width()) >= 0.06) || foot.distanceTo(other.foot) >= 0.06) return false;
		for (int lane = 0; lane < kind.lanes; lane++) {
			if (wire(lane).distanceTo(other.wire(flip ? kind.lanes - lane - 1 : lane)) >= 0.06) return false;
		}
		return true;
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
