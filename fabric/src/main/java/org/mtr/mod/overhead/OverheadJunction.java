package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadLayout.Failure;
import org.mtr.mod.overhead.OverheadLayout.Plan;
import org.mtr.mod.overhead.OverheadLayout.Span;
import org.mtr.mod.overhead.OverheadPath.Edge;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.DoubleUnaryOperator;

import static org.mtr.mod.overhead.OverheadSupport.*;

/** Separates wire registration from support placement. Keep the usual
 * 20 m survey outside points, then span the fouled area from safe feet.
 * Nothing in this class reads blocks or modifies the railway graph. */
final class OverheadJunction {
	static final double MAX_OPEN = 50;
	// Older versions divided short turnouts into equal bays. Beyond
	// this length they built only the two through roads at normal 20 m
	// intervals. Match those feet on upgrade, including the short tail.
	private static final double LEGACY_EQUAL_BAYS = 144;
	private static final double EPS = 0.02;
	private final OverheadPath track;
	private final OverheadTracks tracks;
	private final boolean single;
	private final OverheadClearance clearance;
	private final NavigableSet<Double> cuts = new TreeSet<>();
	private final List<Range> open = new ArrayList<>();
	private final List<Range> turnouts = new ArrayList<>();
	private final List<Crossover> diagonals = new ArrayList<>();
	private final List<Station> stations = new ArrayList<>();
	private final Map<OverheadSupport, Integer> arms = new IdentityHashMap<>();
	private boolean tooTight;
	private final List<Span> spans = new ArrayList<>();
	private final List<List<OverheadSupport>> runs = new ArrayList<>();
	private final Set<Position> feet = new HashSet<>();
	private boolean junction;

	OverheadJunction(Map<Position, ? extends Map<Position, Rail>> graph, OverheadTracks tracks) {
		this.tracks = tracks;
		track = tracks.first;
		single = tracks.paths.size() == 1;
		cuts.add(0D);
		cuts.add(track.length);
		Map<Position, Double> first = survey(graph, track, DoubleUnaryOperator.identity());
		for (int i = 1; i < tracks.paths.size(); i++) {
			final int lane = i;
			final Map<Position, Double> second = survey(graph, tracks.paths.get(i), d -> tracks.primary(lane, d));
			crossovers(graph, first, second, i - 1);
			first = second;
		}
		clearance = new OverheadClearance(graph, tracks.paths);
	}

	// Only follow physical connections between consecutive selected roads.
	// Unselected turnouts and sidings still participate in clearance checks.
	private void crossovers(Map<Position, ? extends Map<Position, Rail>> graph, Map<Position, Double> first, Map<Position, Double> second, int lane) {
		for (Map.Entry<Position, Double> vertex : first.entrySet()) {
			final Position node = vertex.getKey();
			for (Map.Entry<Position, Rail> exit : graph.get(node).entrySet()) {
				if (first.containsKey(exit.getKey()) || !OverheadPath.train(exit.getValue())) continue;
				final Edge edge = new Edge(exit.getKey(), new Edge(node, null, null), exit.getValue());
				final OverheadPath path = crossing(graph, edge, first, second);
				if (path == null) continue;
				final double start = vertex.getValue();
				final double end = second.get(path.end());
				if (!betweenRoads(path, start, end, lane)) continue;
				junction = true;
				cut(start);
				cut(end);
				diagonals.add(new Crossover(path, start, end));
				open.add(new Range(start, end));
			}
		}
	}

	private Map<Position, Double> survey(Map<Position, ? extends Map<Position, Rail>> graph, OverheadPath path, DoubleUnaryOperator primary) {
		final Map<Position, Double> nodes = new LinkedHashMap<>();
		nodes.put(path.edges.get(0).previous.pos, 0D);
		Edge entry = null;
		for (Edge edge : path.edges) {
			final double start = nodes.get(edge.previous.pos);
			final double end = primary.applyAsDouble(edge.distance);
			nodes.put(edge.pos, end);
			final boolean a = switchAt(graph, edge.previous.pos, edge.rail);
			final boolean b = switchAt(graph, edge.pos, edge.rail);
			if (!a && !b) continue;
			junction = true;
			if (a) cut(start);
			if (b) cut(end);
			if (single && turns(graph, edge)) {
				if (a) entry = edge;
				if (shortReverse(edge, edge) || b && entry != null && shortReverse(entry, edge)) tooTight = true;
				if (b && entry != null) {
					// Include a long connector between two selected switch legs.
					if (entry != edge && end - entry.previous.distance <= OverheadPath.MAX_DISTANCE) turnouts.add(new Range(entry.previous.distance, end));
					entry = null;
				}
				// A split S-curve often has a short connector at its midpoint.
				// Keep that point for registration, not as another support.
				final Range range = new Range(a ? start : Math.max(0, end - MAX_OPEN), b ? end : Math.min(path.length, start + MAX_OPEN));
				open.add(range);
				turnouts.add(range);
			}
		}
		return nodes;
	}

	private static boolean switchAt(Map<Position, ? extends Map<Position, Rail>> graph, Position node, Rail incoming) {
		final Angle angle = incoming.getStartAngle(node);
		for (Rail other : graph.get(node).values()) {
			if (other != incoming && OverheadPath.train(other) && other.getStartAngle(node) == angle) return true;
		}
		return false;
	}

	/** Look at connectivity at both ends. On a shallow return the adjacent
	 * rail can end at another node before there is measurable divergence. */
	static boolean switchEnds(Map<Position, ? extends Map<Position, Rail>> graph, OverheadPath path) {
		final Edge first = path.edges.get(0), last = path.edges.get(path.edges.size() - 1);
		return switchAt(graph, first.previous.pos, first.rail) && switchAt(graph, last.pos, last.rail);
	}

	static boolean diverges(Map<Position, ? extends Map<Position, Rail>> graph, OverheadPath path) {
		for (Edge edge : path.edges) if (turns(graph, edge)) return true;
		return false;
	}

	private static boolean turns(Map<Position, ? extends Map<Position, Rail>> graph, Edge edge) {
		for (Position node : new Position[]{edge.previous.pos, edge.pos}) {
			if (!switchAt(graph, node, edge.rail)) continue;
			final Angle heading = edge.rail.getStartAngle(node);
			for (Rail other : graph.get(node).values()) {
				if (other == edge.rail || !OverheadPath.train(other) || other.getStartAngle(node) != heading) continue;
				final double length = Math.min(other.railMath.getLength(), edge.rail.railMath.getLength());
				for (double d = Math.min(18, length); ; d = Math.min(length, d + 12)) {
					final double difference = deviation(edge.rail, node, heading, d) - deviation(other, node, heading, d);
					if (difference > 0.05) return true;
					if (difference < -0.05 || d >= length || d >= OverheadPath.MAX_DISTANCE) break;
				}
			}
		}
		return false;
	}

	private static double deviation(Rail rail, Position node, Angle t, double d) {
		final Vector p = rail.railMath.getPosition(d, OverheadPath.reverse(rail, node));
		return Math.abs((p.x - node.getX() - 0.5) * t.sin - (p.z - node.getZ() - 0.5) * t.cos);
	}

	@Nullable
	private static OverheadPath crossing(Map<Position, ? extends Map<Position, Rail>> graph, Edge edge,
			Map<Position, Double> first, Map<Position, Double> second) {
		// The joining curve may be slightly longer than a 2,048 m through
		// road. Keep the distance and traversal budgets independent, and
		// stop immediately on a cycle or an ambiguous choice.
		final Set<Position> seen = new HashSet<>();
		for (int i = 0; i < OverheadPath.MAX_VISITS && edge.distance <= OverheadPath.CROSSING_DISTANCE; i++) {
			if (second.containsKey(edge.pos)) return new OverheadPath(edge);
			if (first.containsKey(edge.pos) || !seen.add(edge.pos)) break;
			final Map<Position, Rail> exits = graph.get(edge.pos);
			if (exits == null) break;
			final Angle heading = edge.rail.getStartAngle(edge.pos).getOpposite();
			Edge next = null;
			for (Map.Entry<Position, Rail> exit : exits.entrySet()) {
				final Rail rail = exit.getValue();
				if (rail == edge.rail || !OverheadPath.train(rail) || rail.getStartAngle(edge.pos) != heading) continue;
				if (next != null) return null; // Ambiguous further turnout
				next = new Edge(exit.getKey(), edge, rail);
			}
			if (next == null) break;
			edge = next;
		}
		return null;
	}

	/** Even the outgoing straight must catch a rigid car's collector.
	 * On a six-block change of road below eight blocks of forward travel
	 * the X'Trapolis can still miss it several metres after the points. */
	private static boolean shortReverse(Edge first, Edge last) {
		final Position start = first.previous.pos;
		final Angle t = first.rail.getStartAngle(start);
		if (last.rail.getStartAngle(last.pos) != t.getOpposite()) return false;
		final double x = last.pos.getX() - start.getX(), z = last.pos.getZ() - start.getZ();
		final double across = Math.abs(x * t.sin - z * t.cos);
		final double run = Math.abs(x * t.cos + z * t.sin);
		return across > 4.5 && run < 1.32 * across;
	}

	private boolean betweenRoads(OverheadPath path, double start, double end, int lane) {
		final OverheadPath road = tracks.paths.get(lane);
		start = tracks.distance(lane, start);
		end = tracks.distance(lane, end);
		final double sign = Math.signum(end - start);
		final Edge first = path.edges.get(0), last = path.edges.get(path.edges.size() - 1);
		if (shortReverse(first, last)) {
			final Vector t = road.tangent(start);
			final Angle heading = first.rail.getStartAngle(first.previous.pos);
			if (sign * (t.x * heading.cos + t.z * heading.sin) > 0.96) tooTight = true;
			return false;
		}
		if (sign == 0 || path.length > Math.abs(end - start) * 1.35 + 3) return false;
		for (int i = 0; i <= Math.ceil(path.length / 2); i++) {
			final double fraction = i / Math.ceil(path.length / 2);
			final double d = start + (end - start) * fraction;
			final Vector t = road.tangent(d);
			final Vector s = path.tangent(path.length * fraction);
			final Vector p = road.at(d), q = path.at(path.length * fraction);
			if (sign * (t.x * s.x + t.z * s.z) < (fraction == 0 || fraction == 1 ? 0.96 : 0.15) ||
					Math.abs(p.y - q.y) > 1.2 || p.distanceTo(q) > TRACK_CENTRES + 2) return false;
		}
		return true;
	}

	private double cut(double d) {
		final Double near = cuts.ceiling(d - EPS);
		if (near != null && near < d + EPS) return near;
		cuts.add(d);
		return d;
	}

	double next(double distance) {
		final Double end = cuts.higher(distance + 1E-6);
		return end == null ? track.length : end;
	}

	/** A short selected turnout gets a shaped wire between its two anchors.
	 * Its curves don't have to fit a straight chord between intermediate poles. */
	boolean turnoutBay(double start, double length) {
		if (turnouts.isEmpty() || length > MAX_OPEN || !required(start)) return false;
		for (Range range : turnouts) if (range.inside(start + length / 2)) return true;
		return false;
	}

	boolean sharedBay(double start, double length, Mode mode) {
		if (mode != Mode.GANTRY && mode != Mode.OUTSIDE) return false;
		for (Crossover crossing : diagonals) {
			if (crossing.path.length <= LEGACY_EQUAL_BAYS && crossing.range.inside(start + length / 2)) return true;
		}
		return false;
	}

	private boolean required(double d) {
		final Double near = cuts.ceiling(d - 1E-5);
		return near != null && Math.abs(near - d) < 1E-5;
	}

	Plan assemble(List<OverheadSupport> first, List<OverheadSupport> second, List<Double> distances, boolean reverse) {
		if (tooTight) return new Plan(Failure.TOO_TIGHT);
		if (clearance.full || diagonals.size() > 128) return new Plan(Failure.TOO_LONG);
		final List<Integer> retained = new ArrayList<>();
		for (int i = 0; i < distances.size(); i++) {
			final double d = distances.get(i);
			if (!required(d)) {
				final double previous = distances.get(retained.get(retained.size() - 1));
				boolean skip = !clearance.clear(first.get(i), !junction) || !second.isEmpty() && !clearance.clear(second.get(i), !junction);
				// Keep clear through portals and outside rows on their normal
				// spacing. They can carry the diagonal with a second arm.
				if (first.get(i).kind == Kind.CENTRE || single) {
					for (Range range : open) if (range.inside(d)) skip = true;
				}
				if (single) {
					// Leave room for a centred pair of wires either side of a
					// sharp inflection. Keep the last clear site before it.
					if (track.sharpReverse(d - 6.5, d + 6.5)) skip = true;
					else if (track.sharpReverse(d, distances.get(i + 1) + 6.5) && d - previous >= 18) skip = false;
				}
				if (skip && canSpan(first, second, distances, retained.get(retained.size() - 1), i + 1)) continue;
			}
			retained.add(i);
		}
		// If an outside mast is trapped between two turnouts, replace
		// just this pair of feet with a single shared support. The same
		// object marks the transition in both rows.
		if (!second.isEmpty()) {
			for (int i : retained) {
				final OverheadSupport left = first.get(i), right = second.get(i);
				final OverheadSupport a = clearance.safe(left), b = clearance.safe(right);
				if (a != null && b != null && !a.block.equals(b.block)) continue;
				final Vector p = left.alignment(0).add(0, -CONTACT, 0), q = right.alignment(0).add(0, -CONTACT, 0);
				final OverheadSupport centre = new OverheadSupport(Kind.CENTRE, Vector.getAverage(p, q), left.dx, left.dz,
						Math.hypot(q.x - p.x, q.z - p.z), q.y - p.y, left.shift0, right.shift0);
				final OverheadSupport shared = clearance.safe(centre);
				if (shared == null) continue;
				first.set(i, shared);
				second.set(i, shared);
			}
		}
		// On very tight inside curves two adjacent trusses can round into
		// the same block even when the actual steel clears both trains.
		// Preserve end sockets and turn the intervening clamp into a bend.
		for (int i = 1; i < retained.size(); i++) {
			final int a = retained.get(i - 1), b = retained.get(i);
			if (!overlap(first.get(a), first.get(b)) && (second.isEmpty() || !overlap(second.get(a), second.get(b)))) continue;
			if (!required(distances.get(b))) retained.remove(i--);
			else if (!required(distances.get(a))) {
				retained.remove(i - 1);
				i = Math.max(0, i - 2);
			} else return new Plan(Failure.NO_CLEARANCE);
		}
		if (!row(first, retained, distances, reverse, false) || !second.isEmpty() && !row(second, retained, distances, reverse, true)) {
			return new Plan(Failure.NO_CLEARANCE);
		}
		for (Crossover crossing : diagonals) {
			if (!bridge(crossing)) return new Plan(Failure.NO_CLEARANCE);
		}
		return new Plan(runs, spans, clearance);
	}

	/** Look ahead to an actual usable site. A nominal station in the middle
	 * of the points can be unbuildable even with the longest cantilever. */
	private boolean canSpan(List<OverheadSupport> first, List<OverheadSupport> second, List<Double> distances, int last, int next) {
		for (int i = next; i < distances.size(); i++) {
			final double d = distances.get(i);
			if (d - distances.get(last) > MAX_OPEN) break;
			if (!required(d) && single && track.sharpReverse(d - 6.5, d + 6.5)) continue;
			// On a skewed truss the clear leg may be several tracks away
			// from its nominal position. Keep an intermediate site if a
			// longer bay would put either actual root out of linking range.
			if (canLink(first, last, i) && (second.isEmpty() || canLink(second, last, i))) return true;
			if (required(d)) break;
		}
		return false;
	}

	private boolean canLink(List<OverheadSupport> row, int last, int next) {
		final OverheadSupport a = clearance.safe(row.get(last)), b = clearance.safe(row.get(next));
		return a != null && b != null && a.foot.distanceTo(b.foot) <= MAX_LINK - 2;
	}

	private boolean overlap(OverheadSupport a, OverheadSupport b) {
		if (a.wire(0).distanceTo(b.wire(0)) > 16 && !a.kind.paired()) return false;
		final OverheadSupport first = clearance.safe(a), second = clearance.safe(b);
		if (first == null || second == null) return true;
		if (first.block.equals(second.block)) return true;
		if (!first.kind.isGantry() && !second.kind.isGantry()) return false;
		final Set<Position> occupied = new HashSet<>();
		occupied.add(first.block);
		for (Section section : first.sections()) occupied.add(section.position);
		if (occupied.contains(second.block)) return true;
		for (Section section : second.sections()) if (occupied.contains(section.position)) return true;
		return false;
	}

	private boolean row(List<OverheadSupport> raw, List<Integer> retained, List<Double> distances, boolean reverse, boolean second) {
		final List<OverheadSupport> row = new ArrayList<>();
		int previous = -1;
		OverheadSupport last = null;
		for (int i : retained) {
			OverheadSupport requested = raw.get(i);
			if (!turnouts.isEmpty() && requested.shift0 != 0 && branch(distances.get(i))) {
				requested = new OverheadSupport(requested.kind, requested.foot, requested.dx, requested.dz, requested.spacing, requested.rise);
			}
			final boolean shared = second && requested.kind.paired();
			final OverheadSupport support = shared ? requested : available(requested);
			if (support == null) return false;
			// The primary row already linked both through lanes between
			// consecutive shared sites. At a transition each outside mast
			// still needs a link to the registration on its own rail.
			if (last != null && !(shared && last.kind.paired())) {
				if (last.foot.distanceTo(support.foot) > MAX_LINK) return false;
				final double start = distances.get(previous), end = distances.get(i);
				final boolean merged = i > previous + 1;
				int links = 0;
				// A skewed beam can put the nearer clamp over the wrong rail.
				// Match both ends against the same surveyed path instead.
				for (int lane = 0; lane < tracks.paths.size(); lane++) {
					final OverheadPath path = tracks.paths.get(lane);
					final double from = tracks.distance(lane, start), to = tracks.distance(lane, end);
					final int a = registration(last, path.at(from)), b = registration(support, path.at(to));
					if (a < 0 || b < 0) continue;
					final Vector origin = last.wire(a), target = support.wire(b);
					final OverheadWire wire;
					if (branch((start + end) / 2)) wire = shape(path, from, to, origin, target, true);
					else wire = merged ? shape(path, from, to, origin, target, false) : OverheadWire.STRAIGHT;
					spans.add(new Span(last, a, support, b, wire));
					links++;
				}
				if (links != Math.min(last.kind.lanes, support.kind.lanes)) return false;
			}
			if (!shared) {
				stations.add(new Station(distances.get(i), support));
				row.add(support);
			}
			last = support;
			previous = i;
		}
		if (reverse) Collections.reverse(row);
		if (!row.isEmpty()) runs.add(Collections.unmodifiableList(row));
		return true;
	}

	private static int registration(OverheadSupport support, Vector rail) {
		final Vector contact = rail.add(0, CONTACT, 0);
		final int lane = support.laneAt(contact);
		return support.alignment(lane).distanceTo(contact) < 0.16 ? lane : -1;
	}

	private boolean branch(double d) {
		for (Range range : turnouts) if (d >= range.from - EPS && d <= range.to + EPS) return true;
		return false;
	}

	@Nullable
	private OverheadSupport available(OverheadSupport requested) {
		final OverheadSupport safe = clearance.safe(requested);
		if (safe == null) return null;
		if (feet.add(safe.block)) return safe;
		// Both outside rows must not try to claim the same median block.
		if (requested.kind.paired()) return null;
		for (double reach = OFFSET; reach <= MAX_REACH; reach += 0.5) {
			for (Kind kind : new Kind[]{Kind.LEFT, Kind.RIGHT}) {
				final OverheadSupport other = requested.setback(kind, reach);
				if (clearance.clear(other) && feet.add(other.block)) return other;
			}
		}
		return null;
	}

	@Nullable
	private OverheadSupport anchor(Vector point) {
		for (List<OverheadSupport> run : runs) {
			for (OverheadSupport support : run) {
				if (support.alignment(support.laneAt(point)).distanceTo(point) < 0.16) return support;
			}
		}
		return null;
	}

	/** A second arm faces the same side as its through arm. Put the
	 * turnout suspension on the other face of the mast or truss, and aim
	 * the clamp along the actual turnout tangent at that location. */
	@Nullable
	private Pickup registration(Crossover crossing, Station station) {
		final OverheadSupport host = station.support;
		if (arms.getOrDefault(host, 0) >= host.kind.limit() - host.kind.firstArm()) return null;
		final OverheadPath path = crossing.path;
		final double fraction = (station.distance - crossing.start) / (crossing.end - crossing.start);
		final Vector axis = new Vector(host.dz, 0, -host.dx);
		final Vector tangent = path.tangent(path.length * fraction);
		final double sign = tangent.x * axis.x + tangent.z * axis.z < 0 ? -1 : 1;
		final Vector along = new Vector(sign * axis.x, 0, sign * axis.z);
		final double direction = Math.abs(host.dx) >= Math.abs(host.dz) ? Math.signum(tangent.x) : Math.signum(tangent.z);
		final double setback = direction < 0 ? -0.88 : 0.88;
		final double d = path.alongside(fraction, host.foot.add(along.x * setback, 0, along.z * setback), along);
		if (d < 2 || path.length - d < 2 || path.sharpReverse(d - 6.5, d + 6.5)) return null;
		final Vector point = path.at(d).add(0, CONTACT, 0);
		final Vector t = path.tangent(d);
		final OverheadContact contact = new OverheadContact(point, Math.atan2(t.z, t.x));
		if (!contact.fits(host)) return null;
		final int lane = host.laneAt(point);
		final double separation = Math.abs(contact.across(host) - host.across(lane));
		if (separation < 0.32 && path.length <= MAX_OPEN) return null;
		// Only add hardware for a constrained branch. A normal mast on
		// either side would have to clear both the running and diverging cars.
		final Vector p = path.at(d);
		final OverheadSupport left = new OverheadSupport(Kind.LEFT, p.add(t.z * OFFSET, 0, -t.x * OFFSET), -t.z, t.x, TRACK_CENTRES, 0);
		if (path.length <= MAX_OPEN && (clearance.clear(left) || clearance.clear(left.setback(Kind.RIGHT, OFFSET)))) return null;
		return new Pickup(host, lane, contact, d);
	}

	private boolean bridge(Crossover crossing) {
		final OverheadPath path = crossing.path;
		final Vector start = path.at(0).add(0, CONTACT, 0), end = path.at(path.length).add(0, CONTACT, 0);
		final OverheadSupport first = anchor(start), last = anchor(end);
		if (first == null || last == null || first == last) return false;
		final Map<Double, Pickup> byStation = new TreeMap<>();
		for (Station station : stations) {
			if (!crossing.range.inside(station.distance)) continue;
			final Pickup pickup = registration(crossing, station);
			if (pickup == null) continue;
			final Pickup old = byStation.get(station.distance);
			if (old == null || pickup.cost() < old.cost() - EPS ||
					Math.abs(pickup.cost() - old.cost()) <= EPS && pickup.host.block.compareTo(old.host.block) < 0) {
				byStation.put(station.distance, pickup);
			}
		}
		final List<Pickup> points = new ArrayList<>(byStation.values());
		points.sort(Comparator.comparingDouble(p -> p.d));
		points.add(new Pickup(last, last.laneAt(end), null, path.length));
		Pickup previous = new Pickup(first, first.laneAt(start), null, 0);
		final List<OverheadSupport> extra = new ArrayList<>();
		for (Pickup next : points) {
			final int count = next.d - previous.d <= MAX_OPEN + 5 && previous.host.foot.distanceTo(next.host.foot) <= MAX_LINK ?
					1 : (int) Math.ceil((next.d - previous.d) / MAX_OPEN);
			final double step = (next.d - previous.d) / count;
			for (int i = 1; i < count; i++) {
				// Long unsupported stretches still need a safe anchorage.
				final Pickup anchor = intermediate(path, next.d - step * (count - i), previous.d, next.d);
				if (anchor == null) return false;
				extra.add(anchor.host);
				branchSpan(path, previous, anchor);
				previous = anchor;
			}
			if (next.contact != null) arms.merge(next.host, 1, Integer::sum);
			branchSpan(path, previous, next);
			previous = next;
		}
		if (!extra.isEmpty()) runs.add(Collections.unmodifiableList(extra));
		return true;
	}

	/** A long change of road can have an especially sharp reverse curve
	 * exactly halfway along it. Search the shoulders of the bend before
	 * giving up. Leave room for both the neighbouring structures and wires. */
	@Nullable
	private Pickup intermediate(OverheadPath path, double ideal, double start, double end) {
		for (int i = 0; i <= 28; i++) {
			final double d = ideal + (i % 2 == 0 ? i / 2 : -(i + 1) / 2);
			if (d - start < 5 || d - start > MAX_OPEN + 5 || end - d < 5 || path.sharpReverse(d - 7, d + 7)) continue;
			final Vector p = path.at(d), t = path.tangent(d);
			boolean occupied = false;
			for (Station station : stations) {
				final OverheadSupport host = station.support;
				if (Math.abs((host.foot.x - p.x) * host.dz - (host.foot.z - p.z) * host.dx) < 1.8) {
					occupied = true;
					break;
				}
			}
			if (occupied) continue;
			final OverheadSupport support = available(new OverheadSupport(Kind.LEFT, p.add(t.z * OFFSET, 0, -t.x * OFFSET), -t.z, t.x, TRACK_CENTRES, 0));
			if (support != null) return new Pickup(support, 0, null, d);
		}
		return null;
	}

	private void branchSpan(OverheadPath path, Pickup a, Pickup b) {
		final OverheadWire wire = shape(path, a.d, b.d, a.point(), b.point(), true);
		spans.add(new Span(a.host, a.lane, a.contact, b.host, b.lane, b.contact, wire));
	}

	private static final class Station {
		final double distance;
		final OverheadSupport support;

		Station(double distance, OverheadSupport support) {
			this.distance = distance;
			this.support = support;
		}
	}

	private static final class Crossover {
		final OverheadPath path;
		final double start, end;
		final Range range;

		Crossover(OverheadPath path, double start, double end) {
			this.path = path;
			this.start = start;
			this.end = end;
			range = new Range(start, end);
		}
	}

	private static final class Pickup {
		final OverheadSupport host;
		final int lane;
		@Nullable final OverheadContact contact;
		final double d;

		Pickup(OverheadSupport host, int lane, @Nullable OverheadContact contact, double d) {
			this.host = host;
			this.lane = lane;
			this.contact = contact;
			this.d = d;
		}

		Vector point() {
			return contact == null ? host.wire(lane) : contact.point;
		}

		double cost() {
			return point().distanceTo(host.wire(lane));
		}
	}

	/** Simplify dense registration samples. Preserve grade independently
	 * from plan curvature and never introduce a support at a virtual bend. */
	private static OverheadWire shape(OverheadPath path, double from, double to, Vector a, Vector b, boolean branch) {
		final Vector t = path.tangent(from), end = path.tangent(to);
		final double across = Math.abs((b.x - a.x) * t.z - (b.z - a.z) * t.x);
		final double run = Math.abs((b.x - a.x) * t.x + (b.z - a.z) * t.z);
		// Across a very short change of road the leading and trailing
		// collector trajectories separate. A short pair off a common
		// messenger converges to the same clamp at each switch.
		final boolean split = branch && path.sharpReverse(from, to);
		final boolean tight = split || branch && across > 4.5 && run < 11.8 && t.x * end.x + t.z * end.z > 0.98;
		final double spread = tight ? Math.min(0.40, Math.max(split ? 0.35 : 0, 0.12 + 0.09 * (11 - run))) : 0;
		final int samples = (int) Math.ceil((to - from) * (split ? 2 : 1));
		final int count = Math.min(OverheadWire.MAX_KNOTS + 1, Math.max(tight ? 24 : 2, samples));
		final Vector[] points = new Vector[count + 1];
		points[0] = a;
		points[count] = b;
		for (int i = 1; i < count; i++) {
			final double d = from + (to - from) * i / count;
			// The outswing correction on a sustained arc would abruptly
			// reverse at the inflection of a short crossover. Keep its wire
			// centred through the reverse curves and both shared clamps.
			points[i] = branch ? path.at(d).add(0, CONTACT, 0) : path.contact(d);
		}
		// Equal errors on opposite halves of an S-bend must break ties
		// identically when the same two roads are surveyed in reverse.
		final boolean reverse = blockAt(a).compareTo(blockAt(b)) > 0;
		if (reverse) Collections.reverse(Arrays.asList(points));
		final List<Vector> knots = new ArrayList<>();
		if (tight) knots.addAll(Arrays.asList(points).subList(1, count));
		else simplify(points, 0, count, knots);
		if (reverse) Collections.reverse(knots);
		return OverheadWire.between(knots, branch, spread);
	}

	private static void simplify(Vector[] points, int left, int right, List<Vector> knots) {
		final Vector a = points[left], b = points[right];
		int split = -1;
		double worst = 1;
		for (int i = left + 1; i < right; i++) {
			final double t = (double) (i - left) / (right - left);
			final Vector p = points[i];
			final double e = Math.max(Math.hypot(a.x + (b.x - a.x) * t - p.x, a.z + (b.z - a.z) * t - p.z) / 0.034,
					Math.abs(a.y + (b.y - a.y) * t - p.y) / 0.008);
			if (e > worst + 1E-6) {
				worst = e;
				split = i;
			}
		}
		if (split < 0) return;
		simplify(points, left, split, knots);
		knots.add(points[split]);
		simplify(points, split, right, knots);
	}

	private static final class Range {
		final double from, to;
		Range(double a, double b) {
			from = Math.min(a, b);
			to = Math.max(a, b);
		}

		boolean inside(double d) {
			return d > from + EPS && d < to - EPS;
		}
	}
}
