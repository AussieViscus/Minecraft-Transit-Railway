package org.mtr.mod.client;

import org.mtr.core.tool.Vector;
import org.mtr.mod.data.XTrapolis200;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** Driver's chairs in the Victorian Balance pack. All distances are in car-local blocks. */
public final class DriverSeat {

	private static final Map<String, DriverSeat> SEATS = new HashMap<>();
	private static final double REACH = 2.5;

	static {
		// Cushion centre, cab partition, drop from standing and maximum
		// forward eye coordinate. Keep the lean inside the glazing when
		// sliding the driving chair closer to the desk.
		register("melbourne_hcmt_9001_cab_1", "melbourne_hcmt_9901_cab_2", 0.115, 10.387, 9.070, 0.20, 11.322);
		register("mtr_custom_train_melbourne_siemens_front_cab_1", "mtr_custom_train_melbourne_siemens_back_cab_2", 0.356, 10.454, 9.655, 0.20, 11.629);
		register("mtr_custom_train_melbourne_comeng_front_cab_1", "mtr_custom_train_melbourne_comeng_back_cab_2", 0.570, 11.149, 9.852, 0.20, 12.364);
		register("mtr_custom_train_melbourne_xtrapolis_front_cab_1", "mtr_custom_train_melbourne_xtrapolis_back_cab_2", 0, 11.372, 10.714, 0.20, 12.112);
		register(XTrapolis200.CARS.get(0), XTrapolis200.CARS.get(5), 0.32, 10.195, 8.875, 0.20, 11.215);
		register("vline_vlocity_front", "vline_vlocity_rear", 0, 10.277, 9.125, 0.31, 10.677);
	}

	final double x;
	final double z;
	final int facing;
	final double drop;
	private final double partition;
	private final double lean;

	private static void register(String front, String rear, double x, double z, double partition, double drop, double maxEyeZ) {
		SEATS.put(front, new DriverSeat(-1, x, z, partition, drop, maxEyeZ - z));
		SEATS.put(rear, new DriverSeat(1, x, z, partition, drop, maxEyeZ - z));
	}

	private DriverSeat(int facing, double x, double z, double partition, double drop, double lean) {
		this.facing = facing;
		this.x = x * facing;
		this.z = z * facing;
		this.partition = partition;
		this.drop = drop;
		this.lean = lean;
	}

	@Nullable
	public static DriverSeat forCar(String carId) {
		return SEATS.get(carId);
	}

	public boolean inCab(double localZ) {
		return localZ * facing >= partition;
	}

	public double hornPosition() {
		return z + facing;
	}

	/** The floor is the Y origin. Rotate the eye and sightline back into the pitched, turning car. */
	boolean hit(double playerX, double playerZ, double eyeHeight, Vector look, double yaw, double pitch) {
		if (!inCab(playerZ)) {
			return false;
		}
		final Vector eye = new Vector(0, eyeHeight, 0).rotateX(-pitch).add(playerX - x, 0, playerZ - z).multiply(1, 1, facing);
		final Vector direction = look.rotateY(-yaw).rotateX(-pitch).multiply(1, 1, facing);
		// Separate the base, cushion/armrests and backrest so a click above the cushion still reaches the desk.
		return intersects(eye, direction, 0.20, 0, 0.47, -0.2, 0.2) ||
				intersects(eye, direction, 0.34, 0.37, 0.74, -0.31, 0.30) ||
				intersects(eye, direction, 0.28, 0.47, drop > 0.3 ? 1.25 : 1.53, -0.38, -0.10);
	}

	private static boolean intersects(Vector eye, Vector direction, double halfWidth, double minY, double maxY, double minZ, double maxZ) {
		double near = 0;
		double far = REACH;
		for (int axis = 0; axis < 3; axis++) {
			final double start = axis == 0 ? eye.x : axis == 1 ? eye.y : eye.z;
			final double delta = axis == 0 ? direction.x : axis == 1 ? direction.y : direction.z;
			final double min = axis == 0 ? -halfWidth : axis == 1 ? minY : minZ;
			final double max = axis == 0 ? halfWidth : axis == 1 ? maxY : maxZ;
			if (Math.abs(delta) < 1E-8) {
				if (start < min || start > max) {
					return false;
				}
			} else {
				near = Math.max(near, ((delta > 0 ? min : max) - start) / delta);
				far = Math.min(far, ((delta > 0 ? max : min) - start) / delta);
				if (far < near) {
					return false;
				}
			}
		}
		return true;
	}

	public float yaw(double carYaw) {
		return (float) ((facing < 0 ? 180 : 0) - Math.toDegrees(carYaw));
	}

	// Look up through the windscreen under the cab roof. The player stays on the cushion.
	double cameraShift(double carYaw, double carPitch, float viewYaw, float viewPitch) {
		final double forward = Math.cos(Math.toRadians(viewYaw) + carYaw) * facing;
		final double elevation = -viewPitch - facing * Math.toDegrees(carPitch);
		return facing * lean * smooth((elevation - 4) / 33) * smooth((forward - 0.2) / 0.6);
	}

	private static double smooth(double t) {
		final double value = Math.max(0, Math.min(1, t));
		return value * value * (3 - 2 * value);
	}
}
