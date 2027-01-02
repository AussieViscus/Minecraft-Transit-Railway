package org.mtr.mod.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mixin.signal.VehicleSchemaAccessor;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.CbtcSignals.Indication.*;

class CbtcSignalsTest {
	private static final String HCMT = "melbourne_hcmt_9001_cab_1", OTHER = "vline_vlocity_front";
	private static final int COLOUR = 0xFF0000;
	private final Rail[] rails = new Rail[7];
	private Simulator sim;
	private CbtcSignals cbtc;
	private CbtcSignals.Face first, second, third;

	@BeforeEach
	void line(@TempDir Path save) {
		sim = new Simulator("test", new String[]{"test"}, save, false);
		cbtc = new CbtcSignals(sim);
		for (int i = 0; i < rails.length; i++) {
			final Rail rail = i == 1 ? Rail.newPlatformRail(node(i), Angle.E, node(i + 1), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN)
					: Rail.newRail(node(i), Angle.E, node(i + 1), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
			rail.setCbtcEnabled(true);
			final SignalModification paint = new SignalModification(node(i), node(i + 1), false);
			paint.putColorToAdd(COLOUR + i);
			rail.applyModification(paint);
			rails[i] = rail;
			sim.rails.add(rail);
		}
		sim.sync();
		first = post(2, Angle.E);
		second = post(4, Angle.E);
		third = post(5, Angle.E);
	}

	@Test
	void aReusedVehicleIdCannotCarryTheHcmtMixerIntoAnotherConsist() {
		final VehicleCar hcmt = new VehicleCar(HCMT, 24, 3, -7, 7, 0, 0);
		final VehicleCar other = new VehicleCar(OTHER, 24, 3, -7, 7, 0, 0);
		final PersistentVehicleData cache = new PersistentVehicleData(ObjectImmutableList.of(hcmt), TransportMode.TRAIN);
		assertTrue(cache.matches(ObjectImmutableList.of(new VehicleCar(HCMT, 24, 3, -7, 7, 0, 0)), TransportMode.TRAIN));
		assertFalse(cache.matches(ObjectImmutableList.of(other), TransportMode.TRAIN));
		assertFalse(cache.matches(ObjectImmutableList.of(hcmt, other), TransportMode.TRAIN));
		assertFalse(cache.matches(ObjectImmutableList.of(hcmt), TransportMode.BOAT));
	}

	@Test
	void darkAtRestRegardlessOfModelAndThreePhysicalFacesForFixedWorking() {
		final CbtcSignals.Face fourth = post(6, Angle.E);
		final CbtcSignals.Face back = post(2, Angle.W);
		final CbtcSignals.Face wrongColour = post(1, Angle.E, 123);
		survey();
		for (CbtcSignals.Face face : new CbtcSignals.Face[]{first, second, third, fourth, back}) assertEquals(DARK, face.indication());
		assertEquals(NORMAL, wrongColour.indication());
		final Train equipped = train(OTHER, true, 105, 0, false, false);
		survey(equipped);
		assertEquals(DARK, first.indication());
		for (Train ordinary : new Train[]{train(HCMT, false, 105, 0, false, false), train(OTHER, true, 105, 0, true, false)}) {
			survey(ordinary);
			assertEquals(NORMAL, first.indication());
			assertEquals(NORMAL, second.indication());
			assertEquals(NORMAL, third.indication());
			assertEquals(DARK, fourth.indication());
			assertEquals(DARK, back.indication());
			ordinary.move(201);
			survey(ordinary);
			assertEquals(STOP, first.indication());
			assertEquals(NORMAL, fourth.indication());
			ordinary.move(212);
			survey(ordinary);
			assertEquals(DARK, first.indication());
		}
		survey();
		assertEquals(DARK, second.indication());
	}

	@Test
	void a160BlockConsistHoldsRedForExactlyEightyBlocks() {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		for (int i = 0; i < 8; i++) cars.add(new VehicleCar(OTHER, 20, 3, -7, 7, 0, 0));
		final Train fixed = train(cars, false, 200.01, false, path(0, false));
		assertEquals(160, fixed.vehicleExtraData.getTotalVehicleLength());
		survey(fixed);
		assertEquals(STOP, first.indication());
		fixed.move(279.99);
		survey(fixed);
		assertEquals(STOP, first.indication());
		fixed.move(280);
		survey(fixed);
		assertEquals(DARK, first.indication());
		assertEquals(NORMAL, second.indication());
	}

	@Test
	void threeFacesOnOneDyeConsumeAllThreeSlots() {
		for (int index = 2; index <= 5; index++) {
			final SignalModification paint = new SignalModification(node(index), node(index + 1), true);
			paint.putColorToAdd(COLOUR);
			rails[index].applyModification(paint);
		}
		final CbtcSignals.Face between = post(3, Angle.E);
		survey(train(OTHER, false, 160, 0, false, false));
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, between.indication());
		assertEquals(NORMAL, second.indication());
		assertEquals(DARK, third.indication());
	}

	@Test
	void removedOrRefilteredPostsFreeTheirSlot() {
		final CbtcSignals.Face fourth = post(6, Angle.E);
		final Train train = train(OTHER, false, 105, 0, false, false);
		cbtc.remove(first);
		survey(train);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, fourth.indication());
		cbtc.observe(first, node(2), Angle.E.angleDegrees, new IntAVLTreeSet());
		survey(train);
		assertEquals(DARK, fourth.indication());
		cbtc.observe(first, node(2), Angle.E.angleDegrees, new IntAVLTreeSet(new int[]{123}));
		survey(train);
		assertEquals(NORMAL, fourth.indication());
	}

	@Test
	void fixedTrainCannotLightBeyondTheRearRegardlessOfIterationOrder() {
		final Train following = train(OTHER, true, 110, 0, false, false);
		final Train fixed = train(HCMT, false, 260, 0, false, false);
		final Train ahead = train(OTHER, true, 514, 0, false, false);
		survey(ahead, fixed, following);
		assertEquals(DARK, first.indication());
		assertEquals(NORMAL, second.indication());
		assertEquals(DARK, third.indication(), "The rear is at 490");
		survey(following, fixed, ahead);
		assertEquals(NORMAL, second.indication());
		assertEquals(DARK, third.indication());
		ahead.move(525);
		survey(fixed, ahead);
		assertEquals(NORMAL, third.indication());
	}

	@Test
	void oppositeDirectionOnlyLightsItsOwnFaces() {
		final CbtcSignals.Face west = post(4, Angle.W);
		final CbtcSignals.Face nextWest = post(2, Angle.W);
		survey(train(OTHER, false, 155, 0, false, true));
		assertEquals(NORMAL, west.indication());
		assertEquals(NORMAL, nextWest.indication());
		assertEquals(DARK, first.indication());
		assertEquals(DARK, second.indication());
	}

	@Test
	void stationWithinCbtcStaysDarkAcrossTheWholeDwellEvenWhenTheDyeChanges() {
		final Train train = train(OTHER, true, 175, 12000, false, false);
		survey(train);
		assertEquals(DARK, first.indication());
		train.move(200);
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		boolean opened = false, closed = false;
		for (int i = 0; i < 300 && !train.isMoving(); i++) {
			train.simulate(50, frames, null);
			survey(train);
			assertTrue(train.vehicleExtraData.isCbtcActive());
			assertEquals(DARK, first.indication(), "Tick " + i);
			opened |= train.vehicleExtraData.getDoorMultiplier() > 0;
			closed |= opened && train.vehicleExtraData.getDoorMultiplier() < 0;
		}
		assertTrue(opened && closed && train.isMoving());
	}

	@Test
	void bothPlatformTransitionsUseRealTimeStoppedNotTimeUntilDeparture() {
		for (boolean entering : new boolean[]{true, false}) {
			rails[1].setCbtcEnabled(!entering);
			rails[2].setCbtcEnabled(entering);
			survey();
			assertEquals(NORMAL, first.indication());
			final Train train = train(OTHER, true, 150, 15000, false, false);
			survey(train);
			assertEquals(STOP, first.indication());
			train.move(200);
			final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
					ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
			for (int i = 1; i <= 60; i++) {
				train.simulate(50, frames, null);
				survey(train);
				assertEquals(i < 60 ? STOP : entering ? DARK : NORMAL, first.indication(), "Tick " + i);
				assertEquals(i < 60 ? !entering : entering, train.vehicleExtraData.isCbtcActive());
			}
			assertFalse(train.isMoving());
			assertEquals(entering, train.vehicleExtraData.isCbtcActive());
			survey(train(HCMT, false, 150, 15000, false, false));
			assertEquals(NORMAL, first.indication());
			survey(train(OTHER, true, 150, 15000, true, false));
			assertEquals(NORMAL, first.indication());
		}
	}

	@Test
	void noChangeoverForAPlatformTurnback() {
		rails[1].setCbtcEnabled(false);
		final ObjectArrayList<PathData> path = ObjectArrayList.of(
				new PathData(rails[0], 0, 0, 0, 0, 100, node(0), Angle.E, node(1), Angle.W),
				new PathData(rails[1], 3, 12000, 0, 100, 200, node(1), Angle.E, node(2), Angle.W),
				new PathData(rails[1], 3, 0, 0, 200, 300, node(2), Angle.W, node(1), Angle.E),
				new PathData(rails[0], 0, 0, 0, 300, 400, node(1), Angle.W, node(0), Angle.E));
		final Train turning = train(HCMT, true, 175, false, path);
		final CbtcSignals.Face behind = post(1, Angle.W);
		survey(turning);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, behind.indication());
		turning.move(200);
		survey(turning);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, behind.indication());
	}

	private void survey(Train... trains) {
		for (Train train : trains) cbtc.consider(train);
		cbtc.finishSurvey();
	}

	private CbtcSignals.Face post(int index, Angle angle, int... colours) {
		final CbtcSignals.Face face = new CbtcSignals.Face();
		cbtc.observe(face, node(index), angle.angleDegrees, new IntAVLTreeSet(colours));
		return face;
	}

	private static Position node(int i) {
		return new Position(i * 100, 64, 0);
	}

	private Train train(String id, boolean equipped, double progress, long dwell, boolean manual, boolean backwards) {
		return train(id, equipped, progress, manual, path(dwell, backwards));
	}

	private ObjectArrayList<PathData> path(long dwell, boolean backwards) {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		final Angle direction = backwards ? Angle.W : Angle.E;
		for (int i = 0; i < rails.length; i++) {
			final int index = backwards ? rails.length - 1 - i : i;
			path.add(new PathData(rails[index], index == 1 ? 3 : 0, index == 1 ? dwell : 0, 0,
					i * 100, (i + 1) * 100, node(backwards ? index + 1 : index), direction, node(backwards ? index : index + 1), direction.getOpposite()));
		}
		return path;
	}

	private Train train(String id, boolean equipped, double progress, boolean manual, ObjectArrayList<PathData> path) {
		return train(ObjectArrayList.of(new VehicleCar(id, 24, 3, -7, 7, 0, 0)), equipped, progress, manual, path);
	}

	private Train train(ObjectArrayList<VehicleCar> cars, boolean equipped, double progress, boolean manual, ObjectArrayList<PathData> path) {
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 100, cars,
				ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, path.size() - 1)), ObjectArrayList.of(path.get(path.size() - 1)),
				path.get(0), false, 0.000004, 0.000004, true, 80 / 3600D, 1000);
		{
			final JsonObject snapshot = Utilities.getJsonObjectFromData(data);
			snapshot.addProperty("isCurrentlyManual", manual);
			snapshot.addProperty("cbtcEnabled", equipped);
			data.updateData(new JsonReader(snapshot));
			assertEquals(manual, data.getIsCurrentlyManual());
		}
		return new Train(data, sim, progress);
	}

	private static final class Train extends Vehicle implements VehicleSchemaAccessor {
		Train(VehicleExtraData data, Simulator simulator, double progress) {
			super(data, null, TransportMode.TRAIN, simulator);
			move(progress);
		}

		void move(double progress) {
			railProgress = progress;
		}

		@Override
		public double mtr$getRailProgress() {
			return railProgress;
		}

		@Override
		public double mtr$getSpeed() {
			return speed;
		}
	}
}
