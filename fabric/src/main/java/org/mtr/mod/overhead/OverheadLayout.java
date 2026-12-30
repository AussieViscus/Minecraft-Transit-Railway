package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport.Kind;
import org.mtr.mod.overhead.OverheadSupport.Mode;

import javax.annotation.Nullable;
import java.util.*;

import static org.mtr.mod.overhead.OverheadSupport.*;

/** Transforms actual rail geometry into one or two runs of supports. No
 * Minecraft world reads or writes are made while solving a placement. */
public final class OverheadLayout {
	public static final double SPAN = 20;
	public static final double LATERAL_ERROR = 0.12;
	public static final double VERTICAL_ERROR = 0.018;
	private static final double MIN_SPAN = 1.45;
	private static final double BEND_ERROR = 0.075;
	public static final int MAX_FRAMES = 512;

	public enum Failure { NO_RAIL, NO_PARALLEL, NOT_PARALLEL, TOO_TIGHT, TOO_LONG, NO_CLEARANCE }

	/** One electrical path. Two portals may share two through paths plus
	 * either or both crossover diagonals in the very same physical span. */
	public static final class Span {
		public final OverheadSupport a, b;
		public final int first, second;
		public final OverheadWire wire;
		@Nullable public final OverheadContact fromArm, toArm;

		Span(OverheadSupport a, int first, OverheadSupport b, int second, OverheadWire wire) {
			this(a, first, null, b, second, null, wire);
		}

		Span(OverheadSupport a, int first, @Nullable OverheadContact fromArm, OverheadSupport b, int second, @Nullable OverheadContact toArm, OverheadWire wire) {
			this.a = a;
			this.b = b;
			this.fromArm = fromArm;
			this.toArm = toArm;
			this.first = first;
			this.second = second;
			this.wire = wire;
		}

		public Vector from() {
			return fromArm == null ? a.wire(first) : fromArm.point;
		}

		public Vector to() {
			return toArm == null ? b.wire(second) : toArm.point;
		}
	}

	public static final class Plan {
		public final List<List<OverheadSupport>> runs;
		public final List<Span> spans;
		@Nullable public final Failure failure;
		@Nullable private final OverheadClearance clearance;

		public Plan(Failure failure) {
			runs = Collections.emptyList();
			spans = Collections.emptyList();
			clearance = null;
			this.failure = failure;
		}

		Plan(List<List<OverheadSupport>> runs, List<Span> spans, OverheadClearance clearance) {
			this.runs = Collections.unmodifiableList(runs);
			this.spans = Collections.unmodifiableList(spans);
			this.clearance = clearance;
			failure = null;
		}

		public boolean clear(OverheadSupport support) {
			return clearance != null && clearance.clear(support);
		}

		@Nullable
		public OverheadSupport safe(OverheadSupport support) {
			return clearance == null ? null : clearance.safe(support);
		}
	}

	private final OverheadTracks tracks;
	private final OverheadPath track;
	private final Mode mode;
	private final boolean right;
	private final int facing;
	private final Kind gantry;

	private OverheadLayout(List<OverheadPath> paths, Mode mode, boolean right, int facing) {
		tracks = new OverheadTracks(paths);
		track = tracks.first;
		this.mode = mode;
		this.right = right;
		this.facing = facing;
		gantry = tracks.gantry();
	}

	/** The tool identifies the rail being clicked. The geometrical solver
	 * below takes the side to search for its neighbour. A single track
	 * still uses the player's choice for the mast itself. */
	public static Plan select(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw) {
		return select(graph, from, to, mode, right, yaw, GantryTracks.AUTO);
	}

	public static Plan select(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw, GantryTracks count) {
		return plan(graph, from, to, mode, mode == Mode.SINGLE ? right : !right, yaw, count);
	}

	/** Side is relative to the player's first click, even if the second click
	 * is behind the player or the rail was originally built in reverse. */
	public static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw) {
		return plan(graph, from, to, mode, right, yaw, GantryTracks.AUTO);
	}

	public static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw, GantryTracks count) {
		return plan(graph, from, to, mode, right, yaw, count, true);
	}

	private static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw, GantryTracks count, boolean allowDiagonal) {
		final double limit = allowDiagonal ? OverheadPath.CROSSING_DISTANCE : OverheadPath.MAX_DISTANCE;
		if (Math.hypot(from.getX() - to.getX(), from.getZ() - to.getZ()) > limit) return new Plan(Failure.TOO_LONG);
		// Place the short final bay at the same end on a repeat survey from
		// either direction, even when the player starts on the adjacent rail.
		final boolean reverse = from.compareTo(to) > 0;
		final Position start = reverse ? to : from;
		final Position end = reverse ? from : to;
		final OverheadPath track = OverheadPath.find(graph, start, end, limit);
		if (track == null) return new Plan(Failure.NO_RAIL);
		final Vector tangent = track.tangent(reverse ? track.length : 0);
		final double angle = Math.toRadians(yaw);
		final double dot = Math.cos(angle) * tangent.z - Math.sin(angle) * tangent.x;
		final int facing = Math.abs(dot) < 1E-6 ? (reverse ? -1 : 1) : (dot < 0 ? -1 : 1);
		if (allowDiagonal && (mode != Mode.GANTRY || count.count <= 2) && track.length > OverheadJunction.MAX_OPEN &&
				(OverheadJunction.switchEnds(graph, track) || OverheadJunction.diverges(graph, track))) {
			final Plan branch = diagonal(graph, start, end, track, mode, reverse);
			if (branch != null) return branch;
		}
		if (track.length > OverheadPath.MAX_DISTANCE) return new Plan(Failure.TOO_LONG);
		if (mode == Mode.SINGLE) return new OverheadLayout(Collections.singletonList(track), mode, right, facing).solve(graph, reverse);

		final int side = right ? facing : -facing;
		final boolean auto = mode == Mode.GANTRY && count == GantryTracks.AUTO;
		final int requested = mode != Mode.GANTRY ? 2 : auto ? 4 : count.count;
		final List<OverheadPath> paths = new ArrayList<>();
		paths.add(track);
		while (paths.size() < requested) {
			final OverheadPath next = OverheadTracks.neighbour(graph, paths.get(paths.size() - 1), side);
			if (next == null) break;
			paths.add(next);
		}
		if (paths.size() < (auto ? 2 : requested)) {
			// A diverging road picked directly may have no parallel mate.
			if (paths.size() == 1 && (mode != Mode.GANTRY || count == GantryTracks.AUTO) && OverheadJunction.diverges(graph, track)) {
				return new OverheadLayout(Collections.singletonList(track), Mode.SINGLE, right, facing).solve(graph, reverse);
			}
			return new Plan(Failure.NO_PARALLEL);
		}
		// Canonicalise both the starting end and the outer rail. This keeps
		// all portals and short tail bays identical when surveyed in reverse.
		final OverheadPath far = paths.get(paths.size() - 1);
		final boolean swap = far.start().compareTo(start) < 0 || far.end().compareTo(start) < 0;
		final boolean flip = swap && far.end().compareTo(far.start()) < 0;
		if (swap) Collections.reverse(paths);
		if (flip) paths.replaceAll(OverheadPath::reversed);
		return new OverheadLayout(paths, mode, right ^ swap, flip ? -facing : facing).solve(graph, reverse ^ flip);
	}

	/** A long diagonal selected on its own must use the same clamps as a
	 * paired survey. Recover its two through roads from the opposite ends,
	 * require a complete branch between the exact selected nodes, then
	 * retain only that branch. Never wire an unrelated siding or through
	 * route. The nested survey cannot try to infer another diagonal. */
	@Nullable
	private static Plan diagonal(Map<Position, ? extends Map<Position, Rail>> graph, Position start, Position end,
			OverheadPath path, Mode mode, boolean reverse) {
		final Vector heading = path.tangent(0);
		final float along = (float) Math.toDegrees(Math.atan2(-heading.x, heading.z));
		final Vector origin = path.at(0).add(0, CONTACT, 0);
		final Vector target = path.at(path.length).add(0, CONTACT, 0);
		for (int side : new int[]{-1, 1}) {
			final Position oppositeStart = parallelNode(graph, start, heading, side);
			final Position oppositeEnd = parallelNode(graph, end, path.tangent(path.length), -side);
			if (oppositeStart == null || oppositeEnd == null || start.equals(oppositeEnd) || end.equals(oppositeStart)) continue;
			final Plan through = plan(graph, start, oppositeEnd, mode == Mode.SINGLE ? Mode.OUTSIDE : mode, side > 0, along, GantryTracks.TWO, false);
			if (through.failure != null) continue;
			for (int i = 0; i < through.spans.size(); i++) {
				final Span first = through.spans.get(i);
				if (!first.wire.branch || first.fromArm != null) continue;
				final List<Span> spans = new ArrayList<>();
				Span last = first;
				spans.add(first);
				while (last.toArm != null && i + 1 < through.spans.size() && through.spans.get(i + 1).fromArm == last.toArm) {
					last = through.spans.get(++i);
					spans.add(last);
				}
				if (last.toArm != null) continue;
				final boolean forward = first.from().distanceTo(origin) < 0.4 && last.to().distanceTo(target) < 0.4;
				if (!forward && !(first.from().distanceTo(target) < 0.4 && last.to().distanceTo(origin) < 0.4)) continue;
				final List<OverheadSupport> supports = new ArrayList<>();
				supports.add(first.a);
				for (Span span : spans) supports.add(span.b);
				if (forward == reverse) Collections.reverse(supports);
				return new Plan(Collections.singletonList(Collections.unmodifiableList(supports)), spans, through.clearance);
			}
		}
		return null;
	}

	@Nullable
	static Position parallelNode(Map<Position, ? extends Map<Position, Rail>> graph, Position node, Vector t, int side) {
		final double x = -t.z * side * TRACK_CENTRES;
		final double z = t.x * side * TRACK_CENTRES;
		Position best = null;
		double error = 1.1;
		for (int i = -1; i <= 1; i++) {
			for (int j = -1; j <= 1; j++) {
				final long dx = Math.round(x) + i;
				final long dz = Math.round(z) + j;
				final Position other = node.offset(dx, 0, dz);
				final double score = Math.hypot(dx - x, dz - z);
				if (score < error && graph.containsKey(other)) {
					best = other;
					error = score;
				}
			}
		}
		return best;
	}

	private Frame frame(double distance) {
		final int count = tracks.paths.size();
		final Vector[] points = new Vector[count];
		final double[] shifts = new double[count];
		final Vector t = track.tangent(distance);
		final double nx = -t.z * facing, nz = t.x * facing;
		for (int i = 0; i < count; i++) {
			final int lane = right ? i : count - 1 - i;
			final OverheadPath road = tracks.paths.get(i);
			final double d = tracks.distance(i, distance);
			points[lane] = road.at(d);
			shifts[lane] = road.registration(d, points[lane], nx, nz);
		}
		return new Frame(points, shifts, nx, nz);
	}

	private Plan solve(Map<Position, ? extends Map<Position, Rail>> graph, boolean reverse) {
		final OverheadJunction junction = new OverheadJunction(graph, tracks);
		final List<Double> distances = new ArrayList<>();
		distances.add(0D);
		final List<OverheadSupport> first = new ArrayList<>();
		final List<OverheadSupport> second = new ArrayList<>();
		Frame start = frame(0);
		if (!start.valid()) return new Plan(Failure.NOT_PARALLEL);
		start.place(first, second);
		double distance = 0;
		while (distance < track.length - 1E-6) {
			if (first.size() >= MAX_FRAMES) return new Plan(Failure.TOO_LONG);
			final double remaining = junction.next(distance) - distance;
			// Share a short tail between the final two bays, avoiding a pair
			// of nearly coincident poles just before the second rail node.
			double step = remaining > SPAN + 1E-6 && remaining < SPAN + 5 ? remaining / 2 : Math.min(SPAN, remaining);
			if (junction.sharedBay(distance, remaining, mode)) step = remaining / Math.max(1, Math.ceil((remaining - 1E-5) / SPAN));
			final boolean turnout = junction.turnoutBay(distance, remaining);
			if (turnout) step = remaining;
			Frame end;
			while (true) {
				if (step < MIN_SPAN) return new Plan(Failure.TOO_TIGHT);
				end = frame(Math.min(track.length, distance + step));
				if (!end.valid()) return new Plan(Failure.NOT_PARALLEL);
				if (turnout) break;
				// Allow the outer track to set the interval. A few millimetres
				// of extra length should not reduce a straight bay to 17 metres.
				final double longest = start.spanTo(end);
				if (longest > SPAN + 1E-5) {
					step *= (SPAN - 0.0001) / longest;
					continue;
				}
				boolean fits = true;
				final int samples = Math.max(4, (int) Math.ceil(step / 0.625));
				for (int i = 1; fits && i < samples; i++) {
					final double t = i / (double) samples;
					final Frame test = frame(distance + t * step);
					if (!test.valid()) return new Plan(Failure.NOT_PARALLEL);
					fits = test.withinContact(start, end);
				}
				if (fits) {
					if (remaining - step < 1E-6 || remaining - step >= MIN_SPAN) break;
					step = remaining / 2;
				} else {
					step *= 0.85;
				}
			}
			end.place(first, second);
			distance += step;
			distances.add(distance);
			start = end;
		}
		if (first.size() < 2) return new Plan(Failure.TOO_TIGHT);
		return junction.assemble(first, second, distances, reverse);
	}

	private final class Frame {
		private final Vector[] points;
		private final double[] shifts;
		private final double nx, nz, width, projection;

		Frame(Vector[] points, double[] shifts, double normalX, double normalZ) {
			this.points = points;
			this.shifts = shifts;
			final Vector a = points[0], b = points[points.length - 1];
			final double x = b.x - a.x, z = b.z - a.z;
			width = Math.hypot(x, z);
			nx = points.length == 1 ? normalX : x / width;
			nz = points.length == 1 ? normalZ : z / width;
			projection = nx * normalX + nz * normalZ;
		}

		boolean valid() {
			if (!Double.isFinite(projection) || projection < OverheadTracks.MIN_NORMAL) return false;
			for (int i = 1; i < points.length; i++) {
				final Vector a = points[i - 1], b = points[i];
				final double gap = (b.x - a.x) * nx + (b.z - a.z) * nz;
				final double along = (b.x - points[0].x) * nz - (b.z - points[0].z) * nx;
				if (!validGap(gap) || Math.abs(along) > 1.25 || Math.abs(b.y - points[0].y) > 0.8) return false;
			}
			return true;
		}

		double spanTo(Frame end) {
			double longest = 0;
			for (int i = 0; i < points.length; i++) {
				longest = Math.max(longest, Math.hypot(points[i].x - end.points[i].x, points[i].z - end.points[i].z));
			}
			return longest;
		}

		boolean withinContact(Frame start, Frame end) {
			for (int i = 0; i < points.length; i++) {
				if (!fits(points[i], start.points[i], end.points[i], shifts[i])) return false;
			}
			return true;
		}

		// At a curve transition two parallel tracks advance by different
		// distances. Measure perpendicular to each chord independently.
		private boolean fits(Vector v, Vector a, Vector b, double shift) {
			final double dx = b.x - a.x;
			final double dz = b.z - a.z;
			final double squared = dx * dx + dz * dz;
			final double u = ((v.x - a.x) * dx + (v.z - a.z) * dz) / squared;
			final double limit = shift == 0 || squared < 4 * MIN_SPAN * MIN_SPAN ? LATERAL_ERROR : BEND_ERROR;
			return u >= 0 && u <= 1 && Math.hypot(a.x + dx * u - v.x, a.z + dz * u - v.z) <= limit &&
					Math.abs(a.y + (b.y - a.y) * u - v.y) <= VERTICAL_ERROR;
		}

		void place(List<OverheadSupport> first, List<OverheadSupport> second) {
			if (mode == Mode.SINGLE) {
				first.add(single(points[0], right, shifts[0]));
			} else if (mode == Mode.OUTSIDE) {
				first.add(single(points[0], false, shifts[0]));
				second.add(single(points[1], true, shifts[1]));
			} else if (mode == Mode.CENTRE) {
				first.add(new OverheadSupport(Kind.CENTRE, Vector.getAverage(points[0], points[1]), nx, nz, width, points[1].y - points[0].y, shifts[0], shifts[1]));
			} else {
				first.add(OverheadSupport.gantry(gantry, points, shifts, nx, nz));
			}
		}

		private OverheadSupport single(Vector p, boolean right, double shift) {
			final double side = right ? OFFSET : -OFFSET;
			return new OverheadSupport(right ? Kind.RIGHT : Kind.LEFT, p.add(nx * side, 0, nz * side), nx, nz, TRACK_CENTRES, 0, shift, 0);
		}
	}
}
