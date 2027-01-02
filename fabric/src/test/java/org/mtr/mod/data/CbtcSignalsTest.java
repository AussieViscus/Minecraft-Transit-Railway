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
			paint.putColorToAdd(COLOUR);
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
	void twoActualSignalsMoveWithTheCabAndRespectFacingAndFilters() {
		final Train train = train(HCMT, 90, 0, false, false);
		final CbtcSignals.Face back = post(2, Angle.W);
		final CbtcSignals.Face wrongColour = post(1, Angle.E, 123);
		final CbtcSignals.Face duplicate = post(2, Angle.E, COLOUR);
		survey(train);
		assertEquals(DARK, first.indication());
		assertEquals(DARK, duplicate.indication());
		assertEquals(DARK, second.indication());
		assertEquals(NORMAL, third.indication());
		assertEquals(NORMAL, back.indication());
		assertEquals(NORMAL, wrongColour.indication());
		train.move(201);
		survey(train);
		assertEquals(NORMAL, first.indication());
		assertEquals(DARK, second.indication());
		assertEquals(DARK, third.indication());
		survey();
		assertEquals(NORMAL, second.indication());
	}

	@Test
	void removedOrRefilteredPostsFreeTheirSlot() {
		final Train train = train(HCMT, 105, 0, false, false);
		cbtc.remove(first);
		survey(train);
		assertEquals(NORMAL, first.indication());
		assertEquals(DARK, third.indication());
		cbtc.observe(first, node(2), Angle.E.angleDegrees, new IntAVLTreeSet());
		survey(train);
		assertEquals(DARK, first.indication());
		assertEquals(NORMAL, third.indication());
		cbtc.observe(first, node(2), Angle.E.angleDegrees, new IntAVLTreeSet(new int[]{123}));
		assertEquals(NORMAL, first.indication());
		survey(train);
		assertEquals(DARK, third.indication());
	}

	@Test
	void cannotLookThroughAnUnmarkedGapOrOntoAnUnusedExit() {
		final Train train = train(HCMT, 150, 0, false, false);
		rails[3].setCbtcEnabled(false);
		survey(train);
		assertEquals(DARK, first.indication());
		assertEquals(NORMAL, second.indication());
		rails[3].setCbtcEnabled(true);
		rails[2].setCbtcEnabled(false);
		// An enabled branch at the same node isn't the train's selected path.
		final Rail branch = Rail.newRail(node(2), Angle.E, node(3).offset(0, 0, 12), Angle.W, Rail.Shape.QUADRATIC, 0,
				new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
		branch.setCbtcEnabled(true);
		sim.rails.add(branch);
		sim.sync();
		survey(train);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, second.indication());
		rails[1].setCbtcEnabled(false);
		rails[2].setCbtcEnabled(true);
		survey(train);
		assertEquals(NORMAL, first.indication(), "A non-stopping service gets no early switch");
	}

	@Test
	void closerUnequippedOrManualTrainAlwaysWinsWhateverTheIterationOrder() {
		final Train automatic = train(HCMT, 80, 0, false, false);
		for (Train other : new Train[]{train(OTHER, 155, 0, false, false), train(HCMT, 155, 0, true, false)}) {
			survey(other);
			assertEquals(NORMAL, first.indication());
			survey(automatic, other);
			assertEquals(NORMAL, first.indication());
			assertEquals(NORMAL, second.indication());
			survey(other, automatic);
			assertEquals(NORMAL, first.indication());
			other.move(300);
			survey(automatic, other);
			assertEquals(DARK, first.indication());
			assertEquals(NORMAL, second.indication());
		}
	}

	@Test
	void aConventionalTrainKeepsBothSignalsAcrossAScheduledStopAndWinsTies() {
		final Train following = train(HCMT, 90, 0, false, false);
		final Train ordinary = train(OTHER, 150, 12000, false, false);
		survey(following, ordinary);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, second.indication());
		following.move(150);
		survey(ordinary, following);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, second.indication());
		survey(following);
		assertEquals(DARK, first.indication());
		assertEquals(DARK, second.indication());
	}

	@Test
	void noEarlyChangeForAPlatformTurnbackOrTheUnusedStraightAheadExit() {
		rails[1].setCbtcEnabled(false);
		final ObjectArrayList<PathData> path = ObjectArrayList.of(
				new PathData(rails[0], 0, 0, 0, 0, 100, node(0), Angle.E, node(1), Angle.W),
				new PathData(rails[1], 3, 12000, 0, 100, 200, node(1), Angle.E, node(2), Angle.W),
				new PathData(rails[1], 3, 0, 0, 200, 300, node(2), Angle.W, node(1), Angle.E),
				new PathData(rails[0], 0, 0, 0, 300, 400, node(1), Angle.W, node(0), Angle.E));
		final Train turning = train(HCMT, 175, false, path);
		final CbtcSignals.Face behind = post(1, Angle.W);
		survey(turning);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, behind.indication());
		turning.move(200);
		survey(turning);
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, behind.indication());
	}

	@Test
	void aDistantStationOnlyHoldsTheExitWhenBrakingForThatStop() {
		rails[0].setCbtcEnabled(false);
		rails[1].setCbtcEnabled(false);
		final Train inbound = train(HCMT, 90, 15000, false, false);
		survey(inbound);
		assertEquals(NORMAL, first.indication());
		final JsonObject snapshot = Utilities.getJsonObjectFromData(inbound.vehicleExtraData);
		snapshot.addProperty("speedTarget", -1);
		snapshot.addProperty("stoppingPoint", 100);
		inbound.vehicleExtraData.updateData(new JsonReader(snapshot));
		survey(inbound);
		assertEquals(NORMAL, first.indication());
		snapshot.addProperty("stoppingPoint", 200);
		inbound.vehicleExtraData.updateData(new JsonReader(snapshot));
		survey(inbound);
		assertEquals(STOP, first.indication());
		assertEquals(NORMAL, second.indication());
	}

	@Test
	void oppositeDirectionOnlyExtinguishesItsOwnFaces() {
		final CbtcSignals.Face west = post(4, Angle.W);
		final CbtcSignals.Face nextWest = post(2, Angle.W);
		survey(train("melbourne_hcmt_9901_cab_2", 155, 0, false, true));
		assertEquals(DARK, west.indication());
		assertEquals(DARK, nextWest.indication());
		assertEquals(NORMAL, first.indication());
		assertEquals(NORMAL, second.indication());
	}

	@Test
	void actualStationInterlockHoldsStopUntilTwoSecondsBeforeTheClearedDeparture() {
		rails[1].setCbtcEnabled(false);
		final Train train = train(HCMT, 150, 12000, false, false);
		survey(train);
		assertEquals(STOP, first.indication());
		assertEquals(NORMAL, second.indication());
		train.move(200);
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		final VehiclePosition leader = new VehiclePosition();
		leader.addSegment(0, 50, 999);
		frames.get(0).computeIfAbsent(node(2), key -> new Object2ObjectAVLTreeMap<>()).put(node(3), leader);
		for (int i = 0; i < 300; i++) {
			train.simulate(50, frames, null);
			survey(train);
			assertEquals(STOP, first.indication(), "Tick " + i);
			assertEquals(NORMAL, second.indication());
		}
		assertFalse(train.isMoving());
		frames.get(0).clear();
		int darkMillis = 0;
		for (int i = 0; i < 120 && !train.isMoving(); i++) {
			train.simulate(50, frames, null);
			survey(train);
			if (!train.isMoving()) {
				if (first.indication() == DARK) darkMillis += 50;
				else assertEquals(STOP, first.indication());
				assertEquals(NORMAL, second.indication());
			}
		}
		assertTrue(train.isMoving());
		assertEquals(2000, darkMillis);
		assertEquals(NORMAL, first.indication());
		assertEquals(DARK, second.indication());
		assertEquals(DARK, third.indication());
	}

	@Test
	void noPlatformOverrideForManualOtherStockOrUnmarkedExit() {
		rails[1].setCbtcEnabled(false);
		survey(train(OTHER, 200, 15000, false, false));
		assertEquals(NORMAL, first.indication());
		survey(train(HCMT, 200, 15000, true, false));
		assertEquals(NORMAL, first.indication());
		rails[2].setCbtcEnabled(false);
		survey(train(HCMT, 200, 15000, false, false));
		assertEquals(NORMAL, first.indication());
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

	private Train train(String id, double progress, long dwell, boolean manual, boolean backwards) {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		final Angle direction = backwards ? Angle.W : Angle.E;
		for (int i = 0; i < rails.length; i++) {
			final int index = backwards ? rails.length - 1 - i : i;
			path.add(new PathData(rails[index], index == 1 ? 3 : 0, index == 1 ? dwell : 0, 0,
					i * 100, (i + 1) * 100, node(backwards ? index + 1 : index), direction, node(backwards ? index : index + 1), direction.getOpposite()));
		}
		return train(id, progress, manual, path);
	}

	private Train train(String id, double progress, boolean manual, ObjectArrayList<PathData> path) {
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 100, ObjectArrayList.of(new VehicleCar(id, 24, 3, -7, 7, 0, 0)),
				ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, path.size() - 1)), ObjectArrayList.of(path.get(path.size() - 1)),
				path.get(0), false, 0.000004, 0.000004, true, 80 / 3600D, 1000);
		if (manual) {
			final JsonObject snapshot = Utilities.getJsonObjectFromData(data);
			snapshot.addProperty("isCurrentlyManual", true);
			data.updateData(new JsonReader(snapshot));
			assertTrue(data.getIsCurrentlyManual());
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
