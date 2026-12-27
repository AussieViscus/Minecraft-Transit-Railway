package org.mtr.core.data;

import it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.core.tool.Angle;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.IntPredicate;

/** A plain rail is one block. A coloured block continues while rails share an entry colour, as in Vehicle.checkAndBlockSignal. */
public final class SignalBlocks {

	private SignalBlocks() {
	}

	private static final long NO_VEHICLE = Long.MIN_VALUE;

	public static final int CLEAR = 3;

	public interface Occupancy {
		boolean occupied(Position start, Position end, Rail rail);
	}

	/** Core reserves each colour through both endpoints, including rails a train cannot enter from this side. */
	public static final class ColorOccupancy {
		private final Map<Position, ? extends Map<Position, Rail>> graph;
		private final Occupancy spans;
		// Only valid for this signal sample and its approaching train.
		private final Map<Integer, Map<Position, Boolean>> occupiedByColor = new HashMap<>();

		public ColorOccupancy(Map<Position, ? extends Map<Position, Rail>> graph, Occupancy spans) {
			this.graph = graph;
			this.spans = spans;
		}

		public boolean occupied(Position start, Rail rail) {
			for (int color : rail.getSignalColors()) {
				if (colorOccupied(start, color)) return true;
			}
			return false;
		}

		private boolean colorOccupied(Position start, int color) {
			final Map<Position, Boolean> known = occupiedByColor.computeIfAbsent(color, ignored -> new HashMap<>());
			final Boolean cached = known.get(start);
			if (cached != null) return cached;

			final Set<Position> visited = new HashSet<>();
			final Deque<Position> pending = new ArrayDeque<>();
			pending.add(start);
			boolean occupied = false;
			while (!pending.isEmpty() && !occupied) {
				final Position from = pending.remove();
				if (!visited.add(from)) continue;
				final Map<Position, Rail> rails = graph.get(from);
				if (rails == null) continue;
				for (Map.Entry<Position, Rail> entry : rails.entrySet()) {
					final Position to = entry.getKey();
					final Rail rail = entry.getValue();
					if (visited.contains(to) || !rail.getSignalColors().contains(color)) continue;
					if (spans.occupied(from, to, rail)) {
						occupied = true;
						break;
					}
					pending.add(to);
				}
			}
			for (Position node : visited) known.put(node, occupied);
			return occupied;
		}
	}

	public static int routedDistance(Data data, Vehicle vehicle, int entryIndex, int passingHeadIndex,
			@Nullable ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions,
			IntPredicate entryBlocked, int depth) {
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final Set<String> ownRailIds = ownRailIds(path, entryIndex, passingHeadIndex);
		final long vehicleId = vehicle.getId();
		final ColorOccupancy blocks = new ColorOccupancy(data.positionsToRail,
				(from, to, rail) -> occupied(positions, from, to, rail, ownRailIds.contains(rail.getHexId()) ? vehicleId : NO_VEHICLE));
		return onRoute(path, entryIndex, index -> {
			final PathData part = path.get(index);
			final Rail rail = part.getRail();
			final Position from = part.getOrderedPosition1();
			final Position to = part.getOrderedPosition2();
			return part.isSignalBlocked(vehicleId, Rail.BlockReservation.DO_NOT_RESERVE) ||
					occupied(positions, from, to, rail, index <= passingHeadIndex ? vehicleId : NO_VEHICLE) || blocks.occupied(from, rail);
		}, entryBlocked, depth);
	}

	/** Ignore this train on its approach and on rails just entered. Its tail on a conflicting leg still counts. */
	private static Set<String> ownRailIds(List<PathData> path, int entryIndex, int passingHeadIndex) {
		final PathData entry = path.get(entryIndex);
		final IntAVLTreeSet colors = entry.getSignalColors();
		if (colors.isEmpty() && passingHeadIndex < entryIndex) return Collections.emptySet();
		final Set<String> railIds = new HashSet<>();
		for (int i = entryIndex; i <= passingHeadIndex; i++) railIds.add(path.get(i).getRail().getHexId());
		if (colors.isEmpty()) return railIds;
		final Position post = startOf(entry);
		for (int i = entryIndex - 1; i >= 0; i--) {
			final PathData before = path.get(i);
			final PathData after = path.get(i + 1);
			final Position join = startOf(after);
			if (!endOf(before).equals(join) || startOf(before).equals(post) || Collections.disjoint(colors, before.getSignalColors()) ||
					before.getRail().getStartAngle(join) != after.getFacingStart().getOpposite()) break;
			railIds.add(before.getRail().getHexId());
		}
		return railIds;
	}

	private static Position startOf(PathData part) {
		return part.reversePositions ? part.getOrderedPosition2() : part.getOrderedPosition1();
	}

	private static Position endOf(PathData part) {
		return part.reversePositions ? part.getOrderedPosition1() : part.getOrderedPosition2();
	}

	public static boolean occupied(@Nullable ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions,
			Position from, Position to, Rail rail, long excludedVehicle) {
		if (positions == null) return false;
		final boolean reverse = from.compareTo(to) > 0;
		for (Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> frame : positions) {
			final VehiclePosition spans = Data.tryGet(frame, reverse ? to : from, reverse ? from : to);
			if (spans != null && spans.getClosestOverlap(0, rail.railMath.getLength(), false, excludedVehicle) >= 0) return true;
		}
		return false;
	}

	/** Return the first rail after the entry block, or -1 at the end of this run. */
	static int nextSignal(List<PathData> path, int entry) {
		final IntAVLTreeSet colors = path.get(entry).getSignalColors();
		for (int i = entry + 1; i < path.size(); i++) {
			final PathData before = path.get(i - 1);
			final PathData after = path.get(i);
			if (after.getEndDistance() == Double.MAX_VALUE || before.isOppositeRail(after) || !endOf(before).equals(startOf(after))) break;
			if (Collections.disjoint(colors, after.getSignalColors())) return i;
		}
		return -1;
	}

	public static int onRoute(List<PathData> path, int index, IntPredicate occupied, IntPredicate entryBlocked) {
		return onRoute(path, index, occupied, entryBlocked, CLEAR);
	}

	private static int onRoute(List<PathData> path, int index, IntPredicate occupied, IntPredicate entryBlocked, int depth) {
		for (int distance = 0; distance < depth && index < path.size(); distance++) {
			final IntAVLTreeSet colors = path.get(index).getSignalColors();
			if (!colors.isEmpty() && entryBlocked.test(index)) return distance;
			do {
				if (occupied.test(index++)) return distance;
			} while (index < path.size() && !Collections.disjoint(colors, path.get(index).getSignalColors()));
		}
		return CLEAR;
	}

	/** With no approaching train, consider each possible exit and use whole-rail occupancy for an unsized train. */
	public static int withoutTrain(Map<Position, ? extends Map<Position, Rail>> graph, Position start, Position end, Occupancy occupancy) {
		return section(graph, start, end, occupancy, 0, 0);
	}

	private static int section(Map<Position, ? extends Map<Position, Rail>> graph, Position start, Position end, Occupancy occupancy, int distance, int occupiedDistance) {
		final IntAVLTreeSet entryColors = graph.get(start).get(end).getSignalColors();
		final Set<Map.Entry<Position, Position>> visited = new HashSet<>();
		final Deque<Map.Entry<Position, Position>> pending = new ArrayDeque<>();
		pending.add(new AbstractMap.SimpleImmutableEntry<>(start, end));
		int result = CLEAR;
		while (!pending.isEmpty()) {
			final Map.Entry<Position, Position> edge = pending.remove();
			if (!visited.add(edge)) continue;
			final Position from = edge.getKey();
			final Position to = edge.getValue();
			final Rail rail = graph.get(from).get(to);
			if (occupancy.occupied(from, to, rail)) return occupiedDistance;
			final Map<Position, Rail> outgoing = graph.get(to);
			if (outgoing == null || distance == CLEAR) continue;
			final Angle heading = rail.getStartAngle(to).getOpposite();
			for (Map.Entry<Position, Rail> next : outgoing.entrySet()) {
				final Rail nextRail = next.getValue();
				if (next.getKey().equals(from) || nextRail.getStartAngle(to) != heading || nextRail.getSpeedLimitMetersPerMillisecond(to) <= 0) continue;
				if (!Collections.disjoint(entryColors, nextRail.getSignalColors())) {
					pending.add(new AbstractMap.SimpleImmutableEntry<>(to, next.getKey()));
				} else if (distance + 1 < CLEAR || !entryColors.isEmpty()) {
					final int atExit = entryColors.isEmpty() ? distance + 1 : distance;
					result = Math.min(result, section(graph, to, next.getKey(), occupancy, distance + 1, atExit));
				}
			}
			if (result == occupiedDistance) return result;
		}
		return result;
	}
}
