package org.mtr.core.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.VehicleUpdate;
import org.mtr.core.path.SidingPathFinder;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.data.TrainPreset;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TransportMode.TRAIN;

class MediumSpeedTest {

	private static final Position A = new Position(0, 64, 0);
	private static final Position B = new Position(200, 64, 0);
	private static final Position C = new Position(400, 64, 0);
	private static final Position MID = new Position(500, 64, 0);
	private static final Position D = new Position(600, 64, 0);
	private static final Position E = new Position(800, 64, 0);
	private static final Position F = new Position(1000, 64, 0);
	private static final Position[] MAIN = {A, B, C, MID, D, E, F};
	private static final double RATE = 0.000004;
	private static final double MEDIUM = 40 / 3600D;
	private final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
			ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
	private Simulator simulator;
	@TempDir Path save;
	private Rail entry, continuation, next;
	private Train leader;

	@BeforeEach
	void connect() {
		simulator = new Simulator("test", new String[]{"test"}, save, false);
		track(A, B, 1);
		track(B, C, 2);
		entry = track(MID, C, 3); // Laid backwards. Only this first part of C–D is configured.
		continuation = track(MID, D, 3);
		next = track(D, E, 4);
		track(E, F, 5);
		simulator.sync();
		entry.setMediumSpeed(C, 40);
		// D–E is empty, but D is at stop because a train cannot clear the block into E–F.
		leader = new Train(850, 0, MAIN);
	}

	@Test
	void legacyRailsStayOffAndDisablingRemovesTheSetting() {
		final JsonObject original = Utilities.getJsonObjectFromData(next);
		assertEquals(0, new Rail(new JsonReader(original)).getMediumSpeed(D));
		next.setMediumSpeed(D, 45);
		next.setMediumSpeed(D, 0);
		assertEquals(original, Utilities.getJsonObjectFromData(next));
		entry.setMediumSpeed(C, 0);
		final Train train = new Train(300, 100, MAIN);
		train.runTo(410);
		assertEquals(100 / 3600D, train.speedNow(), 1E-10);
	}

	@Test
	void directionAndLineCapSurviveRailReplacementAndWorldReload() {
		entry.setMediumSpeed(MID, 65);
		entry.setApproachSpeeds(C, new ApproachSpeeds(MID, D, Collections.singletonMap(E, 30)));
		assertEquals(40, Rail.copy(entry, ObjectArrayList.of("bridge")).getMediumSpeed(C));
		assertEquals(65, Rail.copy(entry, Rail.Shape.QUADRATIC, 10).getMediumSpeed(MID));
		final Rail replacement = Rail.newRail(C, Angle.E, MID, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
				35, 80, false, false, true, false, true, TRAIN);
		new UpdateDataRequest(simulator).addRail(replacement).update();
		simulator.stop();
		final Simulator reloaded = new Simulator("test", new String[]{"test"}, save, false);
		final Rail saved = reloaded.railIdMap.get(entry.getHexId());
		assertEquals(35, saved.getMediumSpeed(C));
		assertEquals(65, saved.getMediumSpeed(MID));
		assertEquals(30, saved.getApproachSpeeds(C).limits.get(E));
	}

	@Test
	void onlyTheLastRailIsRestrictedAndTheFrontCanAccelerateImmediatelyAfterD() {
		entry.setMediumSpeed(C, 0);
		continuation.setMediumSpeed(MID, 40);
		final Train train = new Train(280, 100, MAIN);
		train.runTo(410);
		assertEquals(100 / 3600D, train.speedNow(), 1E-10);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		train.runTo(470);
		assertTrue(train.speedNow() < 100 / 3600D);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed(), "Braking does not change the earlier rail's posted speed");
		train.runTo(500);
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		assertEquals(MEDIUM, train.speedNow(), 1E-10);
		leader = null; // Clear D immediately after the front enters the configured rail.
		while (train.front() < 600) {
			train.tick();
			assertEquals(MEDIUM, train.speedNow(), 1E-10);
		}
		train.tick();
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertTrue(train.speedNow() > MEDIUM);
		assertTrue(train.front() < 630, "The rear is still in C–D");
	}

	@Test
	void cappedCurvesBrakeForTheMediumRailAndReleaseAtItsEnd() {
		for (final TrainPreset preset : TrainPreset.values()) {
			final Train train = new Train(110, 65, TrainPerformanceTest.withProfile(trainData(MAIN), preset, 70));
			train.runTo(400);
			assertEquals(MEDIUM, train.speedNow(), 1E-10, preset.label);
			assertEquals(40, train.vehicleExtraData.getMediumSpeed());
			train.runTo(500);
			assertEquals(0, train.vehicleExtraData.getMediumSpeed());
			train.tick();
			assertTrue(train.speedNow() > MEDIUM, preset.label);
		}
	}

	@Test
	void theFirstRailChecksDAcrossTheSameColourButReleasesAtMidpoint() {
		final Train train = new Train(280, 100, MAIN);
		train.runTo(400);
		assertEquals(MEDIUM, train.speedNow(), 1E-10);
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		train.runTo(500);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		train.tick();
		assertTrue(train.speedNow() > MEDIUM, "D is still red, but this rail has no medium speed");
	}

	@Test
	void theMiddleRailDoesNotRestrictEitherNeighbourOfTheSameColour() {
		final Position split = C.offset(50, 0, 0);
		track(C, split, 3);
		track(split, MID, 3).setMediumSpeed(split, 55);
		simulator.sync();
		final Train train = new Train(300, 100, A, B, C, split, MID, D, E, F);
		train.runTo(425);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		train.runTo(450);
		assertEquals(55, train.vehicleExtraData.getMediumSpeed());
		leader = null;
		train.runTo(500);
		assertEquals(55 / 3600D, train.speedNow(), 1E-10);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		train.tick();
		assertTrue(train.speedNow() > 55 / 3600D);
	}

	@Test
	void adjacentRailsInOneBlockSampleIndependently() {
		continuation.setMediumSpeed(MID, 25);
		final Train train = new Train(390, 40, MAIN);
		train.runTo(420);
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		train.runTo(500);
		assertEquals(25, train.vehicleExtraData.getMediumSpeed());
		assertEquals(25 / 3600D, train.speedNow(), 1E-10);
	}

	@Test
	void clearingBeforeEntryCancelsBrakingAndNeverLatches() {
		final Train train = new Train(300, 100, MAIN);
		train.runTo(350);
		assertTrue(train.speedNow() < 100 / 3600D);
		leader = null;
		train.runTo(405);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertTrue(train.speedNow() > MEDIUM);
	}

	@Test
	void aLaterClearTrainOnTheSamePathDoesNotInheritTheHold() {
		final Train first = new Train(395, 40, MAIN);
		first.runTo(410);
		leader = null;
		// Remove both trains and their reservations before replaying the same generated path.
		frames.forEach(frame -> frame.clear());
		for (int i = 0; i < 2; i++) simulator.rails.forEach(rail -> rail.tick1(simulator));
		final Train second = new Train(300, 100, trainData(first.vehicleExtraData.immutablePath));
		assertSame(first.vehicleExtraData.immutablePath.get(2), second.vehicleExtraData.immutablePath.get(2));
		second.runTo(410);
		assertEquals(0, second.vehicleExtraData.getMediumSpeed());
		assertEquals(100 / 3600D, second.speedNow(), 1E-10);
		assertEquals(40, first.vehicleExtraData.getMediumSpeed());
		assertEquals(100, first.vehicleExtraData.immutablePath.get(2).getSpeedLimitKilometersPerHour());
	}

	@Test
	void reloadingInsideTheEntryRailDoesNotResampleTheSignal() {
		leader = null;
		final Train train = new Train(390, 100, MAIN);
		train.runTo(410);
		final Vehicle resumed = new Vehicle(trainData(MAIN), null, new JsonReader(Utilities.getJsonObjectFromData(train)), simulator);
		leader = new Train(850, 0, MAIN);
		leader.initVehiclePositions(frames.get(1));
		resumed.simulate(50, frames, null);
		assertEquals(0, resumed.vehicleExtraData.getMediumSpeed());
	}

	@Test
	void holdSurvivesSaveAndPartialClientUpdatesAfterTheSignalClears() {
		entry.setMediumSpeed(C, 0);
		continuation.setMediumSpeed(MID, 40);
		final Train train = new Train(490, 40, MAIN);
		train.runTo(510);
		leader = null;
		train.runTo(540);
		final JsonObject saved = Utilities.getJsonObjectFromData(train);
		final Vehicle resumed = new Vehicle(trainData(MAIN), null, new JsonReader(saved), simulator);
		resumed.simulate(50, frames, null);
		assertEquals(40, resumed.vehicleExtraData.getMediumSpeed());
		assertEquals(MEDIUM, resumed.vehicleExtraData.getSpeedTarget(), 1E-10);

		// Only MID–D is visible to the client. The next block is missing.
		train.vehicleExtraData.setStoppingPoint(580);
		final VehicleUpdate sent = new VehicleUpdate(train, train.vehicleExtraData.copy(3));
		final VehicleUpdate received = new VehicleUpdate(new JsonReader(Utilities.getJsonObjectFromData(sent)));
		final Vehicle client = new Vehicle(received.getVehicleExtraData(), null,
				new JsonReader(Utilities.getJsonObjectFromData(received.getVehicle())), new ClientData());
		final VehicleExtraData data = client.vehicleExtraData;
		PathData.writePathCache(data.immutablePath, new ClientData(), TRAIN);
		assertEquals(1, data.immutablePath.size());
		assertEquals(600, data.getMediumSpeedEnd());
		assertEquals(MEDIUM, RailSpeedLimit.posted(data, 0, train.front()), 1E-10);
		train.runTo(605);
		client.updateData(new JsonReader(Utilities.getJsonObjectFromData(train)));
		assertEquals(0, data.getMediumSpeed());
	}

	@Test
	void anUnclearedSignalStillStopsTheTrainAtD() {
		continuation.setMediumSpeed(MID, 40);
		final Train train = new Train(380, 40, MAIN);
		for (int tick = 0; tick < 600; tick++) train.tick();
		assertEquals(600, train.front(), 1E-8);
		assertEquals(0, train.speedNow());
	}

	@Test
	void theOppositeDirectionDoesNotEnableTheRule() {
		entry.setMediumSpeed(C, 0);
		entry.setMediumSpeed(MID, 35);
		final Train train = new Train(300, 100, MAIN);
		train.runTo(410);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertEquals(100 / 3600D, train.speedNow(), 1E-10);
	}

	@Test
	void aTrainTakingAClearExitAtDIsUnaffectedByTheBlockedMainLine() {
		final Position branch = D.offset(200, 0, 20);
		track(D, branch, 6);
		simulator.sync();
		final Train train = new Train(300, 100, A, B, C, MID, D, branch);
		train.runTo(410);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertEquals(100 / 3600D, train.speedNow(), 1E-10);
	}

	@Test
	void aTrainFarAlongAnUncolouredNextRailTriggersTheCustomLimit() {
		next.applyModification(new SignalModification(D, E, true));
		leader = new Train(750, 0, MAIN);
		entry.setMediumSpeed(C, 55);
		final Train train = new Train(300, 100, MAIN);
		train.runTo(410);
		assertEquals(55, train.vehicleExtraData.getMediumSpeed());
		assertEquals(55 / 3600D, train.speedNow(), 1E-10);
	}

	@Test
	void manualDriversReceiveTheLimitAndCanExceedIt() {
		final Train train = new Train(399.5, 60, MAIN);
		train.updateRidingEntities(ObjectArrayList.of(new VehicleRidingEntity(UUID.randomUUID(), 0, 0, 0, 0, false, true, false, false, false, false, false)));
		train.vehicleExtraData.setPowerLevel(Vehicle.POWER_LEVEL_RATIO);
		train.tick();
		leader = null;
		train.tick();
		assertTrue(train.vehicleExtraData.getIsCurrentlyManual());
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		assertTrue(train.speedNow() > 60 / 3600D);
	}

	@Test
	void aLowerPhysicalLimitStillAppliesUntilTheRearClearsD() {
		final Rail slower = Rail.newRail(MID, Angle.E, D, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
				30, 100, false, false, true, false, true, TRAIN);
		new UpdateDataRequest(simulator).addRail(slower).update();
		final Train train = new Train(390, 40, MAIN);
		train.runTo(410);
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		leader = null;
		train.runTo(605);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertEquals(30 / 3600D, train.speedNow(), 1E-10);
		train.runTo(631);
		assertTrue(train.speedNow() > 30 / 3600D);
	}

	@Test
	void aSmallReleaseIsSentEvenWithUnchangedTraction() {
		final Train train = new Train(599.9, 25, MAIN);
		final VehicleExtraData data = train.vehicleExtraData;
		data.setMediumSpeed(80, 600);
		leader = null;
		train.tick();
		assertTrue(train.front() > 600);
		assertEquals(0, data.getMediumSpeed());
		assertEquals(Vehicle.POWER_LEVEL_RATIO, data.getPowerLevel());
		assertTrue(data.checkForUpdate());
		train.tick();
		assertEquals(100 / 3600D, data.getSpeedTarget(), 1E-10);
		assertEquals(Vehicle.POWER_LEVEL_RATIO, data.getPowerLevel());
		assertTrue(data.checkForUpdate());
		train.tick();
		assertFalse(data.checkForUpdate());
	}

	@Test
	void aLowerJunctionLimitStillAppliesUntilTheRearClearsD() {
		continuation.setMediumSpeed(MID, 40);
		continuation.setApproachSpeeds(MID, new ApproachSpeeds(MID, D, Collections.singletonMap(E, 25)));
		final Train train = new Train(390, 40, MAIN);
		train.runTo(510);
		assertEquals(40, train.vehicleExtraData.getMediumSpeed());
		leader = null;
		train.runTo(605);
		assertEquals(0, train.vehicleExtraData.getMediumSpeed());
		assertEquals(25 / 3600D, train.speedNow(), 1E-10);
		train.runTo(631);
		assertTrue(train.speedNow() > 25 / 3600D);
	}

	private Rail track(Position from, Position to, int colour) {
		final Angle angle = from.getX() < to.getX() ? Angle.E : Angle.W;
		final Rail rail = Rail.newRail(from, angle, to, angle.getOpposite(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
				100, 100, false, false, true, false, true, TRAIN);
		final SignalModification paint = new SignalModification(from, to, false);
		paint.putColorToAdd(colour);
		rail.applyModification(paint);
		simulator.rails.add(rail);
		return rail;
	}

	private VehicleExtraData trainData(Position[] nodes) {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 1; i < nodes.length; i++) {
			final Rail rail = simulator.positionsToRail.get(nodes[i - 1]).get(nodes[i]);
			path.add(new PathData(rail, 0, 0, 0, nodes[i - 1], nodes[i]));
		}
		PathData.writePathCache(path, simulator, TRAIN);
		SidingPathFinder.generatePathDataDistances(path, 0);
		ApproachSpeeds.refresh(simulator, path);
		return trainData(path);
	}

	private static VehicleExtraData trainData(List<PathData> path) {
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("test", 30, 3, 6, -6, 0, 0));
		return VehicleExtraData.create(1, 2, 30, cars, ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, path.size() - 1)),
				ObjectArrayList.of(path.get(path.size() - 1)), path.get(0), false, RATE, RATE, true, 120 / 3600D, 10000);
	}

	private final class Train extends Vehicle {

		Train(double front, int kmh, Position... nodes) {
			this(front, kmh, trainData(nodes));
		}

		Train(double front, int kmh, VehicleExtraData extra) {
			super(extra, null, TRAIN, simulator);
			railProgress = front;
			speed = kmh / 3600D;
			nextStoppingIndexAto = nextStoppingIndexManual = extra.immutablePath.size() - 1;
		}

		void tick() {
			simulator.rails.forEach(rail -> rail.tick1(simulator));
			Collections.swap(frames, 0, 1);
			frames.get(1).clear();
			if (leader != null) leader.initVehiclePositions(frames.get(1));
			simulate(50, frames, null);
		}

		void runTo(double target) {
			for (int i = 0; i < 1000 && railProgress < target; i++) {
				final double before = speed;
				tick();
				assertTrue(before - speed <= RATE * 50 + 1E-10, "Exceeded service braking at " + railProgress);
			}
			assertTrue(railProgress >= target, "Stopped at " + railProgress);
		}

		double front() {
			return railProgress;
		}

		double speedNow() {
			return speed;
		}
	}
}
