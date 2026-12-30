package org.mtr.mod.data;

import org.mtr.core.data.Data;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mixin.signal.SidingAccessor;
import org.mtr.mixin.signal.VehicleSchemaAccessor;
import org.mtr.mod.structure.HcmtDoors;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Simulator-thread view of the loaded light signals. A node with several
 * heads facing the same train counts once. Bare nodes never consume a slot. */
public final class CbtcSignals {
	private static final int LOOKAHEAD = 2;
	private static final int DEPARTURE_MILLIS = 2000;
	private final Simulator simulator;
	private final Map<Position, Set<Face>> faces = new HashMap<>();
	private final Set<Face> affected = new HashSet<>();
	private final List<Vehicle> otherTrains = new ArrayList<>();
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

	/** A detached registration per face. Never retain a block entity or a vehicle here. */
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
			// A nearer manual or unequipped train must keep its normal indication,
			// including where two branches converge on the same face.
			if (distance < this.distance || distance == this.distance && indication.code < next.code) {
				this.distance = distance;
				next = indication;
			}
		}

		private boolean publish() {
			indication = next;
			next = Indication.NORMAL;
			distance = Double.POSITIVE_INFINITY;
			return indication == Indication.NORMAL;
		}
	}

	CbtcSignals(Simulator simulator) {
		this.simulator = simulator;
	}

	public void observe(Face face, @Nullable Position node, float angle, IntAVLTreeSet filter) {
		// Keep the faster survey dormant in dimensions without a loaded CBTC entrance.
		if (node != null && !controlsCbtc(node, angle, filter)) node = null;
		if (Objects.equals(face.node, node) && face.angle == angle && filter.equals(face.filter)) return;
		remove(face);
		if (node == null) return;
		face.node = node;
		face.angle = angle;
		face.filter = filter;
		faces.computeIfAbsent(node, ignored -> new HashSet<>()).add(face);
		watching = true;
	}

	private boolean controlsCbtc(Position node, float angle, IntAVLTreeSet filter) {
		final Map<Position, Rail> rails = simulator.positionsToRail.get(node);
		if (rails != null) {
			for (Rail rail : rails.values()) {
				if (rail.isCbtcEnabled() && rail.getSpeedLimitMetersPerMillisecond(node) > 0 && SignalNetwork.matches(rail, node, angle, filter)) return true;
			}
		}
		return false;
	}

	public void remove(Face face) {
		if (face.node == null) return;
		final Set<Face> atNode = faces.get(face.node);
		if (atNode != null && atNode.remove(face) && atNode.isEmpty()) faces.remove(face.node);
		face.node = null;
		face.next = Indication.NORMAL;
		face.publish();
		affected.remove(face);
		watching = !faces.isEmpty();
	}

	/** One task per dimension, independent of the staggered ordinary signal samples.
	 * Publish the results together so both posts change on the same server tick. */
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
				otherTrains.clear();
				pending = false;
			}
		});
	}

	void consider(Vehicle vehicle) {
		if (vehicle.getTransportMode() != TransportMode.TRAIN || !vehicle.getIsOnRoute()) return;
		if (!vehicle.vehicleExtraData.getIsCurrentlyManual() && HcmtDoors.accepts(vehicle.vehicleExtraData.immutableVehicleCars)) {
			index(vehicle, true);
		} else {
			otherTrains.add(vehicle);
		}
	}

	void finishSurvey() {
		// Only inspect ordinary trains if an equipped cab could be suppressing their lights.
		if (!affected.isEmpty()) {
			for (Vehicle vehicle : otherTrains) index(vehicle, false);
		}
		otherTrains.clear();
		// Retain only active overrides so a departed or removed train clears its old faces.
		affected.removeIf(Face::publish);
	}

	private void index(Vehicle vehicle, boolean automatic) {
		final VehicleExtraData extra = vehicle.vehicleExtraData;
		final List<PathData> path = extra.immutablePath;
		final double progress = ((VehicleSchemaAccessor) vehicle).mtr$getRailProgress();
		int current = Utilities.getIndexFromConditionalList(path, progress);
		if (current < 0 || current >= path.size()) return;
		// At a node the core holds a stopped train exactly at the next rail's
		// start. The leading cab is still on the inbound rail until it departs.
		if (current > 0 && !vehicle.isMoving() && progress == path.get(current).getStartDistance()) current--;
		PathData previous = path.get(current);
		Rail incoming = rail(previous);
		if (incoming == null) return;
		final boolean onCbtc = incoming.isCbtcEnabled();
		boolean continuous = automatic && onCbtc;
		double distance = previous.getEndDistance() - progress;
		int index = current;
		int signals = 0;
		for (int visited = 0; visited < path.size() && signals < LOOKAHEAD; visited++) {
			index = extra.nextPathIndex(index);
			if (index >= path.size() || index == current) break;
			final PathData next = path.get(index);
			final Position node = SignalNetwork.startOf(next);
			if (previous.isOppositeRail(next) || !SignalNetwork.endOf(previous).equals(node)) break;
			final Rail outgoing = rail(next);
			if (outgoing == null || incoming.getStartAngle(node).getOpposite() != outgoing.getStartAngle(node)) break;
			continuous &= outgoing.isCbtcEnabled();
			final boolean stop = previous.getDwellTime() > 0;
			final boolean stationEntry = automatic && !onCbtc && stop && incoming.isPlatform() && !incoming.isCbtcEnabled() && outgoing.isCbtcEnabled() &&
					(previous == path.get(current) || extra.getSpeedTarget() < 0 && extra.getStoppingPoint() == previous.getEndDistance());
			final Indication indication;
			if (stationEntry) {
				final long countdown = vehicle.getDepartureCountdown();
				indication = distance == 0 && countdown >= 0 && countdown <= DEPARTURE_MILLIS ? Indication.DARK : Indication.STOP;
			} else {
				indication = continuous ? Indication.DARK : Indication.NORMAL;
			}
			boolean matched = false;
			for (final Face face : faces.getOrDefault(node, Collections.emptySet())) {
				if (SignalNetwork.matches(outgoing, node, face.angle, face.filter)) {
					if (automatic || affected.contains(face)) {
						face.approach(distance, indication);
						affected.add(face);
					}
					matched = true;
				}
			}
			if (matched) signals++;
			// A conventional train on CBTC also needs its second signal kept lit
			// beyond a scheduled stop, even if the following HCMT can see both.
			if (stop && !onCbtc) break;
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
