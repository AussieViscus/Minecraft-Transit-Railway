package org.mtr.mod.data;

import org.mtr.core.data.VehicleCar;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The fixed six-car formation is stored and transmitted as six ordinary vehicle cars. */
public final class XTrapolis200 {

	public static final List<String> CARS = Collections.unmodifiableList(Arrays.asList(
			"melbourne_xt2_8105_cab_1", "melbourne_xt2_8205_trailer", "melbourne_xt2_8305_trailer",
			"melbourne_xt2_8405_trailer", "melbourne_xt2_8505_trailer", "melbourne_xt2_8605_cab_2"
	));

	private static final double CAB_LENGTH = 24.935, INTERMEDIATE_LENGTH = 23.62;
	public static final double LENGTH = CAB_LENGTH * 2 + INTERMEDIATE_LENGTH * (CARS.size() - 2);
	public static final int DOORS = 3 * CARS.size();

	/** Increasing from front to rear in the stored formation, in blocks. */
	public static double doorOffset(int car, int door) {
		return (door - 1) * 7.62 + (car == 0 ? 0.655 : car == CARS.size() - 1 ? -0.655 : 0);
	}

	/** Distance from the leading end, also for the second unit of a pair. */
	public static double doorDistance(int index) {
		final int car = index % DOORS / 3;
		final double centre = car == 0 ? CAB_LENGTH / 2 : car == CARS.size() - 1 ? LENGTH - CAB_LENGTH / 2 : CAB_LENGTH + (car - 0.5) * INTERMEDIATE_LENGTH;
		return index / DOORS * LENGTH + centre + doorOffset(car, index % 3);
	}

	public static boolean isWholeFormation(List<VehicleCar> cars) {
		if (cars.isEmpty() || cars.size() % CARS.size() != 0) return false;
		for (int i = 0; i < cars.size(); i++) {
			if (!CARS.get(i % CARS.size()).equals(cars.get(i).getVehicleId())) return false;
		}
		return true;
	}

	private XTrapolis200() {
	}
}
