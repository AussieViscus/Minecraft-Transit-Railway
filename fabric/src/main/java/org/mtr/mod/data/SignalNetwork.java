package org.mtr.mod.data;

import org.mtr.core.data.*;
import org.mtr.core.operation.UpdateVehicleRidingEntities;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.servlet.QueueObject;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mixin.signal.SidingAccessor;
import org.mtr.mixin.signal.SimulatorAccessor;
import org.mtr.mixin.signal.VehicleAccessor;
import org.mtr.mixin.signal.VehicleSchemaAccessor;
import org.mtr.mod.overhead.OverheadLayout;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.overhead.StructureSurvey;
import org.mtr.mod.structure.HcmtDoors;
import org.mtr.mod.structure.PlatformPlan;
import org.mtr.mod.structure.PlatformSettings;
import org.mtr.mod.structure.StructureSettings;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/** Read only on the owning simulator thread. Signal posts in a dimension share the approach index. */
public final class SignalNetwork {

	public static final int NO_ROUTE_COLOR = -1;

	public enum Reason {
		RESOLVED, NO_TRAIN, NO_NODE, MISSING_TRACK, DIRECTION, FILTERED, MISSING_JUNCTION, MISSING_APPROACH, NO_CONNECTOR, AMBIGUOUS, NO_LABEL, BYPASS, STOP, REVERSAL
	}

	/** Optional details of one sample, populated on the simulator thread. No vehicle or rail references escape. */
	public static final class Trace {
		private Reason reason = Reason.NO_NODE;
		private String train = "", destination = "";
		private boolean passing;
		@Nullable private Position split, exit;
		private int connectors;

		public Reason reason() { return reason; }
		public String train() { return train; }
		public String destination() { return destination; }
		public boolean passing() { return passing; }
		@Nullable public Position split() { return split; }
		@Nullable public Position exit() { return exit; }
		public int connectors() { return connectors; }

		private void selected(Vehicle vehicle, boolean passing) {
			final VehicleExtraData data = vehicle.vehicleExtraData;
			final String routeName = bounded(data.getThisRouteName());
			train = (routeName.isEmpty() ? "" : routeName + " · ") + Long.toHexString(vehicle.getId());
			destination = bounded(data.getThisRouteDestination().isEmpty() ? data.getNextRouteDestination() : data.getThisRouteDestination());
			this.passing = passing;
			reason = Reason.RESOLVED;
		}

		private static String bounded(String value) {
			return value.codePointCount(0, value.length()) > 128 ? value.substring(0, value.offsetByCodePoints(0, 127)) + "…" : value;
		}
	}

	private static int fallback(@Nullable Trace trace, Reason reason) {
		if (trace != null) trace.reason = reason;
		return NO_ROUTE_COLOR;
	}

	public static final class FaceSample {
		public static final FaceSample STOP = new FaceSample(0, 0, NO_ROUTE_COLOR, false);
		private static final FaceSample CLEAR = new FaceSample(SignalBlocks.CLEAR, SignalBlocks.CLEAR, NO_ROUTE_COLOR, false);

		public final int distance;
		public final int redstoneDistance;
		public final int routeColor;
		public final boolean hasTrainPath;

		private FaceSample(int distance, int redstoneDistance, int routeColor, boolean hasTrainPath) {
			this.distance = distance;
			this.redstoneDistance = redstoneDistance;
			this.routeColor = routeColor;
			this.hasTrainPath = hasTrainPath;
		}
	}

	private final Simulator simulator;
	public final CbtcSignals cbtc;
	public final MetroPid.Timetable timetable;
	public final TrainHornEvents horns = new TrainHornEvents();
	private final Map<Position, Map<Position, Approach>> approaches = new HashMap<>();
	private final Map<Position, Map<Position, Approach>> recentPassages = new HashMap<>();
	private long lastIndexMillis = Long.MIN_VALUE;
	private long lastDoorTick = Long.MIN_VALUE;
	private volatile boolean doorSamplePending;
	private static final int PASSAGE_DISTANCE = 8;
	private static final int MAX_PREVIEW_RAILS = 256;

	public SignalNetwork(Simulator simulator) {
		this.simulator = simulator;
		cbtc = new CbtcSignals(simulator);
		timetable = new MetroPid.Timetable(simulator);
	}

	/** The simulation thread owns the rail graph. Only return a detached
	 * placement plan to the server thread. */
	public StructureSurvey.Plan planStructure(Position from, Position to, StructureSettings settings) {
		return StructureSurvey.plan(simulator.positionsToRail, from, to, settings);
	}

	public PlatformPlan planPlatform(Position first, Position second, PlatformSettings settings) {
		return new PlatformPlan(first, second, settings, simulator.rails);
	}

	/** All loaded screen doors in this dimension share a single survey.
	 * The server requests it and the simulator only returns coordinates. */
	public void sampleMetroDoors(long tick, Consumer<List<HcmtDoors.Opening>> callback) {
		if (lastDoorTick == tick || doorSamplePending) return;
		lastDoorTick = tick;
		doorSamplePending = true;
		run(() -> {
			try {
				final List<HcmtDoors.Opening> result = new ArrayList<>();
				for (final Siding siding : simulator.sidings) {
					for (final Vehicle vehicle : ((SidingAccessor) (Object) siding).mtr$getVehicles()) {
						HcmtDoors.sample(vehicle, result);
					}
				}
				if (!result.isEmpty()) callback.accept(result);
			} finally {
				doorSamplePending = false;
			}
		});
	}

	public OverheadLayout.Plan planOverhead(Position from, Position to, OverheadSupport.Mode mode, boolean right, float yaw, OverheadSupport.GantryTracks tracks) {
		return OverheadLayout.select(simulator.positionsToRail, from, to, mode, right, yaw, tracks);
	}

	public void run(Runnable task) {
		simulator.run(task);
	}

	/** The simulator handles run() before riding messages. Use the response
	 * on its own thread so the horn sees the car and driver from this update. */
	public void updateBeforeHorn(UpdateVehicleRidingEntities update, Runnable afterUpdate) {
		simulator.sendMessageC2S(new QueueObject(OperationProcessor.UPDATE_RIDING_ENTITIES, update,
				ignored -> afterUpdate.run(), UpdateVehicleRidingEntities.class));
	}

	/** Only access the vehicle on the simulator thread. */
	@Nullable
	public Vehicle train(long sidingId, long vehicleId) {
		final Siding siding = simulator.sidingIdMap.get(sidingId);
		if (siding != null && siding.getTransportMode() == TransportMode.TRAIN) {
			for (Vehicle train : ((SidingAccessor) (Object) siding).mtr$getVehicles()) {
				if (train.getId() == vehicleId) return train;
			}
		}
		return null;
	}

	/** Only access the selected rail on the simulator thread. */
	@Nullable
	public Rail approachRail(Position from, Position to) {
		final Rail rail = Data.tryGet(simulator.positionsToRail, from, to);
		return isOutgoingTrainRail(rail, from) && rail.canHaveApproachSpeeds() ? rail : null;
	}

	public void refreshApproachSpeeds() {
		simulator.sidings.forEach(Siding::refreshApproachSpeeds);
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

	/** A remote junction is independent of the face's local detection filter. */
	public SignalPaths getSignalPaths(@Nullable Position node, float angle, IntAVLTreeSet filter, @Nullable Position junction, @Nullable Position approach, boolean manual, Map<Position, Integer> choices) {
		final boolean local = junction == null;
		final Position source = local ? node : junction;
		if (source == null) return SignalPaths.MISSING;
		final Map<Position, Integer> colors = exitColors(source, local ? null : approach, angle, local ? filter : null);
		if (colors == null) return SignalPaths.MISSING;
		final int allowed = local ? filterMask(filter) : SignalPaths.ALL;
		final int shared = manual ? 0 : SignalPaths.shared(colors, allowed);
		final Map<Position, Integer> routes = new HashMap<>();
		int available = 0;
		for (Map.Entry<Position, Integer> edge : colors.entrySet()) {
			final Position end = edge.getKey();
			final int choice = choices.getOrDefault(end, NO_ROUTE_COLOR);
			final int route;
			if (manual && !local) {
				route = choice;
			} else {
				final int mask = edge.getValue();
				final int candidates = manual ? mask & allowed : SignalPaths.candidates(mask, allowed, shared, choice);
				route = SignalPaths.singleColor(candidates);
				if (local && Integer.bitCount(candidates) > 1) {
					available |= previewContinuations(source, end, candidates, manual);
				}
			}
			routes.put(end, route);
			available |= SignalPaths.bit(route);
		}
		// Advance indications still require an approaching train on a locally monitored rail.
		// Never use the local detection filter to suppress colours on the remote junction.
		final Map<Position, Integer> monitored = local ? colors : node == null ? null : exitColors(node, null, angle, filter);
		return new SignalPaths(colors, routes, shared, available, false, monitored == null || monitored.isEmpty());
	}

	@Nullable
	private static Angle arrivalHeading(Map<Position, Rail> rails, Position node, Position approach) {
		final Rail incoming = rails.get(approach);
		return isOutgoingTrainRail(incoming, approach) ? incoming.getStartAngle(node).getOpposite() : null;
	}

	/** Return null for a missing source or invalid approach. An unpainted exit has a zero mask. */
	@Nullable
	private Map<Position, Integer> exitColors(Position node, @Nullable Position approach, float angle, @Nullable IntAVLTreeSet filter) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(node);
		if (rails == null) return null;
		final Angle heading = approach == null ? null : arrivalHeading(rails, node, approach);
		if (approach != null && heading == null) return null;
		final Map<Position, Integer> colors = new HashMap<>();
		for (Map.Entry<Position, Rail> edge : rails.entrySet()) {
			final Rail rail = edge.getValue();
			if (!isOutgoingTrainRail(rail, node)) continue;
			if (heading != null && rail.getStartAngle(node) != heading) continue;
			if (filter != null && !matches(rail, node, angle, filter)) continue;
			colors.put(edge.getKey(), SignalPaths.mask(rail.getSignalColors()));
		}
		return colors;
	}

	private static int filterMask(IntAVLTreeSet filter) {
		return filter.isEmpty() ? SignalPaths.ALL : SignalPaths.mask(filter);
	}

	private static final class Continuation {
		final Position from, to;
		final int candidates;

		Continuation(Position from, Position to, int candidates) {
			this.from = from;
			this.to = to;
			this.candidates = candidates;
		}

		@Override
		public boolean equals(Object object) {
			if (!(object instanceof Continuation)) return false;
			final Continuation other = (Continuation) object;
			return from.equals(other.from) && to.equals(other.to) && candidates == other.candidates;
		}

		@Override
		public int hashCode() {
			return Objects.hash(from, to, candidates);
		}
	}

	/** Only the editor explores alternatives. A train follows just its own planned path. */
	private int previewContinuations(Position from, Position to, int candidates, boolean manual) {
		final Deque<Continuation> pending = new ArrayDeque<>();
		final Set<Continuation> visited = new HashSet<>();
		pending.add(new Continuation(from, to, candidates));
		int available = 0;
		for (int i = 0; !pending.isEmpty(); i++) {
			// Bound work on large loops. Keep the remaining entry dyes editable if the search was cut short.
			if (i >= MAX_PREVIEW_RAILS) return candidates;
			final Continuation rail = pending.removeFirst();
			if (!visited.add(rail)) continue;
			final Map<Position, Integer> exits = exitColors(rail.to, rail.from, 0, null);
			if (exits == null) continue;
			final int shared = manual ? 0 : SignalPaths.shared(exits, rail.candidates);
			for (Map.Entry<Position, Integer> next : exits.entrySet()) {
				final int narrowed = SignalPaths.candidates(next.getValue(), rail.candidates, shared, NO_ROUTE_COLOR);
				if (Integer.bitCount(narrowed) == 1) available |= narrowed;
				else if (narrowed != 0) pending.add(new Continuation(rail.to, next.getKey(), narrowed));
			}
		}
		return available;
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
		return sampleFaceWithRoute(node, angle, filter, includeRedstone, junction, null, true, exits);
	}

	public FaceSample sampleFaceWithRoute(Position node, float angle, IntAVLTreeSet filter, boolean includeRedstone, @Nullable Position junction, @Nullable Position approach, boolean manual, Map<Position, Integer> choices) {
		return sampleFaceWithRoute(node, angle, filter, includeRedstone, junction, approach, manual, choices, null);
	}

	public FaceSample sampleFaceWithRoute(Position node, float angle, IntAVLTreeSet filter, boolean includeRedstone, @Nullable Position junction, @Nullable Position approach, boolean manual, Map<Position, Integer> choices, @Nullable Trace trace) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(node);
		if (rails == null) {
			if (trace != null) trace.reason = Reason.MISSING_TRACK;
			return FaceSample.CLEAR;
		}
		refreshApproaches();
		final Map<Position, Approach> atNode = approaches.getOrDefault(node, Collections.emptyMap());
		final Map<Position, Approach> passedAtNode = recentPassages.getOrDefault(node, Collections.emptyMap());
		Approach nearest = null;
		Approach passing = null;
		boolean hasTrainPath = false;
		int headIndex = -1;
		for (Map.Entry<Position, Rail> edge : rails.entrySet()) {
			final Approach ahead = atNode.get(edge.getKey());
			final Approach behind = passedAtNode.get(edge.getKey());
			if (ahead == null && behind == null) continue;
			final Rail rail = edge.getValue();
			if (rail.getSpeedLimitMetersPerMillisecond(node) <= 0 || !matches(rail, node, angle, filter)) continue;
			// A train can have an explicit path even on an unpainted rail or an unlabelled junction.
			if (ahead != null && ahead.hasCurrentPath) hasTrainPath = true;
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
			ordinary = nearest == null ? passiveDistance(node, angle, filter, rails, trace) : routedDistance(nearest.vehicle, nearest.index);
		}
		final int display = passing == null ? ordinary : routedDistance(passing.vehicle, passing.index, headIndex);
		final Approach selected = passing == null ? nearest : passing;
		int routeColor = NO_ROUTE_COLOR;
		if (selected != null) {
			final List<PathData> path = selected.vehicle.vehicleExtraData.immutablePath;
			if (trace != null) trace.selected(selected.vehicle, passing != null);
			if (junction != null) routeColor = junctionRouteColor(selected, junction, approach, manual, choices, trace);
			else if (manual) routeColor = routeColor(path, selected.index, filter);
			else routeColor = localRouteColor(path, selected.index, node, angle, filter, choices, trace);
		} else if (trace != null && junction != null && trace.reason == Reason.NO_TRAIN) {
			final Map<Position, Rail> linked = simulator.positionsToRail.get(junction);
			if (linked == null) trace.reason = Reason.MISSING_JUNCTION;
			else if (approach != null && arrivalHeading(linked, junction, approach) == null) trace.reason = Reason.MISSING_APPROACH;
		}
		return new FaceSample(display, includeRedstone ? ordinary : display, routeColor, hasTrainPath || passing != null);
	}

	/** The first traversal of the configured junction on this train's current leg determines the displayed route. */
	private int junctionRouteColor(Approach selected, Position junction, @Nullable Position approach, boolean manual, Map<Position, Integer> choices, @Nullable Trace trace) {
		final Map<Position, Rail> connectedRails = simulator.positionsToRail.get(junction);
		if (connectedRails == null) return fallback(trace, Reason.MISSING_JUNCTION);
		if (manual && choices.isEmpty() && trace == null) return NO_ROUTE_COLOR;
		final List<PathData> path = selected.vehicle.vehicleExtraData.immutablePath;
		final int entryIndex = selected.index;
		final double progress = ((VehicleSchemaAccessor) selected.vehicle).mtr$getRailProgress();
		final int current = Math.max(0, Utilities.getIndexFromConditionalList(path, progress));
		// The general occupancy index can see approaches beyond a reversal or a stop on the current rail.
		for (int i = Math.min(current, entryIndex) + 1; i <= Math.max(current, entryIndex); i++) {
			if (!continuesLeg(path.get(i - 1), path.get(i))) return endOfLeg(trace, path.get(i - 1), path.get(i));
		}
		for (int i = entryIndex; i < path.size(); i++) {
			final PathData part = path.get(i);
			if (i > entryIndex && !continuesLeg(path.get(i - 1), part)) return endOfLeg(trace, path.get(i - 1), part);
			if (startOf(part).equals(junction)) {
				final Position exit = endOf(part);
				final Rail outgoing = connectedRails.get(exit);
				if (outgoing == null) return fallback(trace, Reason.MISSING_TRACK);
				if (!isOutgoingTrainRail(outgoing, junction)) return fallback(trace, Reason.DIRECTION);
				if (approach != null) {
					if (i == 0) return fallback(trace, Reason.DIRECTION);
					if (!continuesLeg(path.get(i - 1), part)) return endOfLeg(trace, path.get(i - 1), part);
					final Angle heading = arrivalHeading(connectedRails, junction, approach);
					if (heading == null) return fallback(trace, Reason.MISSING_APPROACH);
					if (heading != outgoing.getStartAngle(junction) ||
							heading != arrivalHeading(connectedRails, junction, startOf(path.get(i - 1)))) return fallback(trace, Reason.DIRECTION);
				}
				if (trace != null) {
					trace.exit = exit;
					trace.connectors = SignalPaths.mask(outgoing.getSignalColors());
				}
				final int choice = choices.getOrDefault(exit, NO_ROUTE_COLOR);
				if (manual) return choice == NO_ROUTE_COLOR ? fallback(trace, Reason.NO_LABEL) : choice;
				final Map<Position, Integer> exits = exitColors(junction, approach, 0, null);
				if (exits == null) return fallback(trace, Reason.MISSING_TRACK);
				final int mask = exits.getOrDefault(exit, 0);
				if (mask == 0) return fallback(trace, Reason.NO_CONNECTOR);
				final int color = SignalPaths.singleColor(SignalPaths.candidates(mask, SignalPaths.ALL, SignalPaths.shared(exits, SignalPaths.ALL), choice));
				return color == NO_ROUTE_COLOR ? fallback(trace, Reason.AMBIGUOUS) : color;
			}
		}
		return fallback(trace, Reason.BYPASS);
	}

	private static int endOfLeg(@Nullable Trace trace, PathData previous, PathData next) {
		if (trace == null) return NO_ROUTE_COLOR;
		return fallback(trace, previous.isOppositeRail(next) ? Reason.REVERSAL : previous.getDwellTime() > 0 ? Reason.STOP : Reason.MISSING_TRACK);
	}

	private static boolean continuesLeg(PathData previous, PathData next) {
		return previous.getDwellTime() <= 0 && !previous.isOppositeRail(next) && endOf(previous).equals(startOf(next));
	}

	private int localRouteColor(List<PathData> path, int index, Position node, float angle, IntAVLTreeSet filter, Map<Position, Integer> choices, @Nullable Trace trace) {
		final Map<Position, Integer> exits = exitColors(node, null, angle, filter);
		if (exits == null) return fallback(trace, Reason.MISSING_TRACK);
		final Position exit = endOf(path.get(index));
		final int entry = exits.getOrDefault(exit, 0);
		if (trace != null) {
			trace.exit = exit;
			trace.connectors = entry;
		}
		final int allowed = filterMask(filter);
		final int choice = choices.getOrDefault(exit, NO_ROUTE_COLOR);
		final int shared = SignalPaths.shared(exits, allowed);
		int remaining = SignalPaths.candidates(entry, allowed, shared, choice);
		if (remaining == 0) return fallback(trace, entry == 0 ? Reason.NO_CONNECTOR : Reason.AMBIGUOUS);
		if ((remaining & SignalPaths.bit(choice)) != 0 || Integer.bitCount(entry & ~shared) == 1) {
			final int color = SignalPaths.singleColor(remaining);
			return color == NO_ROUTE_COLOR ? fallback(trace, Reason.AMBIGUOUS) : color;
		}

		// Even with just one dye checked, a shared entry must follow the train to the split.
		for (int i = index + 1; i < path.size(); i++) {
			final PathData previous = path.get(i - 1);
			final PathData next = path.get(i);
			if (!continuesLeg(previous, next)) {
				if (Integer.bitCount(remaining) > 1) return endOfLeg(trace, previous, next);
				break;
			}
			final Map<Position, Integer> branches = exitColors(startOf(next), startOf(previous), 0, null);
			if (branches == null || !branches.containsKey(endOf(next))) return fallback(trace, Reason.MISSING_TRACK);
			final int mask = branches.get(endOf(next));
			if ((mask & entry) == 0) break;
			// The chosen rail may keep every entry dye even when another exit sheds a route dye.
			final int common = SignalPaths.shared(branches, remaining);
			if ((mask & entry) == entry && common == 0) continue;
			final int narrowed = SignalPaths.candidates(mask, remaining, common, NO_ROUTE_COLOR);
			if (trace != null && narrowed != remaining) {
				// The named exit can be at a split beyond the first shared rail.
				trace.split = startOf(next);
				trace.exit = endOf(next);
				trace.connectors = mask;
			}
			remaining = narrowed;
			if (Integer.bitCount(remaining) <= 1) break;
		}
		final int color = SignalPaths.singleColor(remaining);
		return color == NO_ROUTE_COLOR ? fallback(trace, Reason.AMBIGUOUS) : color;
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

	private int passiveDistance(Position node, float angle, IntAVLTreeSet filter, Map<Position, Rail> rails, @Nullable Trace trace) {
		final SignalBlocks.Occupancy spans = (from, to, rail) -> SignalBlocks.occupied(positions(rail.getTransportMode()), from, to, rail, Long.MIN_VALUE);
		final SignalBlocks.ColorOccupancy blocks = new SignalBlocks.ColorOccupancy(simulator.positionsToRail, spans);
		int distance = SignalBlocks.CLEAR;
		boolean hasEntry = false;
		boolean hasReverseOnlyRail = false;
		boolean hasForwardRail = false;
		for (Map.Entry<Position, Rail> edge : rails.entrySet()) {
			if (trace != null && isOutgoingTrainRail(edge.getValue(), node) && edge.getValue().getStartAngle(node).similarFacing(angle)) hasForwardRail = true;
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
		if (trace != null) trace.reason = hasEntry ? Reason.NO_TRAIN : hasForwardRail ? Reason.FILTERED : rails.isEmpty() ? Reason.MISSING_TRACK : Reason.DIRECTION;
		// A face protecting only inbound rails cannot authorise movement in this direction.
		return hasReverseOnlyRail && !hasEntry ? 0 : distance;
	}

	static boolean matches(Rail rail, Position node, float angle, IntAVLTreeSet filter) {
		return rail.getStartAngle(node).similarFacing(angle) &&
				(filter.isEmpty() || !Collections.disjoint(filter, rail.getSignalColors()));
	}

	int routedDistance(Vehicle vehicle, int entryIndex) {
		return routedDistance(vehicle, entryIndex, -1);
	}

	private int routedDistance(Vehicle vehicle, int entryIndex, int passingHeadIndex) {
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions = positions(vehicle.getTransportMode());
		return SignalBlocks.routedDistance(simulator, vehicle, entryIndex, passingHeadIndex, positions,
				index -> ((VehicleAccessor) vehicle).mtr$checkSignal(index, positions, false, false), SignalBlocks.CLEAR);
	}

	static Position startOf(PathData part) {
		return part.reversePositions ? part.getOrderedPosition2() : part.getOrderedPosition1();
	}

	static Position endOf(PathData part) {
		return part.reversePositions ? part.getOrderedPosition1() : part.getOrderedPosition2();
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
		boolean onCurrentLeg = true;
		for (int index = first; index < path.size(); index++) {
			final PathData part = path.get(index);
			if (index > current && !continuesLeg(path.get(index - 1), part)) onCurrentLeg = false;
			final double distance = part.getStartDistance() - progress;
			if (distance > -PASSAGE_DISTANCE) {
				final Position from = startOf(part);
				final Position to = endOf(part);
				final Map<Position, Approach> atNode = (distance >= 0 ? approaches : recentPassages).computeIfAbsent(from, ignored -> new HashMap<>());
				final Approach approach = new Approach(vehicle, index, Math.abs(distance));
				final Approach previous = atNode.get(to);
				// Keep the ordinary nearest-train decision intact. Any train on its current leg
				// can request the visual indication for this directed rail.
				final Approach nearest = approach.closerThan(previous) ? approach : previous;
				nearest.hasCurrentPath = onCurrentLeg || previous != null && previous.hasCurrentPath;
				atNode.put(to, nearest);
			}
			if (index > current && part.getDwellTime() > 0) break;
		}
	}

	private static final class Approach {
		final Vehicle vehicle;
		final int index;
		final double distance;
		boolean hasCurrentPath;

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
