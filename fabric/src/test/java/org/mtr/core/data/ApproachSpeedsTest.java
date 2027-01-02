package org.mtr.core.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.TrainSpeedLimitTest.TestVehicle;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.path.SidingPathFinder;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.data.TrainPreset;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TransportMode.TRAIN;

class ApproachSpeedsTest {

	private static final Position BEFORE = new Position(-200, 64, 0);
	private static final Position A = new Position(0, 64, 0);
	private static final Position B = new Position(200, 64, 0);
	private static final Position C = new Position(400, 64, 0);
	private static final Position D = new Position(600, 64, 0);
	private static final Position F = new Position(600, 64, 20);
	private static final double ACCELERATION = 0.000004;
	@TempDir Path save;
	private Simulator simulator;
	private Rail ab, bc, cf;

	@BeforeEach
	void connect() {
		simulator = new Simulator("test", new String[]{"test"}, save, false);
		track(BEFORE, A, 100);
		ab = track(A, B, 100);
		bc = track(C, B, 100); // Laid in the opposite order to the train's direction of travel.
		track(C, D, 100);
		cf = track(C, F, 40);
		simulator.sync();
		ab.setApproachSpeeds(A, new ApproachSpeeds(B, C, Collections.singletonMap(F, 60)));
		bc.setApproachSpeeds(B, new ApproachSpeeds(B, C, Collections.singletonMap(F, 40)));
	}

	@Test
	void directionsSurviveStyleShapeAndSpeedEditsAndWorldReload() {
		assertNull(ab.getApproachSpeeds(B));
		ab.setApproachSpeeds(B, new ApproachSpeeds(B, A, Collections.singletonMap(BEFORE, 50)));
		assertRules(Rail.copy(ab, ObjectArrayList.of("bridge")));
		assertRules(Rail.copy(ab, Rail.Shape.QUADRATIC, 10));

		final Rail replacement = rail(B, Angle.W, A, Angle.E, 90);
		new UpdateDataRequest(simulator).addRail(replacement).update();
		final Rail updated = simulator.railIdMap.get(ab.getHexId());
		assertEquals(90, updated.getSpeedLimitKilometersPerHour(false));
		assertRules(updated);
		simulator.stop();
		final Simulator reloaded = new Simulator("test", new String[]{"test"}, save, false);
		assertRules(reloaded.railIdMap.get(ab.getHexId()));
	}

	private static void assertRules(Rail rail) {
		final ApproachSpeeds forward = rail.getApproachSpeeds(A);
		assertNotNull(forward);
		assertEquals(B, forward.approach);
		assertEquals(C, forward.junction);
		assertEquals(Collections.singletonMap(F, 60), forward.limits);
		final ApproachSpeeds reverse = rail.getApproachSpeeds(B);
		assertNotNull(reverse);
		assertEquals(B, reverse.approach);
		assertEquals(A, reverse.junction);
		assertEquals(Collections.singletonMap(BEFORE, 50), reverse.limits);
	}

	@Test
	void refreshingEachRouteIndependentlyLeavesTheSharedRailsAlone() {
		final ObjectArrayList<PathData> diverging = path(A, B, C, F);
		final ObjectArrayList<PathData> straight = path(A, B, C, D);
		assertTrue(ApproachSpeeds.refresh(simulator, diverging));
		assertFalse(ApproachSpeeds.refresh(simulator, diverging));
		assertFalse(ApproachSpeeds.refresh(simulator, straight));
		assertLimits(straight, 100, 100, 100);
		assertLimits(diverging, 60, 40, 40);
		assertEquals(100, ab.getSpeedLimitKilometersPerHour(false));
		assertEquals(100, bc.getSpeedLimitKilometersPerHour(false));
		assertEquals(100, new PathData(new JsonReader(Utilities.getJsonObjectFromData(diverging.get(0)))).getSpeedLimitKilometersPerHour());

		ab.setApproachSpeeds(A, null);
		assertTrue(ApproachSpeeds.refresh(simulator, diverging));
		assertLimits(diverging, 100, 40, 40);
		simulator.rails.remove(cf);
		simulator.sync();
		assertTrue(ApproachSpeeds.refresh(simulator, diverging));
		assertLimits(diverging, 100, 100, 40);
	}

	@Test
	void aLowerPhysicalRailSpeedAlwaysWins() {
		final ObjectArrayList<PathData> diverging = path(A, B, C, F);
		ApproachSpeeds.refresh(simulator, diverging);
		final Rail slower = rail(A, Angle.E, B, Angle.W, 50);
		new UpdateDataRequest(simulator).addRail(slower).update();
		assertTrue(ApproachSpeeds.refresh(simulator, diverging));
		assertLimits(diverging, 50, 40, 40);
		slower.setApproachSpeeds(A, null);
		ApproachSpeeds.refresh(simulator, diverging);
		assertLimits(diverging, 50, 40, 40);
	}

	@Test
	void onlyTheExactIncomingRailOnTheSameLegCounts() {
		final Position alternate = new Position(300, 64, 10);
		track(B, alternate, 100);
		track(alternate, C, 100);
		simulator.sync();
		assertFalse(ApproachSpeeds.refresh(simulator, path(A, B, alternate, C, F)));
		assertFalse(ApproachSpeeds.refresh(simulator, path(B, A, BEFORE)));
		assertFalse(ApproachSpeeds.refresh(simulator, path(A, B, C)));

		final ObjectArrayList<PathData> stopped = pathWithStop(0, A, B, C, F);
		ApproachSpeeds.refresh(simulator, stopped);
		assertLimits(stopped, 100, 40, 40);
		final ObjectArrayList<PathData> reversed = path(A, B, A, B, C, F);
		ApproachSpeeds.refresh(simulator, reversed);
		assertLimits(reversed, 100, 100, 60, 40, 40);
	}

	@Test
	void aSecondVisitToTheJunctionCannotChangeTheFirstApproach() {
		final Position p = new Position(700, 64, 100), q = new Position(600, 64, 200);
		final Position r = new Position(200, 64, 200), s = new Position(100, 64, 100);
		simulator.rails.add(rail(D, Angle.E, p, Angle.N, 100));
		simulator.rails.add(rail(p, Angle.S, q, Angle.E, 100));
		track(q, r, 100);
		simulator.rails.add(rail(r, Angle.W, s, Angle.S, 100));
		simulator.rails.add(rail(s, Angle.N, B, Angle.W, 100));
		simulator.sync();
		final ObjectArrayList<PathData> loop = path(A, B, C, D, p, q, r, s, B, C, F);
		assertTrue(ApproachSpeeds.refresh(simulator, loop));
		assertLimits(loop, 100, 100, 100, 100, 100, 100, 100, 100, 40, 40);
	}

	@Test
	void atoBrakesBeforeBothApproachRailsOnlyWhenDiverging() {
		for (final Position exit : new Position[]{D, F}) {
			double front = 110;
			final TestVehicle train = new TestVehicle(trainData(exit), TRAIN, simulator, front, 100 / 3600D);
			for (int tick = 0; tick < 500 && front < 420; tick++) {
				final double before = train.getSpeed();
				train.simulate(50, null, null);
				assertTrue(before - train.getSpeed() <= ACCELERATION * 50 + 1E-10);
				front += train.getSpeed() * 50;
				if (front >= 400) {
					assertEquals((exit == F ? 40 : 100) / 3600D, train.getSpeed(), 1E-10);
				} else if (front >= 200 && front < 300) {
					assertEquals((exit == F ? 60 : 100) / 3600D, train.getSpeed(), 1E-10);
				}
			}
			assertTrue(front >= 420);
		}
	}

	@Test
	void cappedCurvesTakeBothApproachLimitsOnlyOnTheDivergingRoute() {
		for (final TrainPreset preset : TrainPreset.values()) {
			for (final Position exit : new Position[]{D, F}) {
				final VehicleExtraData data = TrainPerformanceTest.withProfile(trainData(exit), preset, 65);
				final TestVehicle train = new TestVehicle(data, TRAIN, simulator, 110, 65 / 3600D);
				for (final int boundary : new int[]{200, 400}) {
					for (int tick = 0; tick < 500 && train.getRailProgress() < boundary; tick++) {
						train.simulate(50, null, null);
					}
					assertTrue(train.getRailProgress() >= boundary, preset.label);
					final int speed = exit == D ? 65 : boundary == 200 ? 60 : 40;
					assertEquals(speed, train.getSpeed() * 3600, 1E-6, preset.label);
				}
			}
		}
	}

	@Test
	void manualDriverCanExceedThePostedLimitEvenWhenClientCannotSeeTheJunction() {
		final VehicleExtraData data = trainData(F);
		final TestVehicle train = new TestVehicle(data, TRAIN, simulator, 250, 70 / 3600D);
		train.setDriver(UUID.randomUUID(), false);
		data.setPowerLevel(Vehicle.POWER_LEVEL_RATIO);
		train.simulate(50, null, null);
		assertTrue(data.getIsCurrentlyManual());
		assertTrue(train.getSpeed() > 70 / 3600D);

		// A signal limits the transmitted path to A-B. The HUD still needs the resolved limit.
		data.setStoppingPoint(350);
		final VehicleExtraData client = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(data.copy(1))));
		PathData.writePathCache(client.immutablePath, new ClientData(), TRAIN);
		assertLimits(client.immutablePath, 60);
		assertEquals(60 / 3600D, RailSpeedLimit.occupied(client.immutablePath, 0, 220));
	}

	@Test
	void generatedTimetableAndAnAlreadySpawnedTrainUseTheSameApproach() throws ReflectiveOperationException {
		final Position yard = BEFORE.offset(-120, 0, 0), yardExit = yard.offset(30, 0, 0);
		final Position start = BEFORE.offset(-30, 0, 0);
		simulator.rails.add(Rail.newSidingRail(yard, Angle.E, yardExit, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		track(yardExit, start, 100);
		final Siding siding = new Siding(yard, yardExit, 30, TRAIN, simulator);
		siding.setVehicleCars(ObjectArrayList.of(new VehicleCar("test", 20, 3, 6, -6, 0, 0)));
		siding.setAcceleration(ACCELERATION);
		siding.setDeceleration(ACCELERATION);
		simulator.sidings.add(siding);
		final Route route = new Route(TRAIN, simulator);
		route.getRoutePlatforms().add(platform(start, BEFORE));
		route.getRoutePlatforms().add(platform(F, F.offset(30, 0, 0)));
		simulator.routes.add(route);
		final Depot depot = new Depot(TRAIN, simulator);
		depot.setCorners(yard, yardExit);
		depot.getRouteIds().add(route.getId());
		depot.setRepeatInfinitely(true);
		simulator.depots.add(depot);
		generate(depot, siding);
		final long restrictedTime = siding.getJourneyTime();
		siding.simulateTrain(50, null);
		final java.lang.reflect.Field vehicles = Siding.class.getDeclaredField("vehicles");
		vehicles.setAccessible(true);
		final VehicleExtraData train = ((Vehicle) ((java.util.Set<?>) vehicles.get(siding)).iterator().next()).vehicleExtraData;
		final PathData first = train.immutablePath.stream().filter(section -> section.getRail() == ab).findFirst().get();
		assertEquals(60, first.getSpeedLimitKilometersPerHour());
		assertEquals(40, train.immutablePath.stream().filter(section -> section.getRail() == bc).findFirst().get().getSpeedLimitKilometersPerHour());
		assertEquals(100, depot.getPath().stream().filter(section -> section.getRail() == ab).findFirst().get().getSpeedLimitKilometersPerHour());
		train.checkForUpdate();
		ab.setApproachSpeeds(A, null);
		bc.setApproachSpeeds(B, null);
		siding.refreshApproachSpeeds();
		assertEquals(100, first.getSpeedLimitKilometersPerHour());
		assertTrue(train.checkForUpdate());
		assertFalse(train.checkForUpdate());
		generate(depot, siding);
		assertTrue(siding.getJourneyTime() > 0 && siding.getJourneyTime() < restrictedTime);
		final long constantTime = siding.getJourneyTime();
		siding.setSpeedCurve(10, 0.45, 0.88, 45, 0.3, 0.82, 100, 0.15, 0.75);
		generate(depot, siding);
		assertTrue(siding.getJourneyTime() > constantTime);
		siding.simulateTrain(50, null);
		final Vehicle scaled = (Vehicle) ((java.util.Set<?>) vehicles.get(siding)).iterator().next();
		assertTrue(scaled.vehicleExtraData.getPerformance().scaled());
	}

	private RoutePlatformData platform(Position from, Position to) {
		simulator.rails.add(Rail.newPlatformRail(from, Angle.E, to, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		final Platform platform = new Platform(from, to, TRAIN, simulator);
		simulator.platforms.add(platform);
		return new RoutePlatformData(platform.getId());
	}

	private void generate(Depot depot, Siding siding) {
		simulator.sync();
		Depot.generateDepots(simulator, ObjectArrayList.of(depot));
		for (int i = 0; i < 100; i++) {
			depot.tick();
			siding.tick();
		}
		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, depot.getLastGeneratedStatus());
	}

	@Test
	void clearingTheOnlyRuleRestoresTheOriginalRailData() {
		final Rail original = rail(A, Angle.E, B, Angle.W, 100);
		final JsonObject legacy = Utilities.getJsonObjectFromData(original);
		assertNull(new Rail(new JsonReader(legacy)).getApproachSpeeds(A));
		ab.setApproachSpeeds(A, null);
		assertEquals(legacy, Utilities.getJsonObjectFromData(ab));
	}

	private VehicleExtraData trainData(Position exit) {
		final ObjectArrayList<PathData> path = path(BEFORE, A, B, C, exit);
		ApproachSpeeds.refresh(simulator, path);
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("test", 30, 3, 6, -6, 0, 0));
		return VehicleExtraData.create(1, 2, 30, cars, ObjectArrayList.of(path.get(0)), ObjectArrayList.of(path.get(1), path.get(2)),
				ObjectArrayList.of(path.get(3)), path.get(0), false, ACCELERATION, ACCELERATION, true, 120 / 3600D, 10000);
	}

	private ObjectArrayList<PathData> path(Position... nodes) {
		return pathWithStop(-1, nodes);
	}

	private ObjectArrayList<PathData> pathWithStop(int stop, Position... nodes) {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i < nodes.length - 1; i++) {
			final Rail rail = simulator.positionsToRail.get(nodes[i]).get(nodes[i + 1]);
			path.add(new PathData(rail, 0, i == stop ? 1000 : 0, 0, nodes[i], nodes[i + 1]));
		}
		PathData.writePathCache(path, simulator, TRAIN);
		SidingPathFinder.generatePathDataDistances(path, 0);
		return path;
	}

	private static void assertLimits(List<PathData> path, int... limits) {
		assertEquals(limits.length, path.size());
		for (int i = 0; i < limits.length; i++) {
			assertEquals(limits[i], path.get(i).getSpeedLimitKilometersPerHour(), "Section " + i);
		}
	}

	private Rail track(Position from, Position to, int speed) {
		final Angle angle = from.getX() < to.getX() ? Angle.E : Angle.W;
		final Rail rail = rail(from, angle, to, angle.getOpposite(), speed);
		simulator.rails.add(rail);
		return rail;
	}

	private static Rail rail(Position from, Angle start, Position to, Angle end, int speed) {
		return Rail.newRail(from, start, to, end, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), speed, speed,
				false, false, true, false, true, TRAIN);
	}
}
