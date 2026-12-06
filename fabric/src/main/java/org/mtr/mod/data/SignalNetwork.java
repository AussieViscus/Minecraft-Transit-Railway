package org.mtr.mod.data;

import org.mtr.core.data.*;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mixin.signal.SidingAccessor;
import org.mtr.mixin.signal.SimulatorAccessor;
import org.mtr.mixin.signal.VehicleAccessor;
import org.mtr.mixin.signal.VehicleSchemaAccessor;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read only on the owning simulator thread. Signal posts in a dimension share the approach index. */
public final class SignalNetwork {

	public static final int NO_ROUTE_COLOR = -1;

	public static final class FaceSample {
		public static final FaceSample STOP = new FaceSample(0, 0, NO_ROUTE_COLOR);
		private static final FaceSample CLEAR = new FaceSample(SignalBlocks.CLEAR, SignalBlocks.CLEAR, NO_ROUTE_COLOR);

		public final int distance;
		public final int redstoneDistance;
		public final int routeColor;

		private FaceSample(int distance, int redstoneDistance, int routeColor) {
			this.distance = distance;
			this.redstoneDistance = redstoneDistance;
			this.routeColor = routeColor;
		}
	}

	private final Simulator simulator;
	private final Map<Position, Map<Position, Approach>> approaches = new HashMap<>();
	private final Map<Position, Map<Position, Approach>> recentPassages = new HashMap<>();
	private long lastIndexMillis = Long.MIN_VALUE;
	private static final long NO_VEHICLE = Long.MIN_VALUE;
	private static final int PASSAGE_DISTANCE = 8;

	public SignalNetwork(Simulator simulator) {
		this.simulator = simulator;
	}

	public void run(Runnable task) {
		simulator.run(task);
	}

	public List<Position> getOutgoingTrainExits(Position junction) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(junction);
		final List<Position> exits = new ObjectArrayList<>();
		if (rails != null) rails.forEach((end, rail) -> {
			if (isOutgoingTrainRail(rail, junction)) exits.add(end);
		});
		return exits;
	}

	private static boolean isOutgoingTrainRail(@Nullable Rail rail, Position from) {
		return rail != null && rail.getTransportMode() == TransportMode.TRAIN && rail.getSpeedLimitMetersPerMillisecond(from) > 0;
	}

	public int distanceToStop(Position node, float angle, IntAVLTreeSet filter) {
		return sampleFace(node, angle, filter, false);
	}

	/** Low two bits are the displayed distance. Bits 2-3 carry the ordinary distance for redstone when requested. */
	public int sampleFace(Position node, float angle, IntAVLTreeSet filter, boolean includeRedstone) {
		final FaceSample sample = sampleFaceWithRoute(node, angle, filter, includeRedstone);
		return sample.distance | (includeRedstone ? sample.redstoneDistance << 2 : 0);
	}

	public FaceSample sampleFaceWithRoute(Position node, float angle, IntAVLTreeSet filter, boolean includeRedstone) {
		return sampleFaceWithRoute(node, angle, filter, includeRedstone, null, Collections.emptyMap());
	}

	public FaceSample sampleFaceWithRoute(Position node, float angle, IntAVLTreeSet filter, boolean includeRedstone, @Nullable Position junction, Map<Position, Integer> exits) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(node);
		if (rails == null) return FaceSample.CLEAR;
		refreshApproaches();
		final Map<Position, Approach> atNode = approaches.getOrDefault(node, Collections.emptyMap());
		final Map<Position, Approach> passedAtNode = recentPassages.getOrDefault(node, Collections.emptyMap());
		Approach nearest = null;
		Approach passing = null;
		int headIndex = -1;
		for (Map.Entry<Position, Rail> edge : rails.entrySet()) {
			final Approach ahead = atNode.get(edge.getKey());
			final Approach behind = passedAtNode.get(edge.getKey());
			if (ahead == null && behind == null) continue;
			final Rail rail = edge.getValue();
			if (rail.getSpeedLimitMetersPerMillisecond(node) <= 0 || !matches(rail, node, angle, filter)) continue;
			if (ahead != null && ahead.closerThan(nearest)) nearest = ahead;
			// An approach can cross the node between refreshes of the shared index.
			Approach candidate = ahead;
			int head = ahead == null ? -1 : ahead.passingHeadIndex();
			if (head < 0 && behind != null) {
				candidate = behind;
				head = behind.passingHeadIndex();
			}
			if (head >= 0 && candidate.closerThan(passing)) {
				passing = candidate;
				headIndex = head;
			}
		}

		int ordinary = 0;
		if (passing == null || includeRedstone) {
			ordinary = nearest == null ? passiveDistance(node, angle, filter, rails) : routedDistance(nearest.vehicle, nearest.index);
		}
		final int display = passing == null ? ordinary : routedDistance(passing.vehicle, passing.index, headIndex);
		final Approach selected = passing == null ? nearest : passing;
		int routeColor = NO_ROUTE_COLOR;
		if (selected != null) {
			final List<PathData> path = selected.vehicle.vehicleExtraData.immutablePath;
			routeColor = junction == null ? routeColor(path, selected.index, filter) : junctionRouteColor(selected, junction, exits);
		}
		return new FaceSample(display, includeRedstone ? ordinary : display, routeColor);
	}

	/** The first traversal of the configured junction on this train's current leg determines the displayed route. */
	private int junctionRouteColor(Approach selected, Position junction, Map<Position, Integer> exits) {
		final Map<Position, Rail> connectedRails = simulator.positionsToRail.get(junction);
		if (connectedRails == null || exits.isEmpty()) return NO_ROUTE_COLOR;
		final List<PathData> path = selected.vehicle.vehicleExtraData.immutablePath;
		final int entryIndex = selected.index;
		final double progress = ((VehicleSchemaAccessor) selected.vehicle).mtr$getRailProgress();
		final int current = Math.max(0, Utilities.getIndexFromConditionalList(path, progress));
		// The general occupancy index can see approaches beyond a reversal or a stop on the current rail.
		for (int i = Math.min(current, entryIndex) + 1; i <= Math.max(current, entryIndex); i++) {
			if (!continuesLeg(path.get(i - 1), path.get(i))) return NO_ROUTE_COLOR;
		}
		for (int i = entryIndex; i < path.size(); i++) {
			final PathData part = path.get(i);
			if (i > entryIndex && !continuesLeg(path.get(i - 1), part)) break;
			if (startOf(part).equals(junction)) {
				final Position exit = endOf(part);
				return isOutgoingTrainRail(connectedRails.get(exit), junction) ? exits.getOrDefault(exit, NO_ROUTE_COLOR) : NO_ROUTE_COLOR;
			}
		}
		return NO_ROUTE_COLOR;
	}

	private static boolean continuesLeg(PathData previous, PathData next) {
		return previous.getDwellTime() <= 0 && !previous.isOppositeRail(next) && endOf(previous).equals(startOf(next));
	}

	/** Follow the train through the shared entry using this face's dyes as possible route labels. */
	private static int routeColor(List<PathData> path, int entryIndex, IntAVLTreeSet filter) {
		final IntAVLTreeSet entryColors = path.get(entryIndex).getSignalColors();
		if (entryColors.isEmpty()) return NO_ROUTE_COLOR;
		if (entryColors.size() == 1) {
			final int color = entryColors.firstInt();
			return filter.isEmpty() || filter.contains(color) ? color : NO_ROUTE_COLOR;
		}
		final IntAVLTreeSet candidates = new IntAVLTreeSet(entryColors);
		if (!filter.isEmpty()) candidates.retainAll(filter);
		for (int i = entryIndex + 1; i < path.size(); i++) {
			final PathData previous = path.get(i - 1);
			final PathData next = path.get(i);
			if (!continuesLeg(previous, next)) break;
			final IntAVLTreeSet nextColors = next.getSignalColors();
			// Repeated entry rails give no branch information, even if just one dye is checked.
			if (nextColors.containsAll(entryColors)) continue;
			if (Collections.disjoint(entryColors, nextColors)) break;
			candidates.retainAll(nextColors);
			if (candidates.size() <= 1) break;
		}
		return candidates.size() == 1 ? candidates.firstInt() : NO_ROUTE_COLOR;
	}

	private int passiveDistance(Position node, float angle, IntAVLTreeSet filter, Map<Position, Rail> rails) {
		final SignalBlocks.Occupancy spans = (from, to, rail) -> occupied(from, to, rail, NO_VEHICLE);
		final SignalBlocks.ColorOccupancy blocks = new SignalBlocks.ColorOccupancy(simulator.positionsToRail, spans);
		int distance = SignalBlocks.CLEAR;
		boolean hasEntry = false;
		boolean hasReverseOnlyRail = false;
		for (Map.Entry<Position, Rail> edge : rails.entrySet()) {
			if (matches(edge.getValue(), node, angle, filter)) {
				if (edge.getValue().getSpeedLimitMetersPerMillisecond(node) <= 0) {
					hasReverseOnlyRail = true;
					continue;
				}
				hasEntry = true;
				distance = Math.min(distance, SignalBlocks.withoutTrain(simulator.positionsToRail, node, edge.getKey(), (from, to, rail) -> {
					final boolean[] reserved = {false};
					rail.iterateCurrentlyBlockedSignalColors(color -> reserved[0] = true);
					rail.iteratePreBlockedSignalColors(color -> reserved[0] = true);
					return reserved[0] || spans.occupied(from, to, rail) || blocks.occupied(from, rail);
				}));
			}
		}
		// A face protecting only inbound rails cannot authorise movement in this direction.
		return hasReverseOnlyRail && !hasEntry ? 0 : distance;
	}

	private static boolean matches(Rail rail, Position node, float angle, IntAVLTreeSet filter) {
		return rail.getStartAngle(node).similarFacing(angle) &&
				(filter.isEmpty() || !Collections.disjoint(filter, rail.getSignalColors()));
	}

	int routedDistance(Vehicle vehicle, int entryIndex) {
		return routedDistance(vehicle, entryIndex, -1);
	}

	private int routedDistance(Vehicle vehicle, int entryIndex, int passingHeadIndex) {
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final Set<String> ownRailIds = ownRailIds(path, entryIndex, passingHeadIndex);
		final long vehicleId = vehicle.getId();
		final SignalBlocks.ColorOccupancy blocks = new SignalBlocks.ColorOccupancy(simulator.positionsToRail,
				(from, to, rail) -> occupied(from, to, rail, ownRailIds.contains(rail.getHexId()) ? vehicleId : NO_VEHICLE));
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions = positions(vehicle.getTransportMode());
		return SignalBlocks.onRoute(path, entryIndex, index -> {
			final PathData part = path.get(index);
			final Rail rail = part.getRail();
			final Position from = part.getOrderedPosition1();
			final Position to = part.getOrderedPosition2();
			return part.isSignalBlocked(vehicleId, Rail.BlockReservation.DO_NOT_RESERVE) ||
					occupied(from, to, rail, index <= passingHeadIndex ? vehicleId : NO_VEHICLE) || blocks.occupied(from, rail);
		}, index -> ((VehicleAccessor) vehicle).mtr$checkSignal(index, positions, false, false));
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

	private boolean occupied(Position from, Position to, Rail rail, long excludedVehicle) {
		final boolean reverse = from.compareTo(to) > 0;
		for (Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> frame : positions(rail.getTransportMode())) {
			final VehiclePosition spans = Data.tryGet(frame, reverse ? to : from, reverse ? from : to);
			if (spans != null && spans.getClosestOverlap(0, rail.railMath.getLength(), false, excludedVehicle) >= 0) return true;
		}
		return false;
	}

	private ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions(TransportMode mode) {
		return ((SimulatorAccessor) simulator).mtr$getVehiclePositions().get(mode.ordinal());
	}

	private void refreshApproaches() {
		final long now = simulator.getCurrentMillis();
		if (lastIndexMillis != Long.MIN_VALUE && now >= lastIndexMillis && now - lastIndexMillis < 250) return;
		lastIndexMillis = now;
		approaches.clear();
		recentPassages.clear();
		for (Siding siding : simulator.sidings) {
			for (Vehicle vehicle : ((SidingAccessor) (Object) siding).mtr$getVehicles()) {
				if (vehicle.getIsOnRoute()) indexApproaches(vehicle);
			}
		}
	}

	void indexApproaches(Vehicle vehicle) {
		final double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final int current = Math.max(0, Utilities.getIndexFromConditionalList(path, progress));
		int first = current;
		while (first > 0 && path.get(first - 1).getStartDistance() > progress - PASSAGE_DISTANCE) first--;
		for (int index = first; index < path.size(); index++) {
			final PathData part = path.get(index);
			final double distance = part.getStartDistance() - progress;
			if (distance > -PASSAGE_DISTANCE) {
				final Position from = startOf(part);
				final Position to = endOf(part);
				final Map<Position, Approach> atNode = (distance >= 0 ? approaches : recentPassages).computeIfAbsent(from, ignored -> new HashMap<>());
				final Approach approach = new Approach(vehicle, index, Math.abs(distance));
				if (approach.closerThan(atNode.get(to))) atNode.put(to, approach);
			}
			if (index > current && part.getDwellTime() > 0) break;
		}
	}

	private static final class Approach {
		final Vehicle vehicle;
		final int index;
		final double distance;

		Approach(Vehicle vehicle, int index, double distance) {
			this.vehicle = vehicle;
			this.index = index;
			this.distance = distance;
		}

		boolean closerThan(Approach other) {
			return other == null || distance < other.distance || distance == other.distance && vehicle.getId() < other.vehicle.getId();
		}

		int passingHeadIndex() {
			final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
			final double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
			final double entry = path.get(index).getStartDistance();
			if (index == 0 || progress < entry || progress >= entry + PASSAGE_DISTANCE) return -1;
			int head = index;
			while (head + 1 < path.size() && path.get(head + 1).getStartDistance() <= progress) head++;
			final double tailAtEntry = entry - vehicle.vehicleExtraData.getTotalVehicleLength();
			for (int i = head; i > 0 && path.get(i).getStartDistance() > tailAtEntry; i--) {
				final PathData previous = path.get(i - 1);
				// Core advances progress by the train length when swapping cabs at a turnback.
				if (previous.isOppositeRail(path.get(i))) return -1;
				// On a tight loop the tail may already occupy the very rail the head is entering.
				if (i <= index) {
					for (int crossed = index; crossed <= head; crossed++) {
						if (previous.isSameRail(path.get(crossed)) || previous.isOppositeRail(path.get(crossed))) return -1;
					}
				}
			}
			return head;
		}
	}
}
