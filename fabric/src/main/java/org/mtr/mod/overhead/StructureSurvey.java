package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings;
import org.mtr.mod.structure.StructureSettings.Clearance;
import org.mtr.mod.structure.StructureSettings.End;
import org.mtr.mod.structure.StructureSettings.Pier;
import org.mtr.mod.structure.StructureSettings.Tracks;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.StructureSpan.Frame;

import javax.annotation.Nullable;
import java.util.*;

/** Read-only simulation-thread survey. Reuse the overhead tool's rail graph,
 * chainage, travel reversal and neighbouring-track projection. No straight
 * chords between nodes or independent reconstruction of a vertical curve. */
public final class StructureSurvey {
	public enum Failure { NO_RAIL, NO_PARALLEL, NOT_PARALLEL, TOO_TIGHT, TOO_LONG }

	public static final class Plan {
		public final List<StructureSpan> spans;
		@Nullable public final Failure failure;
		private Plan(Failure reason) {
			spans = Collections.emptyList();
			failure = reason;
		}

		private Plan(List<StructureSpan> spans) {
			this.spans = Collections.unmodifiableList(spans);
			failure = null;
		}
	}

	private final OverheadPath track;
	@Nullable private final OverheadPath other;
	private StructureSettings settings;
	private final double[] widening;
	private final double skewStart, skewEnd;
	private final int side;

	private StructureSurvey(OverheadPath track, @Nullable OverheadPath other, StructureSettings settings, int side) {
		this.track = track;
		this.other = other;
		this.settings = settings;
		this.side = side;
		widening = new double[(int) Math.ceil(track.length) + 1];
		skewStart = other == null ? 0 : skew(track.at(0), other.at(0), track.tangent(0));
		skewEnd = other == null ? 0 : skew(track.at(track.length), other.at(other.length), track.tangent(track.length));
	}

	private static double skew(Vector a, Vector b, Vector t) {
		return (b.x - a.x) * t.x + (b.z - a.z) * t.z;
	}

	public static Plan plan(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, StructureSettings settings) {
		if (Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ()) > OverheadPath.MAX_DISTANCE) return new Plan(Failure.TOO_LONG);
		final OverheadPath track = OverheadPath.find(graph, from, to);
		if (track == null) return new Plan(Failure.NO_RAIL);
		final int side = settings.tracks == Tracks.SECOND_RIGHT ? 1 : -1;
		final OverheadPath other;
		if (settings.pair()) {
			final Position a = OverheadLayout.parallelNode(graph, from, track.tangent(0), side);
			final Position b = OverheadLayout.parallelNode(graph, to, track.tangent(track.length), side);
			if (a == null || b == null) return new Plan(Failure.NO_PARALLEL);
			other = OverheadPath.find(graph, a, b);
			if (other == null) return new Plan(Failure.NO_PARALLEL);
		} else {
			other = null;
		}
		final StructureSurvey survey = new StructureSurvey(track, other, settings, side);
		if (!settings.tunnel() || settings.clearance != Clearance.BORE) {
			survey.allowForMasts(new OverheadClearance(graph, track, other));
		}
		return survey.solve();
	}

	/** Use the very same bogie sweep and half-metre setbacks as the
	 * overhead tool. A tight bend may need a portal instead of a centre
	 * post. Taper back to the ordinary width on the adjoining straight. */
	private void allowForMasts(OverheadClearance clearance) {
		boolean portal = false;
		for (int i = 0; i < widening.length; i++) {
			final Frame frame = sample(Math.min(track.length, i));
			if (frame == null) continue;
			if (settings.pair() && !clearance.clearRunning(frame.centre)) portal = true;
			for (int sign : new int[]{-1, 1}) {
				double d = OverheadSupport.OFFSET;
				while (d < OverheadSupport.OFFSET + 2 && !clearance.clearRunning(frame.point(sign*(frame.half + d), 0))) d += 0.5;
				widening[i] = Math.max(widening[i], d - OverheadSupport.OFFSET);
			}
		}
		for (int i = 1; i < widening.length; i++) widening[i] = Math.max(widening[i], widening[i-1] - 0.1);
		for (int i = widening.length-2; i >= 0; i--) widening[i] = Math.max(widening[i], widening[i+1] - 0.1);
		if (portal && settings.tunnel() && settings.clearance == Clearance.MASTS) {
			settings = new StructureSettings(settings.kind, settings.tracks, settings.bed, settings.open, settings.pier,
					settings.interval, settings.start, settings.end, Clearance.GANTRY);
		}
	}

	private double margin(double s) {
		final int a = (int) Math.floor(s);
		return StructureSpan.HALF_WIDTH + widening[a] + (widening[Math.min(widening.length-1, a+1)] - widening[a]) * (s-a);
	}

	@Nullable
	private Frame sample(double d) {
		final Vector p = track.at(d);
		final Vector t = track.tangent(d);
		if (!finite(p) || !finite(t)) return null;
		if (other == null) return new Frame(d, p, -t.z, t.x, 0, 0, margin(d));
		final double fraction = d / track.length;
		final double skew = skewStart + (skewEnd - skewStart) * fraction;
		final double along = other.alongside(fraction, p.add(t.x * skew, 0, t.z * skew), t);
		final Vector q = other.at(along);
		final Vector heading = other.tangent(along);
		final double x = (q.x - p.x) * side, z = (q.z - p.z) * side;
		final double gap = Math.hypot(x, z);
		if (!finite(q) || !finite(heading) || Math.abs(gap - OverheadSupport.TRACK_CENTRES) > 1.25 || Math.abs(q.y - p.y) > 0.8 ||
				(-t.z * x + t.x * z) < 0.977 * gap || t.x * heading.x + t.z * heading.z < 0.97) return null;
		return new Frame(d, Vector.getAverage(p, q), x / gap, z / gap, gap / 2, (q.y - p.y) * side, margin(d));
	}

	private static boolean finite(Vector v) {
		return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
	}

	private Plan solve() {
		final double length = track.length;
		final int count = Math.max(1, (int) Math.ceil(length / 8));
		final int supports = settings.tunnel() || settings.pier == Pier.NONE ? 0 : Math.max(1, (int) Math.round(length / settings.interval));
		final List<StructureSpan> result = new ArrayList<>(count);
		final Set<Position> occupied = new HashSet<>();
		final SortedSet<Double> joints = new TreeSet<>();
		for (OverheadPath.Edge edge : track.edges) joints.add(edge.distance);
		if (settings.tunnel()) {
			if (settings.start != End.CONTINUE) Collections.addAll(joints, 0.5, 2.0, 4.0, 6.0);
			if (settings.end != End.CONTINUE) Collections.addAll(joints, length - 0.5, length - 2, length - 4, length - 6);
		}
		Frame previous = sample(0);
		if (previous == null) return new Plan(Failure.NOT_PARALLEL);
		int nextPier = 0;
		for (int i = 0; i < count; i++) {
			final List<Frame> frames = new ArrayList<>();
			frames.add(previous);
			final double start = previous.s;
			final double end = i + 1 == count ? length : length * (i + 1) / count;
			final int rings = Math.max(1, (int) Math.ceil((end - start) / 2 - 1E-8));
			final SortedSet<Double> marks = new TreeSet<>();
			for (int j = 1; j < rings; j++) marks.add(start + (end - start) * j / rings);
			marks.addAll(joints.subSet(start, end));
			marks.add(end);
			final double pierAt = nextPier < supports ? length * (nextPier + 0.5) / supports : Double.POSITIVE_INFINITY;
			if (pierAt <= end) {
				marks.add(pierAt);
				nextPier++;
			}
			int support = -1;
			for (double mark : marks) {
				if (mark - previous.s < 1E-6 || end - mark < 1E-6 && mark != end) continue;
				final Frame current = sample(mark);
				if (current == null) return new Plan(Failure.NOT_PARALLEL);
				final Failure reason = refine(frames, previous, current, 0);
				if (reason != null) return new Plan(reason);
				if (Math.abs(mark - pierAt) < 1E-6) support = frames.size() - 1;
				previous = current;
			}
			final StructureSpan span = new StructureSpan(settings, frames, length, support);
			if (!occupied.add(span.anchor)) return new Plan(Failure.TOO_TIGHT);
			result.add(span);
		}
		return new Plan(result);
	}

	@Nullable
	private Failure refine(List<Frame> frames, Frame a, Frame b, int depth) {
		if (frames.size() >= StructureSpan.MAX_FRAMES || depth > 10) return Failure.TOO_TIGHT;
		final Frame m = sample((a.s + b.s) / 2);
		if (m == null) return Failure.NOT_PARALLEL;
		final double turn = a.nx * b.nx + a.nz * b.nz;
		if (turn < 0.5) return Failure.TOO_TIGHT;
		final Frame line = a.lerp(b, 0.5);
		boolean split = turn < 0.997;
		for (int sign : new int[]{-1, 1}) {
			final Vector actual = m.point(sign * m.width(), 0);
			final Vector approx = line.point(sign * line.width(), 0);
			split |= Math.abs(actual.y - approx.y) > 0.0015 || actual.distanceTo(approx) > 0.015;
			// Reject folded inner edges rather than slicing across a hairpin.
			if (skew(a.point(sign * a.width(), 0), b.point(sign * b.width(), 0), new Vector(m.nz, 0, -m.nx)) <= 0) return Failure.TOO_TIGHT;
		}
		if (split && b.s - a.s > 0.0625) {
			final Failure left = refine(frames, a, m, depth + 1);
			return left == null ? refine(frames, m, b, depth + 1) : left;
		}
		frames.add(b);
		return null;
	}
}
