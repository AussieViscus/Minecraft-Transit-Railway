package org.mtr.mod.structure;

import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleCar;
import org.mtr.mod.data.XTrapolis200;
import org.mtr.mod.resource.DoorAnimationType;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** The server has no resource pack. Mirror the Balance doorway centres
 * (including the flipped cab models) for Metro Tunnel screen collision. */
public enum VicTrainDoors {
	HCMT(DoorAnimationType.PLUG_SLOW, 12.3),
	COMENG(DoorAnimationType.STANDARD, 11.456),
	SIEMENS(DoorAnimationType.PLUG_FAST, 15.456),
	XTRAPOLIS(DoorAnimationType.STANDARD, 11.808),
	XT2(DoorAnimationType.STANDARD, 14.528),
	VLOCITY(DoorAnimationType.PLUG_SLOW, 17.6);

	private static final Map<String, VicTrainDoors> FLEETS = new HashMap<>();
	private final Map<String, double[]> offsets = new HashMap<>();
	private final DoorAnimationType animation;
	private final double travel;

	static {
		HCMT.cabs("melbourne_hcmt_9001_cab_1", "melbourne_hcmt_9901_cab_2", HcmtDoors.CAB_OFFSETS);
		for (int number : new int[]{9101, 9201, 9301, 9701, 9801}) {
			HCMT.car("melbourne_hcmt_" + number + "_trailer", -HcmtDoors.TRAILER_OFFSET, 0, HcmtDoors.TRAILER_OFFSET);
		}
		final double[] comeng = {-7.621, -0.001, 7.619}, siemens = {-5.827, 5.821};
		COMENG.metro("comeng", comeng, comeng);
		SIEMENS.metro("siemens", siemens, siemens);
		XTRAPOLIS.metro("xtrapolis", new double[]{-9.0825, 0.369, 9.8285}, new double[]{-9.451, 0, 9.46});
		for (int i = 0; i < XTrapolis200.CARS.size(); i++) {
			XT2.car(XTrapolis200.CARS.get(i), XTrapolis200.doorOffset(i, 0), XTrapolis200.doorOffset(i, 1), XTrapolis200.doorOffset(i, 2));
		}
		VLOCITY.cabs("vline_vlocity_front", "vline_vlocity_rear", -8.33303, 10.37332);
		VLOCITY.car("vline_vlocity_middle", -10.10434, 10.10199);
	}

	VicTrainDoors(DoorAnimationType animation, double travel) {
		this.animation = animation;
		this.travel = travel;
	}

	private void metro(String name, double[] cab, double[] trailer) {
		final String prefix = "mtr_custom_train_melbourne_" + name;
		cabs(prefix + "_front_cab_1", prefix + "_back_cab_2", cab);
		car(prefix + "_carriage_trailer", trailer);
	}

	private void cabs(String front, String back, double... centres) {
		car(front, centres);
		final double[] flipped = new double[centres.length];
		for (int i = 0; i < centres.length; i++) flipped[i] = -centres[i];
		car(back, flipped);
	}

	private void car(String id, double... centres) {
		FLEETS.put(id, this);
		offsets.put(id, centres);
	}

	@Nullable
	public static VicTrainDoors stopped(Vehicle train) {
		if (train.getTransportMode() != TransportMode.TRAIN || train.isMoving() || !train.getIsOnRoute()) return null;
		VicTrainDoors fleet = null;
		for (VehicleCar car : train.vehicleExtraData.immutableVehicleCars) {
			final VicTrainDoors current = FLEETS.get(car.getVehicleId());
			if (current == null || fleet != null && current != fleet) return null;
			fleet = current;
		}
		return fleet;
	}

	double[] centres(String id) {
		return offsets.get(id);
	}

	public double slide(double value, boolean opening) {
		return animation.getDoorAnimationZ(travel, false, value, opening) / travel;
	}
}
