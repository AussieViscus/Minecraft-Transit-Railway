package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainSpeedLimitTest {

	private static final double FIFTY = 50 / 3600D;
	private static final double SEVENTY = 70 / 3600D;
	private static final double EIGHTY = 80 / 3600D;
	private static final double NINETY = 90 / 3600D;
	private static final double FAST_LIMIT = 160 / 3600D;
	private static final double SLOW_LIMIT = 110 / 3600D;
	private static final double DECELERATION = 0.000004;

	private static JsonObject section(double start, double end, int kilometersPerHour) {
		final JsonObject json = new JsonObject();
		json.addProperty("startDistance", start);
		json.addProperty("endDistance", end);
		json.addProperty("speedLimit", kilometersPerHour);
		return json;
	}

	private static VehicleExtraData vehicleData() {
		final JsonArray path = new JsonArray();
		path.add(section(0, 20, 80));
		path.add(section(20, 21, 50));
		path.add(section(21, 40, 70));
		path.add(section(40, 200, 80));
		path.add(section(200, Double.MAX_VALUE, 1)); // Repeating-route end marker
		return vehicleData(path, 200, EIGHTY, NINETY);
	}

	private static VehicleExtraData vehicleOnSpeedDrop() {
		final JsonArray path = new JsonArray();
		path.add(section(0, 1000, 160));
		path.add(section(1000, 5000, 110));
		return vehicleData(path, 5000, FAST_LIMIT, FAST_LIMIT);
	}

	private static VehicleExtraData vehicleData(JsonArray path, double distance, double target, double maximum) {
		final JsonObject json = new JsonObject();
		json.add("path", path);
		json.addProperty("railLength", 30);
		json.addProperty("totalVehicleLength", 30);
		json.addProperty("totalDistance", distance);
		json.addProperty("stoppingPoint", distance);
		json.addProperty("speedTarget", target);
		json.addProperty("powerLevel", 5);
		json.addProperty("isManualAllowed", true);
		json.addProperty("manualToAutomaticTime", 10000);
		json.addProperty("maxManualSpeed", maximum);
		json.addProperty("acceleration", 0.000004);
		json.addProperty("deceleration", DECELERATION);
		return new VehicleExtraData(new JsonReader(json));
	}

	private static VehicleExtraData vehicleOnFastTrack(int sidingMaximumKmh, boolean manualAllowed) {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		cars.add(new VehicleCar("test", 30, 3, 6, -6, 0, 0));
		final PathData track = new PathData(new JsonReader(section(0, 5000, 120)));
		return VehicleExtraData.create(1, 2, 30, cars, new ObjectArrayList<>(), new ObjectArrayList<>(), new ObjectArrayList<>(),
				track, false, DECELERATION, DECELERATION, manualAllowed, sidingMaximumKmh / 3600D, 10000);
	}

	@Test
	void speedDependentPowerAndBrakingAffectTheDriverAndClient(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final VehicleExtraData extra = vehicleOnFastTrack(115, true);
		extra.setSpeedCurve(new double[]{30, 1, 1, 80, 0.4, 0.85, 115, 0.23, 0.7});
		final TestVehicle server = new TestVehicle(extra, TransportMode.TRAIN, simulator, 1000, EIGHTY);
		server.setDriver(UUID.randomUUID(), false);
		extra.setPowerLevel(5);
		server.simulate(50, null, null);
		assertEquals(EIGHTY + 0.4E-6 * 50, server.getSpeed(), 1E-12);
		extra.setPowerLevel(-3);
		final double expected = server.getSpeed() - extra.getPerformance().deceleration(server.getSpeed()) * 50 * 3 / 5;
		server.simulate(50, null, null);
		assertEquals(expected, server.getSpeed(), 1E-12);
		final VehicleExtraData copy = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(extra)));
		final TestVehicle client = new TestVehicle(copy, TransportMode.TRAIN, new ClientData(), server.getRailProgress(), server.getSpeed());
		server.simulate(50, null, null);
		client.simulate(50, null, null);
		assertEquals(server.getSpeed(), client.getSpeed(), 1E-12);
		assertEquals(server.getRailProgress(), client.getRailProgress(), 1E-10);
	}

	@Test
	void atoAnticipatesSlowerTrackAndStopsOnThePlatformWithVariableBraking(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final VehicleExtraData extra = vehicleOnSpeedDrop();
		extra.setSpeedCurve(new double[]{30, 1, 1.2, 100, 0.4, 1.0, 160, 0.14, 0.75});
		final TestVehicle train = new TestVehicle(extra, TransportMode.TRAIN, simulator, 90, FAST_LIMIT);
		boolean checkedLimit = false;
		for (int i = 0; i < 6000 && train.getSpeed() > 0; i++) {
			final double before = train.getSpeed();
			train.simulate(50, null, null);
			if (train.getRailProgress() >= 1000 && !checkedLimit) {
				assertEquals(SLOW_LIMIT, train.getSpeed(), 0.00006);
				checkedLimit = true;
			}
			assertTrue(before - train.getSpeed() < 0.00025, "Abrupt braking at " + train.getRailProgress() + " m, " + before * 3600 + " to " + train.getSpeed() * 3600 + " km/h");
		}
		assertTrue(checkedLimit);
		assertEquals(0, train.getSpeed());
		assertEquals(5000, train.getRailProgress(), 1E-6);
	}

	@Test
	void speedCurveRemainsInControlThroughTheSidingCapAndFinalStop(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final JsonArray path = new JsonArray();
		path.add(section(0, 2000, 130));
		path.add(section(2000, 3000, 70));
		final double cap = 97 / 3600D;
		final VehicleExtraData extra = vehicleData(path, 3000, cap, cap);
		extra.setSpeedCurve(new double[]{25, 1.2, 1.1, 60, 0.9, 0.85, 110, 0.5, 0.8});
		extra.setCbtcEnabled(true);
		final TestVehicle train = new TestVehicle(extra, TransportMode.TRAIN, simulator, 90, Siding.ACCELERATION_DEFAULT);
		int cruising = 0;
		boolean clearedLimit = false;
		double lowPower = 0, highPower = 0, highBrake = 0, lowBrake = 0;
		for (int i = 0; i < 5000 && train.getSpeed() > 0; i++) {
			final double before = train.getSpeed();
			train.simulate(50, null, null);
			final double kmh = before * 3600;
			final double rate = (train.getSpeed() - before) * 1E6 / 50;
			assertTrue(train.getSpeed() <= cap);
			if (before == cap && train.getSpeed() == cap) cruising++;
			if (rate > 0 && Math.abs(kmh - 25) < 0.2) lowPower = rate;
			if (rate > 0 && Math.abs(kmh - 90) < 0.2) highPower = rate;
			if (rate < 0 && Math.abs(kmh - 90) < 0.2) highBrake = -rate;
			if (rate < 0 && Math.abs(kmh - 25) < 0.2) lowBrake = -rate;
			if (!clearedLimit && train.getRailProgress() >= 2000) {
				assertEquals(SEVENTY, train.getSpeed(), 0.00006);
				clearedLimit = true;
			}
		}
		assertTrue(cruising > 100 && clearedLimit);
		assertEquals(1.2, lowPower, 0.01);
		assertEquals(0.593, highPower, 0.01);
		assertEquals(0.82, highBrake, 0.01);
		assertEquals(1.1, lowBrake, 0.02);
		assertEquals(0, train.getSpeed());
		assertEquals(3000, train.getRailProgress(), 1E-6);
	}

	@Test
	void driverAndAtoShareTheOriginatingSidingMaximum(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final double limit = 115 / 3600D;
		final TestVehicle train = new TestVehicle(vehicleOnFastTrack(115, true), TransportMode.TRAIN, simulator, 1000, 114 / 3600D);
		final UUID driver = UUID.randomUUID();
		train.setDriver(driver, false);
		train.vehicleExtraData.setPowerLevel(5);
		train.simulate(250, null, null);
		assertTrue(train.vehicleExtraData.getIsCurrentlyManual());
		assertEquals(limit, train.getSpeed());

		train.setDriver(driver, true);
		train.simulate(250, null, null);
		assertFalse(train.vehicleExtraData.getIsCurrentlyManual());
		assertEquals(limit, train.vehicleExtraData.getSpeedTarget());
		assertEquals(limit, train.getSpeed());

		final TestVehicle unmanned = new TestVehicle(vehicleOnFastTrack(115, false), TransportMode.TRAIN, simulator, 1000, 114 / 3600D);
		unmanned.simulate(250, null, null);
		assertEquals(limit, unmanned.vehicleExtraData.getSpeedTarget());
		assertEquals(limit, unmanned.getSpeed());
	}

	@Test
	void unsetSidingMaximumAndExplicitOneKmhSurviveSerialization() {
		final VehicleExtraData unset = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(vehicleOnFastTrack(0, false))));
		final VehicleExtraData walkingSpeed = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(vehicleOnFastTrack(1, false))));
		assertEquals(Double.POSITIVE_INFINITY, unset.getSidingSpeedLimit());
		assertEquals(1 / 3600D, unset.getMaxManualSpeed());
		assertEquals(1 / 3600D, walkingSpeed.getSidingSpeedLimit());
	}

	@Test
	void staleTractionCannotPushTheClientAboveTheSidingMaximum() {
		for (final boolean manual : new boolean[]{false, true}) {
			final VehicleExtraData extraData = vehicleOnFastTrack(115, true);
			extraData.setIsCurrentlyManual(manual);
			extraData.setPowerLevel(5);
			extraData.setSpeedTarget(120 / 3600D);
			extraData.setStoppingPoint(5000);
			final TestVehicle train = new TestVehicle(extraData, TransportMode.TRAIN, new ClientData(), 1000, 114 / 3600D);
			train.simulate(250, null, null);
			assertEquals(115 / 3600D, train.getSpeed());
		}
	}

	@Test
	void slowestOccupiedRailReleasesAtTheRearBoundary() {
		final List<PathData> path = vehicleData().immutablePath;
		assertEquals(EIGHTY, RailSpeedLimit.occupied(path, 0, -15));
		assertEquals(FIFTY, RailSpeedLimit.occupied(path, 3, Math.nextDown(21D)));
		assertEquals(SEVENTY, RailSpeedLimit.occupied(path, 3, 21));
		assertEquals(EIGHTY, RailSpeedLimit.occupied(path, 3, 40));
		assertEquals(EIGHTY, RailSpeedLimit.occupied(path, 4, 170));
		assertEquals(Double.POSITIVE_INFINITY, RailSpeedLimit.occupied(path, -1, 0));
	}

	@Test
	void automaticTrainRaisesItsTargetOnlyAfterEachRearClearance(@TempDir Path save) throws Exception {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, simulator, 50, FIFTY);
		train.simulate(50, null, null);
		assertEquals(FIFTY, train.vehicleExtraData.getSpeedTarget());
		train.assertMovement(FIFTY, 50 + 50 * FIFTY);
		train.simulate(50, null, null); // Rear passes 21 m during this tick.
		train.simulate(50, null, null);
		assertEquals(SEVENTY, train.vehicleExtraData.getSpeedTarget());
	}

	@Test
	void atoAppliesTheServiceBrakeWhenTakingOverAnOverspeedTrain(@TempDir Path save) throws Exception {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, simulator, 19, SEVENTY);
		final UUID driver = UUID.randomUUID();
		train.setDriver(driver, false);
		train.simulate(100, null, null);
		assertTrue(train.vehicleExtraData.getIsCurrentlyManual());
		assertEquals(NINETY, train.vehicleExtraData.getSpeedTarget());
		assertTrue(train.getSpeed() > SEVENTY);

		// The front has passed the short 50 km/h rail; the rear is still on its approach.
		train.setDriver(driver, true);
		double expectedSpeed = train.getSpeed();
		final int ticksToLimit = (int) Math.ceil((expectedSpeed - FIFTY) / (DECELERATION * 50));
		for (int i = 0; i <= ticksToLimit; i++) {
			train.simulate(50, null, null);
			expectedSpeed = Math.max(FIFTY, expectedSpeed - DECELERATION * 50);
			assertFalse(train.vehicleExtraData.getIsCurrentlyManual());
			assertEquals(FIFTY, train.vehicleExtraData.getSpeedTarget());
			assertEquals(expectedSpeed, train.getSpeed(), 1E-10);
		}
	}

	@Test
	void lateAtoTakeoverBrakesContinuouslyAcrossTheSpeedDrop(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TestVehicle train = new TestVehicle(vehicleOnSpeedDrop(), TransportMode.TRAIN, simulator, 995, FAST_LIMIT);
		final UUID driver = UUID.randomUUID();
		train.setDriver(driver, false);
		train.simulate(50, null, null);
		assertTrue(train.vehicleExtraData.getIsCurrentlyManual());
		double front = 995 + FAST_LIMIT * 50;
		train.assertMovement(FAST_LIMIT, front);

		// ATO takes over just before the 1000 m boundary and crosses it on the second braking tick.
		train.setDriver(driver, true);
		double expectedSpeed = FAST_LIMIT;
		while (expectedSpeed > SLOW_LIMIT) {
			train.simulate(50, null, null);
			expectedSpeed = Math.max(SLOW_LIMIT, expectedSpeed - DECELERATION * 50);
			front += expectedSpeed * 50;
			assertFalse(train.vehicleExtraData.getIsCurrentlyManual());
			assertEquals(-Vehicle.POWER_LEVEL_RATIO, train.vehicleExtraData.getPowerLevel());
			assertEquals(SLOW_LIMIT, train.vehicleExtraData.getSpeedTarget());
			train.assertMovement(expectedSpeed, front);
		}
		train.simulate(50, null, null);
		train.assertMovement(SLOW_LIMIT, front + SLOW_LIMIT * 50);
	}

	@Test
	void continuousAtoReachesTheLowerLimitBeforeEnteringTheRail(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TestVehicle train = new TestVehicle(vehicleOnSpeedDrop(), TransportMode.TRAIN, simulator, 800, FAST_LIMIT);
		double front = 800;
		for (int i = 0; i < 150; i++) {
			final double previousSpeed = train.getSpeed();
			train.simulate(50, null, null);
			assertTrue(previousSpeed - train.getSpeed() <= DECELERATION * 50 + 1E-10);
			front += train.getSpeed() * 50;
			if (front >= 1000) {
				train.assertMovement(SLOW_LIMIT, front);
			}
		}
		assertTrue(front >= 1000);
	}

	@Test
	void manualDriverCanAccelerateToTrainMaximumOnSlowerRail(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TestVehicle train = new TestVehicle(vehicleOnSpeedDrop(), TransportMode.TRAIN, simulator, 999, 159 / 3600D);
		train.setDriver(UUID.randomUUID(), false);
		train.simulate(50, null, null);
		assertTrue(train.getSpeed() > 159 / 3600D);
		train.simulate(50, null, null);
		assertTrue(train.vehicleExtraData.getIsCurrentlyManual());
		assertEquals(FAST_LIMIT, train.getSpeed());
	}

	@Test
	void clientUsesTheSyncedDrivingModeAcrossASpeedBoundary() {
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, new ClientData(), 19, EIGHTY);
		final JsonObject update = new JsonObject();
		update.addProperty("isCurrentlyManual", true);
		train.vehicleExtraData.updateData(new JsonReader(update));
		train.simulate(100, null, null);
		train.assertMovement(EIGHTY, 19 + 100 * EIGHTY);

		update.addProperty("isCurrentlyManual", false);
		train.vehicleExtraData.updateData(new JsonReader(update));
		train.simulate(50, null, null);
		final double brakingSpeed = EIGHTY - DECELERATION * 50;
		train.assertMovement(brakingSpeed, 19 + 100 * EIGHTY + 50 * brakingSpeed);
	}

	@Test
	void anOverspeedTrainCrossingAnotherRestrictionTakesOneBrakingStep() {
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, new ClientData(), 19, NINETY);
		train.simulate(100, null, null); // Crosses the 80/50 boundary while the brake is already applied.
		final double brakingSpeed = NINETY - DECELERATION * 100;
		train.assertMovement(brakingSpeed, 19 + 100 * brakingSpeed);
	}

	@Test
	void clientBrakesOnceAcrossAShortRestrictionEvenWithStaleTraction() {
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, new ClientData(), 19, EIGHTY);
		// The front crosses both ends of the 50 km/h rail in a single tick.
		train.simulate(200, null, null);
		final double brakingSpeed = EIGHTY - DECELERATION * 200;
		train.assertMovement(brakingSpeed, 19 + 200 * brakingSpeed);
	}

	@Test
	void clientPredictionHonoursTheWholeTrainAndPreservesOtherTransportModes() {
		final TestVehicle train = new TestVehicle(TransportMode.TRAIN, new ClientData(), 50, FIFTY);
		train.simulate(50, null, null);
		train.assertMovement(FIFTY, 50 + 50 * FIFTY);

		final TestVehicle boat = new TestVehicle(TransportMode.BOAT, new ClientData(), 50, EIGHTY);
		boat.simulate(50, null, null);
		boat.assertMovement(EIGHTY, 50 + 50 * EIGHTY);
	}

	static final class TestVehicle extends Vehicle {

		private TestVehicle(TransportMode mode, Data data, double front, double initialSpeed) {
			this(vehicleData(), mode, data, front, initialSpeed);
		}

		TestVehicle(VehicleExtraData extraData, TransportMode mode, Data data, double front, double initialSpeed) {
			super(extraData, null, mode, data);
			railProgress = front;
			speed = initialSpeed;
			nextStoppingIndexAto = nextStoppingIndexManual = 3;
		}

		private void assertMovement(double expectedSpeed, double expectedFront) {
			assertEquals(expectedSpeed, speed, 1E-10);
			assertEquals(expectedFront, railProgress, 1E-10);
		}

		void setDriver(UUID driver, boolean toggleAto) {
			final ObjectArrayList<VehicleRidingEntity> riders = new ObjectArrayList<>();
			riders.add(new VehicleRidingEntity(driver, 0, 0, 0, 0, false, true, false, false, false, toggleAto, false));
			updateRidingEntities(riders);
		}

		double getSpeed() {
			return speed;
		}

		double getRailProgress() {
			return railProgress;
		}
	}
}
