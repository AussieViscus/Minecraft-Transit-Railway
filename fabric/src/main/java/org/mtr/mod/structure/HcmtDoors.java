package org.mtr.mod.structure;

import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.resource.DoorAnimationType;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** VicTrains E001. Distances are measured back from the leading end of
 * the train. The two cab cars have mirrored, off-centre doorway groups. */
public final class HcmtDoors {
	private static final String FRONT = "melbourne_hcmt_9001_cab_1", REAR = "melbourne_hcmt_9901_cab_2";
	private static final Set<String> CARS = new HashSet<>(Arrays.asList(
			FRONT, "melbourne_hcmt_9101_trailer", "melbourne_hcmt_9201_trailer",
			"melbourne_hcmt_9301_trailer", "melbourne_hcmt_9701_trailer", "melbourne_hcmt_9801_trailer", REAR
	));
	private static final double CAB = 24.648, TRAILER = 22.18;
	static final double[] CAB_OFFSETS = {-101 / 16D, 17 / 16D, 134 / 16D};
	static final double TRAILER_OFFSET = 118 / 16D;
	public static final int COUNT = 21;
	public static final double LENGTH = CAB * 2 + TRAILER * 5;

	public static boolean accepts(List<VehicleCar> cars) {
		if (cars.isEmpty()) return false;
		for (int i = 0; i < cars.size(); i++) if (!CARS.contains(cars.get(i).getVehicleId())) return false;
		return true;
	}

	/** Check the current consist, even when the vehicle ID is reused. */
	public static boolean stopped(Vehicle train) {
		return train.getTransportMode() == TransportMode.TRAIN && !train.isMoving() && train.getIsOnRoute() && accepts(train.vehicleExtraData.immutableVehicleCars);
	}

	public static double distance(int index) {
		if (index < 3) return CAB / 2 + CAB_OFFSETS[index];
		if (index >= COUNT - 3) return LENGTH - (CAB / 2 + CAB_OFFSETS[COUNT - 1 - index]);
		return CAB + (index / 3 - 0.5) * TRAILER + (index % 3 - 1) * TRAILER_OFFSET;
	}

	/** The VicTrains plug doors travel 12.3 model units per leaf. */
	public static double slide(double value, boolean opening) {
		return DoorAnimationType.PLUG_SLOW.getDoorAnimationZ(12.3, false, value, opening) / 12.3;
	}

	/** The server has bogies and the door command, but no client models.
	 * Recover the doorway centres for each supported car in model coordinates.
	 * This also handles a train running back with its other cab leading. */
	public static void sample(Vehicle train, List<Opening> output) {
		final VicTrainDoors fleet = VicTrainDoors.stopped(train);
		if (fleet == null) return;
		final boolean release = train.vehicleExtraData.getDoorMultiplier() > 0;
		for (final ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car : train.getVehicleCarsAndPositions()) {
			if (car.right().size() != 2) continue;
			final ObjectObjectImmutablePair<Vector, Vector> a = car.right().get(0), b = car.right().get(1);
			final Vector first = Vector.getAverage(a.left(), a.right()), last = Vector.getAverage(b.left(), b.right());
			final Vector mid = Vector.getAverage(first, last);
			final double length = Math.hypot(last.x - first.x, last.z - first.z);
			if (length < 1 || Math.abs(last.y - first.y) > 0.1) continue;
			final double dx = (last.x - first.x) / length, dz = (last.z - first.z) / length;
			final double pivot = (car.left().getBogie1Position() + car.left().getBogie2Position()) / 2;
			final String id = car.left().getVehicleId();
			for (double centre : fleet.centres(id)) {
				final double offset = centre - pivot;
				output.add(new Opening(mid.x + dx * offset, mid.y, mid.z + dz * offset, dz, -dx, release, fleet));
			}
		}
	}

	/** Projected onto the track centre, with a unit vector across the track. */
	public static final class Opening {
		public final double x, y, z, acrossX, acrossZ;
		public final boolean release;
		public final VicTrainDoors fleet;

		private Opening(double x, double y, double z, double acrossX, double acrossZ, boolean release, VicTrainDoors fleet) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.acrossX = acrossX;
			this.acrossZ = acrossZ;
			this.release = release;
			this.fleet = fleet;
		}
	}

	private HcmtDoors() {}
}
