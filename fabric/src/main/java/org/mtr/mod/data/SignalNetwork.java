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

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read only on the owning simulator thread. Signal posts in a dimension share the approach index. */
public final class SignalNetwork {

	private final Simulator simulator;
	private final Map<Position, Map<Position, Approach>> approaches = new HashMap<>();
	private long lastIndexMillis = Long.MIN_VALUE;
	private static final long NO_VEHICLE = Long.MIN_VALUE;

	public SignalNetwork(Simulator simulator) {
		this.simulator = simulator;
	}

	public void run(Runnable task) {
		simulator.run(task);
	}

	public int distanceToStop(Position node, float angle, IntAVLTreeSet filter) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(node);
		if (rails == null) return SignalBlocks.CLEAR;
		refreshApproaches();
		final Map<Position, Approach> atNode = approaches.getOrDefault(node, Collections.emptyMap());
		Approach nearest = null;
		for (Map.Entry<Position, Approach> edge : atNode.entrySet()) {
			final Rail rail = rails.get(edge.getKey());
			if (rail != null && rail.getSpeedLimitMetersPerMillisecond(node) > 0 && matches(rail, node, angle, filter) && edge.getValue().closerThan(nearest)) nearest = edge.getValue();
		}
		if (nearest != null) return routedDistance(nearest.vehicle, nearest.index);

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
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final Set<String> approachRailIds = approachRailIds(path, entryIndex);
		final long vehicleId = vehicle.getId();
		final SignalBlocks.ColorOccupancy blocks = new SignalBlocks.ColorOccupancy(simulator.positionsToRail,
				(from, to, rail) -> occupied(from, to, rail, approachRailIds.contains(rail.getHexId()) ? vehicleId : NO_VEHICLE));
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions = positions(vehicle.getTransportMode());
		return SignalBlocks.onRoute(path, entryIndex, index -> {
			final PathData part = path.get(index);
			final Rail rail = part.getRail();
			final Position from = part.getOrderedPosition1();
			final Position to = part.getOrderedPosition2();
			return part.isSignalBlocked(vehicleId, Rail.BlockReservation.DO_NOT_RESERVE) || occupied(from, to, rail, NO_VEHICLE) || blocks.occupied(from, rail);
		}, index -> ((VehicleAccessor) vehicle).mtr$checkSignal(index, positions, false, false));
	}

	/** The train may occupy its own approach behind the post. Its tail on a conflicting leg before a turnback still counts. */
	private static Set<String> approachRailIds(List<PathData> path, int entryIndex) {
		final PathData entry = path.get(entryIndex);
		final IntAVLTreeSet colors = entry.getSignalColors();
		if (colors.isEmpty()) return Collections.emptySet();
		final Set<String> railIds = new HashSet<>();
		final Position post = startOf(entry);
		for (int i = entryIndex - 1; i >= 0; i--) {
			final PathData before = path.get(i);
			final PathData after = path.get(i + 1);
			final Position join = startOf(after);
			final Position end = before.reversePositions ? before.getOrderedPosition1() : before.getOrderedPosition2();
			if (!end.equals(join) || startOf(before).equals(post) || Collections.disjoint(colors, before.getSignalColors()) ||
					before.getRail().getStartAngle(join) != after.getFacingStart().getOpposite()) break;
			railIds.add(before.getRail().getHexId());
		}
		return railIds;
	}

	private static Position startOf(PathData part) {
		return part.reversePositions ? part.getOrderedPosition2() : part.getOrderedPosition1();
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
		for (Siding siding : simulator.sidings) {
			for (Vehicle vehicle : ((SidingAccessor) (Object) siding).mtr$getVehicles()) {
				if (!vehicle.getIsOnRoute()) continue;
				final double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
				final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
				final int current = Math.max(0, Utilities.getIndexFromConditionalList(vehicle.vehicleExtraData.immutablePath, progress));
				for (int index = current; index < path.size(); index++) {
					final PathData part = path.get(index);
					final double distance = part.getStartDistance() - progress;
					if (distance >= 0) {
						final Position from = startOf(part);
						final Position to = part.reversePositions ? part.getOrderedPosition1() : part.getOrderedPosition2();
						final Map<Position, Approach> atNode = approaches.computeIfAbsent(from, ignored -> new HashMap<>());
						final Approach approach = new Approach(vehicle, index, distance);
						if (approach.closerThan(atNode.get(to))) atNode.put(to, approach);
					}
					if (index > current && part.getDwellTime() > 0) break;
				}
			}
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
	}
}
