package org.mtr.mod.data;

import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;

import java.util.*;
import java.util.function.IntPredicate;

/** A plain rail is one block. A coloured block continues while rails share an entry colour, as in Vehicle.checkAndBlockSignal. */
final class SignalBlocks {

	static final int CLEAR = 3;

	interface Occupancy {
		boolean occupied(Position start, Position end, Rail rail);
	}

	/** Core reserves each colour through both endpoints, including rails a train cannot enter from this side. */
	static final class ColorOccupancy {
		private final Map<Position, ? extends Map<Position, Rail>> graph;
		private final Occupancy spans;
		// Only valid for this signal sample and its approaching train.
		private final Map<Integer, Map<Position, Boolean>> occupiedByColor = new HashMap<>();

		ColorOccupancy(Map<Position, ? extends Map<Position, Rail>> graph, Occupancy spans) {
			this.graph = graph;
			this.spans = spans;
		}

		boolean occupied(Position start, Rail rail) {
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
				final Position from = pending.removeFirst();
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

	static int onRoute(List<PathData> path, int index, IntPredicate occupied, IntPredicate entryBlocked) {
		for (int distance = 0; distance < CLEAR && index < path.size(); distance++) {
			final IntAVLTreeSet colors = path.get(index).getSignalColors();
			if (!colors.isEmpty() && entryBlocked.test(index)) return distance;
			do {
				if (occupied.test(index++)) return distance;
			} while (index < path.size() && !Collections.disjoint(colors, path.get(index).getSignalColors()));
		}
		return CLEAR;
	}

	/** With no approaching train, consider each possible exit and use whole-rail occupancy for an unsized train. */
	static int withoutTrain(Map<Position, ? extends Map<Position, Rail>> graph, Position start, Position end, Occupancy occupancy) {
		return section(graph, start, end, occupancy, 0, 0);
	}

	private static int section(Map<Position, ? extends Map<Position, Rail>> graph, Position start, Position end, Occupancy occupancy, int distance, int occupiedDistance) {
		final IntAVLTreeSet entryColors = graph.get(start).get(end).getSignalColors();
		final Set<Map.Entry<Position, Position>> visited = new HashSet<>();
		final Deque<Map.Entry<Position, Position>> pending = new ArrayDeque<>();
		pending.add(new AbstractMap.SimpleImmutableEntry<>(start, end));
		int result = CLEAR;
		while (!pending.isEmpty()) {
			final Map.Entry<Position, Position> edge = pending.removeFirst();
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
