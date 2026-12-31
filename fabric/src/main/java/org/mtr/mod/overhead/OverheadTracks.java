package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Vector;

import javax.annotation.Nullable;
import java.util.*;

import static org.mtr.mod.overhead.OverheadSupport.*;

/** The selected through roads, ordered from one edge of the group to the
 * other. Chainages are measured on the same outer road for the whole run. */
final class OverheadTracks {
	// A six-block grid offset projects to 4.24 blocks after a 45° bend.
	// Allow for an extra block of rounding between two diagonal nodes.
	static final double MIN_ACROSS = TRACK_CENTRES / Math.sqrt(2) - 1;
	private static final double MIN_NORMAL = MIN_ACROSS / TRACK_CENTRES;
	final List<OverheadPath> paths;
	final OverheadPath first;
	private final double[] startSkew, endSkew;
	private final double startRun, endRun;

	OverheadTracks(List<OverheadPath> paths) {
		this.paths = paths;
		first = paths.get(0);
		startSkew = new double[paths.size()];
		endSkew = new double[paths.size()];
		double start = 0, end = 0;
		for (int i = 1; i < paths.size(); i++) {
			final OverheadPath path = paths.get(i);
			startSkew[i] = skew(first.at(0), path.at(0), first.tangent(0));
			endSkew[i] = skew(first.at(first.length), path.at(path.length), first.tangent(first.length));
			start = Math.max(start, Math.abs(startSkew[i]));
			end = Math.max(end, Math.abs(endSkew[i]));
		}
		// Give all lanes the same transition. Even the farthest road
		// must continue to advance while a staggered end comes into line.
		startRun = Math.max(OverheadLayout.SPAN, 3 * start);
		endRun = Math.max(OverheadLayout.SPAN, 3 * end);
	}

	private static double skew(Vector p, Vector other, Vector tangent) {
		return (other.x - p.x) * tangent.x + (other.z - p.z) * tangent.z;
	}

	/** Intersect the adjacent rail with the perpendicular to the running
	 * line. Only carry the node stagger near a tie-in, where a perpendicular
	 * can miss the end of the neighbouring rail altogether. */
	double distance(int lane, double d) {
		if (lane == 0) return d;
		final OverheadPath path = paths.get(lane);
		if (d <= 0) return 0;
		if (d >= first.length) return path.length;
		final double fraction = d / first.length;
		final double offset = startSkew[lane] * taper(d, startRun) + endSkew[lane] * taper(first.length - d, endRun);
		final Vector t = first.tangent(d);
		return path.alongside(fraction, first.at(d).add(t.x * offset, 0, t.z * offset), t);
	}

	private double taper(double distance, double run) {
		final double u = Math.max(0, 1 - distance / Math.min(run, first.length));
		return u * u * (3 - 2 * u);
	}

	/** Invert the projection for a switch on any of the other roads. */
	double primary(int lane, double along) {
		if (lane == 0 || along <= 0) return along;
		if (along >= paths.get(lane).length) return first.length;
		double low = 0, high = first.length;
		for (int i = 0; i < 30; i++) {
			final double mid = (low + high) / 2;
			if (distance(lane, mid) < along) low = mid;
			else high = mid;
		}
		return (low + high) / 2;
	}

	Kind gantry() {
		if (paths.size() == 3) return Kind.GANTRY_3;
		if (paths.size() != 4) return Kind.GANTRY;
		// Use the node spacing, not the shorter projection in a bend.
		double middle = 0, pairs = 0;
		for (boolean end : new boolean[]{false, true}) {
			final Vector a = endpoint(0, end), b = endpoint(1, end), c = endpoint(2, end), d = endpoint(3, end);
			middle += b.distanceTo(c);
			pairs += (a.distanceTo(b) + c.distanceTo(d)) / 2;
		}
		return middle >= 2 * TRACK_CENTRES + 1 && middle > pairs + 0.01 ? Kind.GANTRY_4_WIDE : Kind.GANTRY_4;
	}

	private Vector endpoint(int lane, boolean end) {
		final OverheadPath path = paths.get(lane);
		return path.at(end ? path.length : 0);
	}

	/** Look outwards one road at a time. Rounded or translated nodes
	 * need not lie on either end normal. A candidate must connect and
	 * remain on the requested side over the entire selected distance. */
	@Nullable
	static OverheadPath neighbour(Map<Position, ? extends Map<Position, Rail>> graph, OverheadPath track, int side) {
		final List<Node> starts = nearby(graph, track.start(), track.tangent(0), side);
		if (starts.isEmpty()) return null;
		final List<Node> ends = nearby(graph, track.end(), track.tangent(track.length), side);
		OverheadPath best = null;
		double score = Double.POSITIVE_INFINITY;
		for (Node start : starts) {
			for (Node end : ends) {
				final double cost = start.cost + end.cost;
				if (cost >= score || track.end().equals(start.pos) || track.start().equals(end.pos)) continue;
				final OverheadPath path = OverheadPath.find(graph, start.pos, end.pos);
				if (path != null && new OverheadTracks(Arrays.asList(track, path)).aligned(side)) {
					best = path;
					score = cost;
				}
			}
		}
		return best;
	}

	private static List<Node> nearby(Map<Position, ? extends Map<Position, Rail>> graph, Position node, Vector t, int side) {
		final List<Node> nodes = new ArrayList<>();
		// Bounded grid lookup independent of the railway network size.
		for (int x = -7; x <= 7; x++) {
			for (int z = -7; z <= 7; z++) {
				final double width = Math.hypot(x, z);
				final double across = (z * t.x - x * t.z) * side;
				if (Math.abs(width - TRACK_CENTRES) > 1.25 || across < MIN_ACROSS || across < width * MIN_NORMAL) continue;
				final Position other = node.offset(x, 0, z);
				if (graph.containsKey(other)) nodes.add(new Node(other, Math.abs(width - TRACK_CENTRES) + Math.abs(x * t.x + z * t.z)));
			}
		}
		nodes.sort(Comparator.comparingDouble(n -> n.cost));
		return nodes;
	}

	private boolean aligned(int side) {
		final OverheadPath other = paths.get(1);
		final int samples = (int) Math.ceil(Math.max(first.length, other.length) / 4);
		for (int i = 0; i <= samples; i++) {
			final double d = first.length * i / samples;
			final double along = distance(1, d);
			final Vector a = first.at(d), b = other.at(along);
			final Vector t = first.tangent(d), u = other.tangent(along);
			final double x = b.x - a.x, z = b.z - a.z;
			if (Math.abs(a.y - b.y) > 0.8 || !validGap((z * t.x - x * t.z) * side) ||
					t.x * u.x + t.z * u.z < 0.9) return false;
		}
		return true;
	}

	private static final class Node {
		final Position pos;
		final double cost;

		Node(Position pos, double cost) {
			this.pos = pos;
			this.cost = cost;
		}
	}
}
