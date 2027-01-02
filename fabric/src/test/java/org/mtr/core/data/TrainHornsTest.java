package org.mtr.core.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TrainHorns.Cue.*;

class TrainHornsTest implements TrainHorns.Dispatcher {
	private final List<TrainHorns.Cue> cues = new ArrayList<>();
	private final List<Double> locations = new ArrayList<>();
	private final List<Integer> cabs = new ArrayList<>();
	private Simulator simulator;

	@BeforeEach
	void prepare(@TempDir Path save) {
		simulator = new Simulator("test", new String[]{"test"}, save, false);
		TrainHorns.connect(simulator, this);
	}

	@AfterEach
	void disconnect() {
		TrainHorns.connect(simulator, null);
	}

	@Override
	public int legacyHorns(String model) {
		return model.equals("legacy") ? 3 : 0;
	}

	@Override
	public void accept(Vehicle train, int car, TrainHorns.Cue cue, PathData section) {
		cues.add(cue);
		cabs.add(car);
		locations.add(((Train) train).front());
	}

	@Test
	void fromRestAtASignalWarnOnceThenMoveAfter1800ms() {
		for (double start : new double[]{142, 200}) {
			cues.clear();
			final Train train = new Train(simulator, data(3, -1), start, 0, -1);
			for (int i = 0; i < 36; i++) {
				train.simulate(50, null, null);
				assertFalse(train.isMoving());
				assertEquals(1800 - i * 50, train.getDepartureCountdown());
				assertEquals(List.of(DEPARTURE), cues);
			}
			train.simulate(50, null, null);
			assertTrue(train.isMoving());
			assertEquals(List.of(DEPARTURE), cues);
		}
	}

	@Test
	void doorInterlockAndWarningOverlapAndUseTheLeadingCab() {
		final Train train = new Train(simulator, data(3, 1), 200, 0, 1);
		train.reverse();
		int sounded = -1;
		for (int i = 0; i <= 260; i++) {
			train.simulate(50, null, null);
			if (!cues.isEmpty() && sounded < 0) sounded = i;
			if (train.isMoving()) {
				assertEquals(List.of(DEPARTURE), cues);
				assertEquals(List.of(1), cabs);
				assertEquals(36, i - sounded);
				assertTrue(i >= 200 && i < 204, "The warning must fit inside the dwell");
				return;
			}
		}
		fail("The train did not leave");
	}

	@Test
	void signalReplacedDuringTheWarningRequiresANewClearance() {
		final Train train = new Train(simulator, data(3, -1), 142, 0, -1);
		final TrainHorns horns = new TrainHorns();
		assertEquals(1800, horns.remaining(this, train, false, 0, 50));
		assertEquals(900, horns.remaining(this, train, false, 0, 900));
		horns.cancel();
		assertEquals(1800, horns.remaining(this, train, false, 0, 50));
		assertEquals(List.of(DEPARTURE, DEPARTURE), cues);
	}

	@Test
	void aReservedSignalSuppressesTheApproachAndHoldsTheDepartureUntilClear() {
		final Train train = new Train(simulator, data(3, -1), 142, 0.01, -1);
		final PathData platform = train.vehicleExtraData.immutablePath.get(2);
		final Rail rail = platform.getRail();
		final SignalModification signal = new SignalModification(platform.getOrderedPosition1(), platform.getOrderedPosition2(), false);
		signal.putColorToAdd(0xFF0000);
		rail.applyModification(signal);
		assertFalse(rail.isBlocked(1234, Rail.BlockReservation.CURRENTLY_RESERVE));
		assertTrue(rail.isBlocked(train.getId(), Rail.BlockReservation.DO_NOT_RESERVE));
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		for (int i = 0; i < 330; i++) {
			frames.get(1).clear();
			train.simulate(50, frames, null);
		}
		assertEquals(200, train.front(), 1E-6);
		assertFalse(train.isMoving());
		assertTrue(cues.isEmpty());
		rail.tick1(simulator);
		rail.tick1(simulator);
		for (int i = 0; i < 36; i++) {
			train.simulate(50, frames, null);
			assertEquals(List.of(DEPARTURE), cues);
			assertFalse(train.isMoving());
		}
		train.simulate(50, frames, null);
		assertTrue(train.isMoving());
	}

	@Test
	void at36kmhPreviewTheThroughPlatformAndPortalThirtyMetresAheadAndCheckTheFlagAtCrossing() {
		final Train train = new Train(simulator, data(3, -1), 142, 0.01, -1);
		for (int i = 0; i < 260; i++) train.simulate(50, null, null);
		assertEquals(List.of(PASS_PLATFORM, CHECK_NODE, CHECK_PORTAL, CHECK_NODE), cues);
		assertEquals(List.of(170D, 200D, 220D, 250D), locations);
	}

	@Test
	void stationStopAndStopAtTheMouthSuppressTheCorrespondingHighWarnings() {
		final Train stopping = new Train(simulator, data(3, 2), 142, 0.01, 2);
		for (int i = 0; i < 370; i++) stopping.simulate(50, null, null);
		assertFalse(stopping.isMoving());
		assertEquals(250, stopping.front());
		assertEquals(List.of(CHECK_PORTAL, CHECK_NODE), cues);
		cues.clear();
		final Train before = new Train(simulator, data(3, 1), 142, 0.01, 1);
		for (int i = 0; i < 270; i++) before.simulate(50, null, null);
		assertEquals(200, before.front());
		assertTrue(cues.isEmpty());
	}

	@Test
	void aStopJustBeforeTheMouthUsesOnlyTheLowBlastButStillChecksTheCrossing() {
		for (double front : new double[]{247, 250}) {
			cues.clear();
			final Train train = new Train(simulator, data(3, -1), front, 0, -1);
			for (int i = 0; i < 115; i++) train.simulate(50, null, null);
			assertTrue(train.front() > 250);
			assertEquals(List.of(DEPARTURE, CHECK_NODE), cues);
		}
	}

	@Test
	void noAutomaticSoundOrDepartureDelayInManualOrForUnequippedCars() {
		for (int equipment : new int[]{0, 3}) {
			final Train train = new Train(simulator, data(equipment, -1), 142, 0, -1);
			if (equipment == 3) train.driver();
			train.simulate(50, null, null);
			assertTrue(train.isMoving());
			for (int i = 0; i < 350; i++) train.simulate(50, null, null);
			assertTrue(train.front() > 250);
			assertTrue(cues.isEmpty());
		}
	}

	@Test
	void equipmentIsIndependentPerToneAndSurvivesSaving() {
		for (int mask = 0; mask < 4; mask++) {
			final VehicleCar model = data(mask, -1).immutableVehicleCars.get(0);
			final VehicleCar copy = new VehicleCar(new JsonReader(Utilities.getJsonObjectFromData(model)));
			assertEquals(mask, copy.horns);
			final Train train = new Train(simulator, data(mask, -1), 142, 0, -1);
			assertEquals((mask & 1) == 0 ? -1 : 0, TrainHorns.cab(this, train, false, TrainHorns.LOW));
			assertEquals((mask & 2) == 0 ? -1 : 1, TrainHorns.cab(this, train, true, TrainHorns.HIGH));
		}
	}

	private static VehicleExtraData data(int equipment, int stop) {
		final ClientData network = new ClientData();
		final int[] points = {0, 100, 200, 250, 350, 450, 550};
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i + 1 < points.length; i++) {
			final Position a = new Position(points[i], 64, 0), b = new Position(points[i + 1], 64, 0);
			final Rail track = Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 36, 36, i == 2, false, true, false, true, TransportMode.TRAIN);
			network.rails.add(track);
			path.add(new PathData(track, i == 2 ? 12 : 0, i == stop ? 10000 : 0, 0, points[i], points[i + 1], a, Angle.E, b, Angle.W));
		}
		network.sync();
		PathData.writePathCache(path, network, TransportMode.TRAIN);
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("front", 20, 3, -7, 7, 0, 0, equipment), new VehicleCar("rear", 20, 3, -7, 7, 0, 0, equipment));
		return VehicleExtraData.create(1, 2, 100, cars, ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, 5)), ObjectArrayList.of(path.get(5)),
				path.get(0), false, 0.000001, 0.000001, true, 0.01, 10000);
	}

	private static final class Train extends Vehicle {
		Train(Simulator simulator, VehicleExtraData extra, double front, double v, int stop) {
			super(extra, null, TransportMode.TRAIN, simulator);
			railProgress = front;
			speed = v;
			nextStoppingIndexAto = nextStoppingIndexManual = stop < 0 ? 5 : stop;
		}
		void driver() {
			updateRidingEntities(ObjectArrayList.of(new VehicleRidingEntity(UUID.randomUUID(), 0, 0, 0, 0, false, true, false, false, false, false, false)));
			vehicleExtraData.setPowerLevel(5);
		}
		void reverse() { reversed = true; }
		double front() { return railProgress; }
	}
}
