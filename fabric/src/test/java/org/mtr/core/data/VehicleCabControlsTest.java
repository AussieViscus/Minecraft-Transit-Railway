package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehicleCabControlsTest {

	private static final double RATE = 0.000004;
	private static final double INITIAL_SPEED = 40 / 3600D;

	@Test
	void nativeDrivingInputsReachPowerServiceBrakeAndEmergencyDetents(@TempDir Path save) {
		final CabVehicle train = new CabVehicle(save, true);
		for (int notch = 1; notch <= 7; notch++) {
			train.input(true, false, true);
			assertEquals(notch, train.vehicleExtraData.getPowerLevel());
		}
		train.input(true, false, true);
		assertEquals(7, train.vehicleExtraData.getPowerLevel());
		for (int notch = 6; notch >= -8; notch--) {
			train.input(false, true, true);
			assertEquals(notch, train.vehicleExtraData.getPowerLevel());
		}
		train.input(false, true, true);
		assertEquals(-8, train.vehicleExtraData.getPowerLevel());
		train.input(true, false, true);
		assertEquals(-7, train.vehicleExtraData.getPowerLevel(), "Release emergency into service braking before selecting traction");
	}

	@Test
	void controllerChangesRealSpeedAndEmergencyBrakesHarderThanService(@TempDir Path save) {
		final CabVehicle powered = new CabVehicle(save.resolve("power"), true);
		for (int i = 0; i < 5; i++) {
			powered.input(true, false, true);
		}
		powered.simulate(250, null, null);
		assertTrue(powered.vehicleExtraData.getIsCurrentlyManual());
		assertTrue(powered.currentSpeed() > INITIAL_SPEED);

		final CabVehicle service = new CabVehicle(save.resolve("service"), true);
		final CabVehicle emergency = new CabVehicle(save.resolve("emergency"), true);
		for (int i = 0; i < 7; i++) {
			service.input(false, true, true);
			emergency.input(false, true, true);
		}
		emergency.input(false, true, true);
		service.simulate(250, null, null);
		emergency.simulate(250, null, null);
		assertTrue(service.currentSpeed() < INITIAL_SPEED);
		assertTrue(emergency.currentSpeed() < service.currentSpeed());
		assertEquals(-8, emergency.vehicleExtraData.getPowerLevel());
	}

	@Test
	void passengerInputsAndAutomaticOnlyServicesDoNotMoveTheController(@TempDir Path save) {
		final CabVehicle passenger = new CabVehicle(save.resolve("passenger"), true);
		passenger.input(true, false, false);
		assertEquals(0, passenger.vehicleExtraData.getPowerLevel());
		final CabVehicle automatic = new CabVehicle(save.resolve("automatic"), false);
		automatic.input(false, true, true);
		assertEquals(0, automatic.vehicleExtraData.getPowerLevel());
	}

	private static VehicleExtraData vehicleData(boolean manualAllowed) {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		cars.add(new VehicleCar("vline_vlocity_front", 23.325805, 2.981379, -7.4923, 7.964407, 0, .1));
		final JsonObject track = new JsonObject();
		track.addProperty("startDistance", 0);
		track.addProperty("endDistance", 5000);
		track.addProperty("speedLimit", 160);
		final VehicleExtraData extraData = VehicleExtraData.create(1, 2, 24, cars, new ObjectArrayList<>(), new ObjectArrayList<>(), new ObjectArrayList<>(),
				new PathData(new JsonReader(track)), false, RATE, RATE, manualAllowed, 160 / 3600D, 10000);
		extraData.setPowerLevel(0);
		return extraData;
	}

	private static final class CabVehicle extends Vehicle {
		private final UUID driver = UUID.randomUUID();

		private CabVehicle(Path save, boolean manualAllowed) {
			super(vehicleData(manualAllowed), null, TransportMode.TRAIN, new Simulator("test", new String[]{"test"}, save, false));
			railProgress = 1000;
			speed = INITIAL_SPEED;
			nextStoppingIndexAto = nextStoppingIndexManual = 3;
		}

		private void input(boolean power, boolean brake, boolean isDriver) {
			final ObjectArrayList<VehicleRidingEntity> riders = new ObjectArrayList<>();
			riders.add(new VehicleRidingEntity(driver, 0, 0, 0, -10, false, isDriver, power, brake, false, false, false));
			updateRidingEntities(riders);
		}

		private double currentSpeed() {
			return speed;
		}
	}
}
