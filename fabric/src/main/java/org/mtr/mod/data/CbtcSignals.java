package org.mtr.mod.data;

import org.mtr.core.data.*;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mixin.signal.SidingAccessor;
import org.mtr.mixin.signal.VehicleSchemaAccessor;

import javax.annotation.Nullable;
import java.util.*;

/** Simulator-thread view of loaded posts. Count physical faces in travel order,
 * independently of how many rails or dye blocks lie between them. */
public final class CbtcSignals {
	private static final int LOOKAHEAD = 3;
	private final Simulator simulator;
	private final Map<Position, Set<Face>> faces = new HashMap<>();
	private final Set<Face> controlled = new HashSet<>();
	private final List<Vehicle> trains = new ArrayList<>();
	private final Map<Rail, Span> occupied = new IdentityHashMap<>();
	private volatile boolean watching;
	private volatile boolean pending;

	public enum Indication {
		NORMAL(0), STOP(1), DARK(2);

		public final int code;

		Indication(int code) {
			this.code = code;
		}

		public static Indication decode(int code) {
			return code == DARK.code ? DARK : code == STOP.code ? STOP : NORMAL;
		}
	}

	/** A detached registration per face. Never retain a block entity here. */
	public static final class Face {
		@Nullable private Position node;
		private float angle;
		private IntAVLTreeSet filter;
		private double distance = Double.POSITIVE_INFINITY;
		private Indication next = Indication.NORMAL;
		private volatile Indication indication = Indication.NORMAL;

		public Indication indication() {
			return indication;
		}

		private void approach(double distance, Indication indication) {
			if (distance < this.distance || distance == this.distance && indication == Indication.STOP) {
				this.distance = distance;
				next = indication;
			}
		}

		private void publish(Indication idle) {
			indication = Double.isFinite(distance) ? next : idle;
			distance = Double.POSITIVE_INFINITY;
		}
	}

	CbtcSignals(Simulator simulator) {
		this.simulator = simulator;
	}

	public void observe(Face face, @Nullable Position node, float angle, IntAVLTreeSet filter) {
		if (!Objects.equals(face.node, node) || face.angle != angle || !filter.equals(face.filter)) {
			remove(face);
			if (node == null) return;
			face.node = node;
			face.angle = angle;
			face.filter = filter;
			faces.computeIfAbsent(node, ignored -> new LinkedHashSet<>()).add(face);
		}
		// Keep conventional posts in the count when approaching an entrance.
		// No per-train survey is required in dimensions without a CBTC face.
		if (node != null && adjacent(face, false)) {
			if (controlled.add(face)) face.publish(adjacent(face, true) ? Indication.DARK : Indication.NORMAL);
		} else {
			controlled.remove(face);
			face.publish(Indication.NORMAL);
		}
		watching = !controlled.isEmpty();
	}

	/** Both sides must be covered for a post to be dark at rest. A commencing
	 * signal or a return to fixed block idles at its ordinary aspect. */
	private boolean adjacent(Face face, boolean requireBoth) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(face.node);
		if (rails == null) return false;
		for (Rail out : rails.values()) {
			if (out.getSpeedLimitMetersPerMillisecond(face.node) <= 0 || !SignalNetwork.matches(out, face.node, face.angle, face.filter)) continue;
			if (!requireBoth && out.isCbtcSection()) return true;
			for (Map.Entry<Position, Rail> entry : rails.entrySet()) {
				final Rail in = entry.getValue();
				if (in != out && in.getStartAngle(face.node).getOpposite() == out.getStartAngle(face.node) &&
						in.getSpeedLimitMetersPerMillisecond(entry.getKey()) > 0 && in.isCbtcSection() && (!requireBoth || out.isCbtcSection())) return true;
			}
		}
		return false;
	}

	public void remove(Face face) {
		if (face.node == null) return;
		final Set<Face> atNode = faces.get(face.node);
		if (atNode != null && atNode.remove(face) && atNode.isEmpty()) faces.remove(face.node);
		face.node = null;
		face.distance = Double.POSITIVE_INFINITY;
		face.publish(Indication.NORMAL);
		controlled.remove(face);
		watching = !controlled.isEmpty();
	}

	public void tick() {
		if (!watching || pending) return;
		pending = true;
		simulator.run(() -> {
			try {
				for (Siding siding : simulator.sidings) {
					for (Vehicle vehicle : ((SidingAccessor) (Object) siding).mtr$getVehicles()) consider(vehicle);
				}
				finishSurvey();
			} finally {
				trains.clear();
				occupied.clear();
				pending = false;
			}
		});
	}

	/** Extremes in ordered rail coordinates, so a following conventional cab
	 * cannot light posts underneath or beyond the rear of an equipped train. */
	private static final class Span {
		double low = Double.POSITIVE_INFINITY;
		double high = Double.NEGATIVE_INFINITY;
	}

	void consider(Vehicle vehicle) {
		if (vehicle.getTransportMode() != TransportMode.TRAIN || !vehicle.getIsOnRoute()) return;
		trains.add(vehicle);
		double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final double length = vehicle.vehicleExtraData.getTotalVehicleLength();
		final boolean automatic = vehicle.isCbtcAutomatic();
		int i = Utilities.getIndexFromConditionalList(path, progress);
		for (int visited = 0; i >= 0 && visited < path.size(); visited++) {
			final PathData part = path.get(i);
			final double passed = progress - part.getStartDistance();
			if (part.getEndDistance() <= progress - length) break;
			final int previous = vehicle.previousPathIndex(i);
			if (previous >= i) progress += path.get(previous).getEndDistance() - part.getStartDistance();
			i = previous;
			if (passed <= 0) continue;
			final Rail rail = rail(part);
			if (rail == null || !rail.isCbtcSection()) continue;
			if (automatic) {
				final Span span = occupied.computeIfAbsent(rail, ignored -> new Span());
				final double size = part.getEndDistance() - part.getStartDistance();
				final double start = Math.max(0, passed - length);
				final double end = Math.min(size, passed);
				span.low = Math.min(span.low, part.reversePositions ? size - end : start);
				span.high = Math.max(span.high, part.reversePositions ? size - start : end);
			} else if (passed < length / 2) {
				final Position node = SignalNetwork.startOf(part);
				for (Face face : faces.getOrDefault(node, Collections.emptySet())) {
					if (controlled.contains(face) && SignalNetwork.matches(rail, node, face.angle, face.filter)) face.approach(-passed, Indication.STOP);
				}
			}
		}
	}

	void finishSurvey() {
		for (Vehicle vehicle : trains) index(vehicle);
		for (Face face : controlled) face.publish(adjacent(face, true) ? Indication.DARK : Indication.NORMAL);
		trains.clear();
		occupied.clear();
	}

	private void index(Vehicle vehicle) {
		final VehicleExtraData extra = vehicle.vehicleExtraData;
		final List<PathData> path = extra.immutablePath;
		final double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
		int current = Utilities.getIndexFromConditionalList(path, progress);
		if (current < 0 || current >= path.size()) return;
		// At a station the core holds the nose exactly at the following rail's start.
		if (current > 0 && !vehicle.isMoving() && progress == path.get(current).getStartDistance()) current--;
		PathData previous = path.get(current);
		Rail incoming = rail(previous);
		final boolean automatic = vehicle.isCbtcAutomatic();
		double distance = previous.getEndDistance() - progress;
		int index = current;
		int signals = 0;
		for (int visited = 0; incoming != null && visited < path.size() && signals < LOOKAHEAD; visited++) {
			final Span ahead = occupied.get(incoming);
			if (!automatic && ahead != null && (previous.reversePositions ? ahead.low < distance : ahead.high > previous.getEndDistance() - previous.getStartDistance() - distance)) break;
			index = extra.nextPathIndex(index);
			if (index >= path.size() || index == current) break;
			final PathData next = path.get(index);
			final Position node = SignalNetwork.startOf(next);
			if (previous.isOppositeRail(next) || !SignalNetwork.endOf(previous).equals(node)) break;
			final Rail outgoing = rail(next);
			if (outgoing == null || incoming.getStartAngle(node).getOpposite() != outgoing.getStartAngle(node)) break;
			final boolean boundary = incoming.isCbtcSection() != outgoing.isCbtcSection();
			final boolean changing = automatic && boundary && incoming.isPlatform() &&
					(previous == path.get(current) || extra.getStoppingPoint() == previous.getEndDistance());
			for (Face face : faces.getOrDefault(node, Collections.emptySet())) {
				if (!SignalNetwork.matches(outgoing, node, face.angle, face.filter)) continue;
				if (controlled.contains(face)) {
					if (changing) {
						final boolean released = distance == 0 && vehicle.changeoverComplete();
						face.approach(distance, !released ? Indication.STOP : outgoing.isCbtcSection() ? Indication.DARK : Indication.NORMAL);
					} else if (!automatic) {
						face.approach(distance, Indication.NORMAL);
					}
				}
				if (++signals == LOOKAHEAD) break;
			}
			if (automatic && (boundary || previous.getDwellTime() > 0)) break;
			distance += next.getEndDistance() - next.getStartDistance();
			previous = next;
			incoming = outgoing;
		}
	}

	@Nullable
	private Rail rail(PathData part) {
		final Position start = SignalNetwork.startOf(part);
		final Rail rail = Data.tryGet(simulator.positionsToRail, start, SignalNetwork.endOf(part));
		return rail != null && rail.getTransportMode() == TransportMode.TRAIN && rail.getSpeedLimitMetersPerMillisecond(start) > 0 ? rail : null;
	}
}
