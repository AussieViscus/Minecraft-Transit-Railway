package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;

import javax.annotation.Nullable;
import java.util.*;

/** Read only on the simulation thread. Follow connected train rails without
 * turning back at switches. No direction-of-service restriction is needed
 * for overhead construction. */
final class OverheadPath {
	static final double MAX_DISTANCE = 2048;
	// Allow the lateral travel of a diagonal at the end of a full survey.
	static final double CROSSING_DISTANCE = MAX_DISTANCE + OverheadSupport.TRACK_CENTRES;
	static final int MAX_VISITS = 4096;
	final List<Edge> edges = new ArrayList<>();
	final double length;
	private final List<Double> reversals = new ArrayList<>();

	OverheadPath(Edge end) {
		length = end.distance;
		for (Edge edge = end; edge.previous != null; edge = edge.previous) {
			edges.add(edge);
		}
		Collections.reverse(edges);
		// A short S may have long straight tails and a node at its inflection.
		// Measure the reversal locally, over the length of a short crossover.
		for (int i = 0; i + 1 < edges.size(); i++) {
			final double d = edges.get(i).distance;
			final Vector approach = tangent(d - 6.5), exit = tangent(d + 6.5), corner = tangent(d);
			if (approach.x * exit.x + approach.z * exit.z > 0.98 && approach.x * corner.x + approach.z * corner.z < 0.55) reversals.add(d);
		}
	}

	Position start() {
		return edges.get(0).previous.pos;
	}

	Position end() {
		return edges.get(edges.size() - 1).pos;
	}

	OverheadPath reversed() {
		Edge edge = new Edge(end(), null, null);
		for (int i = edges.size() - 1; i >= 0; i--) {
			final Edge next = edges.get(i);
			edge = new Edge(next.previous.pos, edge, next.rail);
		}
		return new OverheadPath(edge);
	}

	boolean sharpReverse(double from, double to) {
		for (double d : reversals) if (d >= from && d <= to) return true;
		return false;
	}

	@Nullable
	static OverheadPath find(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to) {
		return find(graph, from, to, MAX_DISTANCE);
	}

	@Nullable
	static OverheadPath find(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to, double limit) {
		if (from.equals(to) || !graph.containsKey(from) || !graph.containsKey(to)) return null;
		final PriorityQueue<Edge> queue = new PriorityQueue<>(Comparator.comparingDouble(edge -> edge.distance));
		final Map<Position, EnumSet<Angle>> seen = new HashMap<>();
		queue.add(new Edge(from, null, null));
		for (int i = 0; i < MAX_VISITS && !queue.isEmpty(); i++) {
			final Edge edge = queue.remove();
			if (edge.pos.equals(to)) return new OverheadPath(edge);
			final Map<Position, Rail> exits = graph.get(edge.pos);
			if (exits == null) continue;
			final Angle heading = edge.rail == null ? null : edge.rail.getStartAngle(edge.pos).getOpposite();
			if (heading != null && !seen.computeIfAbsent(edge.pos, k -> EnumSet.noneOf(Angle.class)).add(heading)) continue;
			for (final Map.Entry<Position, Rail> entry : exits.entrySet()) {
				final Rail rail = entry.getValue();
				final Position other = entry.getKey();
				if (!train(rail) || other.equals(from) ||
						heading != null && heading != rail.getStartAngle(edge.pos)) continue;
				final Edge next = new Edge(other, edge, rail);
				if (next.distance > edge.distance && next.distance <= limit) {
					if (edge.previous == null && other.equals(to)) return new OverheadPath(next);
					queue.add(next);
				}
			}
		}
		return null;
	}

	// Rail position fields retain placement order. RailMath always
	// parameterises from the lexicographically lower endpoint.
	static boolean reverse(Rail rail, Position from) {
		return from.compareTo(rail.getPosition1()) > 0 || from.compareTo(rail.getPosition2()) > 0;
	}

	static boolean train(Rail rail) {
		return rail.getTransportMode() == TransportMode.TRAIN && rail.isValid();
	}

	Vector contact(double distance) {
		final Vector v = at(distance);
		final Vector t = tangent(distance);
		final double shift = registration(distance, v, -t.z, t.x);
		return v.add(-t.z * shift, OverheadSupport.CONTACT, t.x * shift);
	}

	Vector at(double d) {
		int lo = 0, hi = edges.size() - 1;
		while (lo < hi) {
			final int mid = (lo + hi) >>> 1;
			if (edges.get(mid).distance < d) lo = mid + 1;
			else hi = mid;
		}
		final Edge edge = edges.get(lo);
		return edge.rail.railMath.getPosition(Math.min(length, Math.max(0, d)) - edge.previous.distance, edge.reverse);
	}

	Vector tangent(double d) {
		final Edge edge = d <= 0 ? edges.get(0) : edges.get(edges.size() - 1);
		if (d <= 0 || d >= length) {
			final Angle heading = d <= 0 ? edge.rail.getStartAngle(edge.previous.pos) : edge.rail.getStartAngle(edge.pos).getOpposite();
			return new Vector(heading.cos, 0, heading.sin);
		}
		final Vector a = at(d - 0.025);
		final Vector b = at(d + 0.025);
		return new Vector(b.x - a.x, 0, b.z - a.z).normalize();
	}

	/** A neighbouring curve has a different length. Project the point onto
	 * the second alignment along the normal of the first, not by percentage. */
	double alongside(double fraction, Vector point, Vector tangent) {
		double distance = length * fraction;
		for (int i = 0; i < 8; i++) {
			final Vector other = at(distance);
			final double error = (point.x - other.x) * tangent.x + (point.z - other.z) * tangent.z;
			if (Math.abs(error) < 0.0001 || fraction == 0 || fraction == 1) return distance;
			distance = Math.max(0, Math.min(length, distance + error));
		}
		return distance;
	}

	/** On sharp bends the ends of the car swing out from the chord between
	 * its bogies. Use the measured curvature to register the wire towards
	 * the outside. Sample each side independently so a straight approach
	 * doesn't halve the measured curvature at the start of an arc. */
	double registration(double distance, Vector point, double nx, double nz) {
		final double h = 2.5;
		final double before = curvature(distance, -h, point, nx, nz);
		final double after = curvature(distance, h, point, nx, nz);
		// Blend opposite signs across a reverse curve.
		final double curvature = before * after < 0 ? before + after : Math.abs(before) > Math.abs(after) ? before : after;
		// The narrowest strip needs help below about 21 m radius. The
		// limit also keeps the wire in reach of the inboard HCMT strip.
		final double excess = Math.abs(curvature) - 1D / 21;
		return excess <= 0 ? 0 : -Math.copySign(Math.min(OverheadSupport.MAX_SHIFT, 12 * excess), curvature);
	}

	private double curvature(double distance, double step, Vector point, double nx, double nz) {
		final double h = step < 0 ? Math.max(step, -distance / 2) : Math.min(step, (length - distance) / 2);
		if (Math.abs(h) < 0.1) return 0;
		final Vector mid = at(distance + h);
		final Vector end = at(distance + h * 2);
		return ((end.x + point.x - 2 * mid.x) * nx + (end.z + point.z - 2 * mid.z) * nz) / (h * h);
	}

	static final class Edge {
		final Position pos;
		final Edge previous;
		final Rail rail;
		final double distance;
		final boolean reverse;

		Edge(Position pos, Edge previous, Rail rail) {
			this.pos = pos;
			this.previous = previous;
			this.rail = rail;
			distance = previous == null ? 0 : previous.distance + rail.railMath.getLength();
			reverse = previous != null && previous.pos.compareTo(pos) > 0;
		}
	}
}
