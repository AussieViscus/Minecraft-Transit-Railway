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

	private final OverheadPath track;
	@Nullable private final OverheadPath adjacent;
	private final Mode mode;
	private final boolean right;
	private final int facing;
	private final double startSkew, endSkew;

	private OverheadLayout(OverheadPath track, @Nullable OverheadPath adjacent, Mode mode, boolean right, int facing) {
		this.track = track;
		this.adjacent = adjacent;
		this.mode = mode;
		this.right = right;
		this.facing = facing;
		startSkew = adjacent == null ? 0 : skew(track.at(0), adjacent.at(0), track.tangent(0));
		endSkew = adjacent == null ? 0 : skew(track.at(track.length), adjacent.at(adjacent.length), track.tangent(track.length));
	}

	private static double skew(Vector p, Vector other, Vector tangent) {
		return (other.x - p.x) * tangent.x + (other.z - p.z) * tangent.z;
	}

	/** The tool identifies the rail being clicked. The geometrical solver
	 * below takes the side to search for its neighbour. A single track
	 * still uses the player's choice for the mast itself. */
	public static Plan select(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw) {
		return plan(graph, from, to, mode, mode == Mode.SINGLE ? right : !right, yaw);
	}

	/** Side is relative to the player's first click, even if the second click
	 * is behind the player or the rail was originally built in reverse. */
	public static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw) {
		return plan(graph, from, to, mode, right, yaw, true);
	}

	private static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, Mode mode, boolean right, float yaw, boolean allowDiagonal) {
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
		if (allowDiagonal && track.length > OverheadJunction.MAX_OPEN &&
				(OverheadJunction.switchEnds(graph, track) || OverheadJunction.diverges(graph, track))) {
			final Plan branch = diagonal(graph, start, end, track, mode, reverse);
			if (branch != null) return branch;
		}
		if (track.length > OverheadPath.MAX_DISTANCE) return new Plan(Failure.TOO_LONG);
		if (mode == Mode.SINGLE) return new OverheadLayout(track, null, mode, right, facing).solve(graph, reverse);

		final int side = right ? facing : -facing;
		final Position a = parallelNode(graph, start, track.tangent(0), side);
		final Position b = parallelNode(graph, end, track.tangent(track.length), side);
		if (a == null || b == null) {
			// A diverging road picked directly has no parallel mate on its
			// far side. Use its two shared anchors even in a paired mode.
			if (OverheadJunction.diverges(graph, track)) return new OverheadLayout(track, null, Mode.SINGLE, right, facing).solve(graph, reverse);
			return new Plan(Failure.NO_PARALLEL);
		}
		final boolean swap = a.compareTo(start) < 0 || b.compareTo(start) < 0;
		final boolean flip = swap && b.compareTo(a) < 0;
		final OverheadPath adjacent = OverheadPath.find(graph, flip ? b : a, flip ? a : b);
		if (adjacent == null) return new Plan(Failure.NO_PARALLEL);
		if (!swap) return new OverheadLayout(track, adjacent, mode, right, facing).solve(graph, reverse);
		final OverheadPath other = flip ? OverheadPath.find(graph, end, start) : track;
		if (other == null) return new Plan(Failure.NO_RAIL);
		return new OverheadLayout(adjacent, other, mode, !right, flip ? -facing : facing).solve(graph, reverse ^ flip);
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
			final Plan through = plan(graph, start, oppositeEnd, mode == Mode.SINGLE ? Mode.OUTSIDE : mode, side > 0, along, false);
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
	private static Position parallelNode(Map<Position, ? extends Map<Position, Rail>> graph, Position node, Vector t, int side) {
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

	/** Recover the matching chainage on the first road for a switch
	 * vertex on the second, including staggered diagonal rail nodes. */
	private double primary(double along) {
		if (adjacent == null || along <= 0) return 0;
		if (along >= adjacent.length) return track.length;
		double low = 0, high = track.length;
		for (int i = 0; i < 30; i++) {
			final double mid = (low + high) / 2;
			if (parallel(mid, track.at(mid), track.tangent(mid)) < along) low = mid;
			else high = mid;
		}
		return (low + high) / 2;
	}

	private double parallel(double distance, Vector p, Vector t) {
		if (adjacent == null) return distance;
		final double fraction = distance / track.length;
		final double skew = startSkew + (endSkew - startSkew) * fraction;
		return adjacent.alongside(fraction, p.add(t.x * skew, 0, t.z * skew), t);
	}

	private Frame frame(double distance) {
		final Vector p = track.at(distance);
		final Vector t = track.tangent(distance);
		final double nx = -t.z * facing;
		final double nz = t.x * facing;
		final double shift = track.registration(distance, p, nx, nz);
		if (adjacent == null) return new Frame(p, null, nx, nz, TRACK_CENTRES, shift, 0);
		// Diagonal node centres on the integer grid may be slightly staggered
		// along the rails. Carry that skew smoothly from end to end so the
		// adjacent contact never jumps longitudinally at a survey boundary.
		final double d = parallel(distance, p, t);
		final Vector other = adjacent.at(d);
		final double otherShift = adjacent.registration(d, other, nx, nz);
		final Vector left = right ? p : other;
		final Vector rightPoint = right ? other : p;
		final double x = rightPoint.x - left.x;
		final double z = rightPoint.z - left.z;
		final double width = Math.hypot(x, z);
		final double projection = nx * x + nz * z;
		return new Frame(left, rightPoint, x / width, z / width, projection >= width * 0.977 ? width : -1,
				right ? shift : otherShift, right ? otherShift : shift);
	}

	private Plan solve(Map<Position, ? extends Map<Position, Rail>> graph, boolean reverse) {
		final OverheadJunction junction = new OverheadJunction(graph, track, adjacent, this::primary);
		final List<Double> distances = new ArrayList<>();
		distances.add(0D);
		final List<OverheadSupport> first = new ArrayList<>();
		final List<OverheadSupport> second = new ArrayList<>();
		Frame start = frame(0);
		if (!start.valid()) return new Plan(Failure.NOT_PARALLEL);
		start.place(mode, right, first, second);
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
			end.place(mode, right, first, second);
			distance += step;
			distances.add(distance);
			start = end;
		}
		if (first.size() < 2) return new Plan(Failure.TOO_TIGHT);
		return junction.assemble(first, second, distances, reverse, d -> parallel(d, track.at(d), track.tangent(d)));
	}

	private static final class Frame {
		private final Vector a;
		@Nullable private final Vector b;
		private final double nx, nz, width, shiftA, shiftB;

		Frame(Vector a, @Nullable Vector b, double nx, double nz, double width, double shiftA, double shiftB) {
			this.shiftA = shiftA;
			this.shiftB = shiftB;
			this.a = a;
			this.b = b;
			this.nx = nx;
			this.nz = nz;
			this.width = width;
		}

		boolean valid() {
			return Double.isFinite(nx) && Double.isFinite(nz) && Math.abs(width - TRACK_CENTRES) <= 1.25 &&
					(b == null || Math.abs(b.y - a.y) <= 0.8);
		}

		double spanTo(Frame end) {
			final double length = Math.hypot(a.x - end.a.x, a.z - end.a.z);
			return b == null ? length : Math.max(length, Math.hypot(b.x - end.b.x, b.z - end.b.z));
		}

		boolean withinContact(Frame start, Frame end) {
			return fits(a, start.a, end.a, shiftA) && (b == null || fits(b, start.b, end.b, shiftB));
		}

		// At a curve transition two parallel tracks advance by different
		// distances. Measure perpendicular to each chord independently.
		private static boolean fits(Vector v, Vector a, Vector b, double shift) {
			final double dx = b.x - a.x;
			final double dz = b.z - a.z;
			final double squared = dx * dx + dz * dz;
			final double u = ((v.x - a.x) * dx + (v.z - a.z) * dz) / squared;
			final double limit = shift == 0 || squared < 4 * MIN_SPAN * MIN_SPAN ? LATERAL_ERROR : BEND_ERROR;
			return u >= 0 && u <= 1 && Math.hypot(a.x + dx * u - v.x, a.z + dz * u - v.z) <= limit &&
					Math.abs(a.y + (b.y - a.y) * u - v.y) <= VERTICAL_ERROR;
		}

		void place(Mode mode, boolean right, List<OverheadSupport> first, List<OverheadSupport> second) {
			if (mode == Mode.SINGLE) {
				first.add(single(a, right, shiftA));
			} else if (b != null) {
				if (mode == Mode.OUTSIDE) {
					first.add(single(a, false, shiftA));
					second.add(single(b, true, shiftB));
				} else if (mode == Mode.CENTRE) {
					first.add(new OverheadSupport(Kind.CENTRE, Vector.getAverage(a, b), nx, nz, width, b.y - a.y, shiftA, shiftB));
				} else {
					// The same portal can be selected from either of the two tracks.
					// Give it a stable root so adjacent runs share an end structure.
					final Vector left = a.add(-nx * OFFSET, (b.y - a.y) / 2, -nz * OFFSET);
					final Vector outer = b.add(nx * OFFSET, (a.y - b.y) / 2, nz * OFFSET);
					final boolean flip = blockAt(left).compareTo(blockAt(outer)) > 0;
					first.add(flip ? new OverheadSupport(Kind.GANTRY, outer, -nx, -nz, width, a.y - b.y, -shiftB, -shiftA) :
							new OverheadSupport(Kind.GANTRY, left, nx, nz, width, b.y - a.y, shiftA, shiftB));
				}
			}
		}

		private OverheadSupport single(Vector p, boolean right, double shift) {
			final double side = right ? OFFSET : -OFFSET;
			return new OverheadSupport(right ? Kind.RIGHT : Kind.LEFT, p.add(nx * side, 0, nz * side), nx, nz, TRACK_CENTRES, 0, shift, 0);
		}
	}
}
