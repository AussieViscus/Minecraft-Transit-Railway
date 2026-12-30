package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport.Kind;

import static org.mtr.mod.overhead.OverheadSupport.MAX_REACH;
import static org.mtr.mod.overhead.OverheadSupport.OFFSET;

import javax.annotation.Nullable;
import java.util.*;

/** Fixed snapshot of nearby train movements, assembled on the simulation
 * thread. Only the numeric envelope crosses over to the world edit. */
final class OverheadClearance {
	private static final double BOGIE = 8.16;
	private static final int MAX_POSES = 150000;
	private static final int GRID = 16;
	private final Map<Long, List<Body>> cells = new HashMap<>();
	private final Set<Long> corridor = new HashSet<>();
	private double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
	private double maxX = -minX, maxY = maxX, maxZ = maxX;
	private int count;
	private final boolean paired;
	boolean full;

	OverheadClearance(Map<Position, ? extends Map<Position, Rail>> graph, OverheadPath track, @Nullable OverheadPath adjacent) {
		this(graph, adjacent == null ? Collections.singletonList(track) : Arrays.asList(track, adjacent));
	}

	OverheadClearance(Map<Position, ? extends Map<Position, Rail>> graph, List<OverheadPath> paths) {
		paired = paths.size() > 1;
		final Set<Rail> running = new HashSet<>();
		for (OverheadPath path : paths) include(path, running);
		// Inspect physical rails, including unconnected crossings with both
		// endpoints outside this survey. Never use a bounding box as the
		// final collision test on a curve or grade.
		for (Map.Entry<Position, ? extends Map<Position, Rail>> entry : graph.entrySet()) {
			final Position start = entry.getKey();
			for (Map.Entry<Position, Rail> exit : entry.getValue().entrySet()) {
				final Position end = exit.getKey();
				if (start.compareTo(end) >= 0) continue;
				final Rail rail = exit.getValue();
				final RailMath math = rail.railMath;
				if (math.maxX < minX || math.minX > maxX || math.maxZ < minZ || math.minZ > maxZ ||
						math.maxY < minY || math.minY > maxY || !OverheadPath.train(rail)) continue;
				sweep(graph, rail, start, end, running.contains(rail));
				if (full) return;
			}
		}
	}

	private void include(OverheadPath path, Set<Rail> running) {
		for (OverheadPath.Edge edge : path.edges) running.add(edge.rail);
		for (int i = 0; i <= Math.ceil(path.length / 8); i++) {
			final Vector point = path.at(8D * i);
			minX = Math.min(minX, point.x - 36);
			minY = Math.min(minY, point.y - 12);
			minZ = Math.min(minZ, point.z - 36);
			maxX = Math.max(maxX, point.x + 36);
			maxY = Math.max(maxY, point.y + 16);
			maxZ = Math.max(maxZ, point.z + 36);
			final int x = cell(point.x), z = cell(point.z);
			for (int a = x - 2; a <= x + 2; a++) {
				for (int b = z - 2; b <= z + 2; b++) corridor.add(key(a, b));
			}
		}
	}

	private static int cell(double n) {
		return (int) Math.floor(n / GRID);
	}

	private static long key(int x, int z) {
		return (long) x << 32 | z & 0xffffffffL;
	}

	private void sweep(Map<Position, ? extends Map<Position, Rail>> graph, Rail rail, Position start, Position end, boolean nominal) {
		final double length = rail.railMath.getLength();
		final List<Vector> front = new ArrayList<>(), rear = new ArrayList<>();
		// Skip entire distant stretches of a long rail using arc distance.
		// In the survey corridor, sample a car every half block.
		for (double d = 0; ; d = Math.min(d + 0.5, length)) {
			final Vector p = rail.railMath.getPosition(d, false);
			final double away = Math.max(Math.max(minX - p.x, p.x - maxX), Math.max(minZ - p.z, p.z - maxZ));
			if (away > 1) {
				d += Math.max(0, away - 1);
			} else if (corridor.contains(key(cell(p.x), cell(p.z)))) {
				front.clear();
				rear.clear();
				bogie(graph, rail, end, length - d - BOGIE, front, 0);
				bogie(graph, rail, start, d - BOGIE, rear, 0);
				for (Vector a : rear) {
					for (Vector b : front) {
						if (++count > MAX_POSES || full) {
							full = true;
							return;
						}
						final Body body = new Body(a, b, nominal);
						cells.computeIfAbsent(key(cell(body.x), cell(body.z)), unused -> new ArrayList<>()).add(body);
					}
				}
			}
			if (d >= length) return;
		}
	}

	// At a turnout the bogies can be on two different edges. Follow each
	// compatible exit, including short rail links between successive points.
	private void bogie(Map<Position, ? extends Map<Position, Rail>> graph, Rail rail, Position node, double d, List<Vector> result, int depth) {
		if (result.size() >= 32 || depth > 12) {
			full = true;
			return;
		}
		if (d >= 0) {
			result.add(rail.railMath.getPosition(d, OverheadPath.reverse(rail, node)));
			return;
		}
		final int initial = result.size();
		final Angle heading = rail.getStartAngle(node).getOpposite();
		final Map<Position, Rail> next = graph.get(node);
		if (next != null) {
			for (Map.Entry<Position, Rail> entry : next.entrySet()) {
				final Rail other = entry.getValue();
				if (other != rail && OverheadPath.train(other) && other.getStartAngle(node) == heading) {
					bogie(graph, other, entry.getKey(), other.railMath.getLength() + d, result, depth + 1);
					if (full) return;
				}
			}
		}
		if (result.size() == initial) result.add(new Vector(node.getX() + 0.5 - d * heading.cos, node.getY(), node.getZ() + 0.5 - d * heading.sin));
	}

	boolean clear(OverheadSupport support) {
		return clear(support, false);
	}

	boolean clear(OverheadSupport support, boolean externalOnly) {
		final double h = support.kind.isGantry() ? support.beamHeight + 1.0 : support.mastTop();
		return clear(support.foot, h, externalOnly) && (!support.kind.isGantry() || clear(support.point(support.width(), 0, 0), h, externalOnly));
	}

	private boolean clear(Vector foot, double height, boolean externalOnly) {
		return clear(foot, height, externalOnly, false);
	}

	/** The structure only widens for its own train movements. A parallel
	 * third road must never cause an excavation out to the next verge. */
	boolean clearRunning(Vector foot) {
		return clear(foot, 8, false, true);
	}

	private boolean clear(Vector foot, double height, boolean externalOnly, boolean runningOnly) {
		final int x = cell(foot.x), z = cell(foot.z);
		for (int i = x - 1; i <= x + 1; i++) {
			for (int j = z - 1; j <= z + 1; j++) {
				final List<Body> list = cells.get(key(i, j));
				if (list == null) continue;
				for (Body body : list) {
					if ((!externalOnly || !body.nominal) && (!runningOnly || body.nominal) && body.intersects(foot, height)) return false;
				}
			}
		}
		return true;
	}

	@Nullable
	OverheadSupport safe(OverheadSupport requested) {
		if (clear(requested)) return requested;
		final Kind type = requested.kind;
		if (!type.paired()) {
			// Preserve an outside row or the requested side where possible.
			// Only an independent single may switch sides early. On a
			// paired run both outside rows could claim the same median.
			final Kind opposite = type == Kind.LEFT ? Kind.RIGHT : Kind.LEFT;
			for (double reach = OFFSET + 0.5; reach <= MAX_REACH; reach += 0.5) {
				final OverheadSupport same = requested.setback(type, reach);
				if (clear(same)) return same;
				if (!paired && reach == OFFSET + 1.5) {
					final OverheadSupport flipped = requested.setback(opposite, OFFSET);
					if (clear(flipped)) return flipped;
				}
			}
			for (double reach = OFFSET; reach <= MAX_REACH; reach += 0.5) {
				final OverheadSupport flipped = requested.setback(opposite, reach);
				if (clear(flipped)) return flipped;
			}
		} else {
			// Resolve each side separately. A third track beyond one leg
			// should not displace the free leg or the overhead registration.
			final OverheadSupport nominal = requested.portal(OFFSET, OFFSET);
			final double near = leg(nominal, false);
			final double far = leg(nominal, true);
			if (near > 0 && far > 0 && nominal.width() + near + far - 2 * OFFSET <= OverheadSupport.MAX_WIDTH) return nominal.portal(near, far);
			if (type.tracks > 2) return null;
			// A third road can occupy the outside feet while the median is free.
			final OverheadSupport centre = requested.setback(Kind.CENTRE, -requested.spacing / 2);
			if (clear(centre)) return centre;
		}
		return null;
	}

	private double leg(OverheadSupport portal, boolean far) {
		// Try the narrow median first. On a translated bend there may
		// be less than half a block of usable space between trains.
		for (double d = OFFSET; d <= portal.kind.maxReach(); d += d < MAX_REACH ? 0.25 : 0.5) {
			final double across = far ? portal.width() + d - OFFSET : OFFSET - d;
			if (clear(portal.point(across, 0, 0), portal.beamHeight + 1, false)) return d;
		}
		return -1;
	}

	private static final class Body {
		final double x, y, z, dx, dy, dz;
		final boolean nominal;

		Body(Vector a, Vector b, boolean nominal) {
			x = (a.x + b.x) / 2;
			y = (a.y + b.y) / 2;
			z = (a.z + b.z) / 2;
			final double length = Math.max(0.001, Math.hypot(b.x - a.x, b.z - a.z));
			dx = (b.x - a.x) / length;
			dy = (b.y - a.y) / length;
			dz = (b.z - a.z) / length;
			this.nominal = nominal;
		}

		boolean intersects(Vector foot, double height) {
			final double u = foot.x - x, v = foot.z - z;
			final double along = u * dx + v * dz;
			if (Math.abs(along) > 13.8) return false;
			final double rail = y + along * dy;
			if (rail > foot.y + height + 0.25 || rail + 5.55 < foot.y) return false;
			// Largest Metro OBJ half width 1.819, cab tips at +/-13.088.
			// Include mast flanges, mounting plates, and sampling tolerance.
			return Math.abs(v * dx - u * dz) < 2.32;
		}
	}
}
