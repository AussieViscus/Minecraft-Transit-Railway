package org.mtr.core.data;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.path.SidingPathFinder;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.data.TrainPreset;

import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TransportMode.TRAIN;

class CbtcMovementTest {
	private final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
			ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
	private final Rail[] rails = new Rail[9];
	private Simulator sim;
	private Train leader;

	@BeforeEach
	void line(@TempDir Path dir) {
		sim = new Simulator("test", new String[]{"test"}, dir, false);
		for (int i = 0; i < rails.length; i++) {
			final Rail rail = i == 1 || i == 7 ? Rail.newPlatformRail(node(i), Angle.E, node(i + 1), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN) :
					Rail.newRail(node(i), Angle.E, node(i + 1), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 100, 100, false, false, true, false, true, TRAIN);
			rail.setCbtcEnabled(true);
			rails[i] = rail;
			paint(i, i + 1);
			sim.rails.add(rail);
		}
		sim.sync();
	}

	private Position node(int i) {
		return new Position(100 * i, 64, 0);
	}

	private void paint(int i, int colour) {
		final SignalModification paint = new SignalModification(node(i), node(i + 1), true);
		if (colour != 0) paint.putColorToAdd(colour);
		rails[i].applyModification(paint);
	}

	@Test
	void wholeConnectedColourIsRequiredAndUpdatesWithoutRegeneratingPaths() {
		paint(1, 1);
		paint(3, 3);
		rails[1].setCbtcEnabled(false);
		assertFalse(rails[0].isCbtcSection());
		assertFalse(rails[1].isCbtcSection());
		assertTrue(rails[2].isCbtcSection());
		assertTrue(rails[3].isCbtcSection());
		rails[1].setCbtcEnabled(true);
		assertTrue(rails[0].isCbtcSection());
		paint(1, 0);
		assertFalse(rails[1].isCbtcSection());
		assertTrue(rails[0].isCbtcSection());
		final Rail branch = Rail.newRail(node(3), Angle.E, node(4).offset(0, 0, 20), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
				80, 0, false, false, true, false, true, TRAIN);
		sim.rails.add(branch);
		sim.sync();
		assertFalse(rails[2].isCbtcSection());
		assertFalse(rails[3].isCbtcSection());
	}

	@Test
	void sidingIsOffByDefaultAndRoundTripsBothValues() {
		final Rail yard = Rail.newSidingRail(node(20), Angle.E, node(21), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN);
		new UpdateDataRequest(sim).addRail(yard).update();
		final Siding source = sim.sidings.iterator().next();
		assertFalse(source.isCbtcEnabled());
		assertSame(source, sim.sidingIdMap.get(source.getId()));
		final Siding edit = new Siding(new JsonReader(Utilities.getJsonObjectFromData(source)), sim);
		for (boolean enabled : new boolean[]{true, false}) {
			edit.setCbtcEnabled(enabled);
			new UpdateDataRequest(new JsonReader(Utilities.getJsonObjectFromData(new UpdateDataRequest(sim).addSiding(edit))), sim).update();
			assertEquals(enabled, source.isCbtcEnabled());
			assertEquals(enabled, new Siding(new JsonReader(Utilities.getJsonObjectFromData(source)), sim).isCbtcEnabled());
		}
	}

	@Test
	void movingBlockFollowsConventionalTailAcrossNodesAndRestarts() {
		leader = new Train(414, false, false);
		final Train follower = new Train(150, true, false);
		follower.stopAt(365);
		leader = null;
		for (int i = 0; i < 130; i++) follower.tick();
		assertTrue(follower.front() > 400);
	}

	@Test
	void cappedCurvesHoldTheMovingBlockGapBehindAFixedTrain() {
		leader = new Train(614, false, false);
		leader.hold();
		for (final TrainPreset preset : TrainPreset.values()) {
			final Train follower = new Train(150, true, TrainPerformanceTest.withProfile(data(false, false), preset, 70));
			follower.stopAt(leader.front() - leader.vehicleExtraData.getTotalVehicleLength() - 25);
			assertTrue(follower.isCbtcAutomatic(), preset.label);
		}
	}

	@Test
	void movingBlockAlsoFollowsAnotherEquippedTrainOnReversedRails() {
		leader = new Train(414, true, true);
		new Train(150, true, true).stopAt(365);
	}

	@Test
	void fixedTrainStillNeedsTheBlockAndRoomBeyondItWhenLeaderUsesCbtc() {
		leader = new Train(414, true, false);
		new Train(150, false, false).stopAt(200);
	}

	@Test
	void anAutomaticTrainQueuesBehindAFixedDriverWhoIsWaitingForAnotherAutomaticTrain() {
		final Train front = new Train(614, true, false);
		final Train middle = new Train(240, false, false);
		final Train back = new Train(150, true, false);
		front.hold();
		middle.initVehiclePositions(frames.get(1));
		back.initVehiclePositions(frames.get(1));
		for (int tick = 0; tick < 600; tick++) {
			sim.rails.forEach(rail -> rail.tick1(sim));
			Collections.swap(frames, 0, 1);
			frames.get(1).clear();
			if (tick < 350) front.initVehiclePositions(frames.get(1));
			// Alternate simulation order so the follower sees both old and new spans.
			(tick % 2 == 0 ? middle : back).simulate(50, frames, null);
			(tick % 2 == 0 ? back : middle).simulate(50, frames, null);
			assertTrue(middle.front() - 24 - back.front() >= 25 - 1E-6, "Gap at tick " + tick);
			if (tick == 349) {
				assertFalse(middle.isMoving());
				assertFalse(back.isMoving());
				assertEquals(400, middle.front(), 1E-5);
				assertEquals(351, back.front(), 1E-5);
			}
		}
		assertTrue(middle.front() > 600);
		assertTrue(back.front() > 500);
	}

	@Test
	void departingOwnerCannotFreeAColourStillOccupiedByAnotherMovingBlockTrain() {
		paint(3, 3);
		final Train first = new Train(394, true, false);
		final Train second = new Train(320, true, false);
		final Train waiting = new Train(200, false, false);
		waiting.hold();
		first.initVehiclePositions(frames.get(1));
		second.initVehiclePositions(frames.get(1));
		// On the next tick only the second train remains in the colour. The
		// old fixed-block owner is gone before the second train can reserve it.
		sim.rails.forEach(rail -> rail.tick1(sim));
		frames.get(1).clear();
		second.initVehiclePositions(frames.get(1));
		waiting.tick();
		assertFalse(waiting.isMoving());
		assertEquals(200, waiting.front());
	}

	@Test
	void fixedLeaderCanLeaveItsBlockWhenTheCbtcFollowerWasSimulatedFirst() {
		paint(3, 3);
		leader = new Train(255, true, false);
		final Train first = new Train(335, false, false);
		for (int i = 0; i < 100; i++) first.tick();
		assertTrue(first.front() > 400);
	}

	@Test
	void equippedManualDriverAndItsAutomaticBrakeKeepFixedBlockProtection() throws Exception {
		leader = new Train(414, true, false);
		final Train manual = new Train(150, true, false);
		final java.lang.reflect.Field cooldown = Vehicle.class.getDeclaredField("manualCooldown");
		cooldown.setAccessible(true);
		cooldown.setLong(manual, 100000);
		manual.vehicleExtraData.setPowerLevel(1);
		manual.stopAt(200);
		assertFalse(manual.vehicleExtraData.isCbtcActive());
		assertFalse(manual.isCbtcAutomatic());
	}

	@Test
	void redstoneStillStopsAutomaticTrainsInsideMovingBlock() {
		rails[2].blockRail(new org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList());
		new Train(150, true, false).stopAt(200);
	}

	@Test
	void gapIsMeasuredAcrossAChangeoverEvenIfRearIsJustBeyondTheSignal() {
		rails[1].setCbtcEnabled(false);
		leader = new Train(234, true, false);
		new Train(130, true, false).stopAt(185);
	}

	@Test
	void gapContinuesAcrossTheEndOfAnInfinitelyRepeatingRoute() {
		// The dummy end at 800 wraps to 100. A rear at 110 is only 10 beyond the end.
		leader = new Train(134, true, false, true);
		new Train(730, true, false, true).stopAt(785);
	}

	@Test
	void tailStillProtectsLastRailAfterFrontHasEnteredNextLap() {
		final Train wrapping = new Train(800, true, false, true);
		wrapping.hold();
		wrapping.tick();
		assertEquals(100, wrapping.front(), 1E-4);
		leader = wrapping;
		new Train(700, true, false, true).stopAt(wrapping.front() + 700 - 24 - 25);
	}

	@Test
	void aSecondStopLessThanTwentyFiveMetresAheadIsNotAnotherTrain() {
		rails[8].setCbtcEnabled(false);
		final Train train = new Train(786, true, false);
		train.hold();
		train.tick();
		assertTrue(train.isMoving());
		train.runUntilStopped();
		assertEquals(800, train.front(), 1E-6);
	}

	@Test
	void shortOrSkippedPlatformStopsCannotBypassTheThreeSeconds() {
		rails[1].setCbtcEnabled(false);
		rails[8].setCbtcEnabled(false);
		final Train train = new Train(140, true, false);
		for (int point : new int[]{200, 800}) {
			train.runUntilStopped();
			assertEquals(point, train.front(), 1E-6);
			for (int i = 1; i < 60; i++) {
				train.tick();
				assertFalse(train.isMoving());
			}
			train.tick();
			assertTrue(train.changeoverComplete());
			train.tick();
			train.tick();
			assertTrue(train.isMoving());
		}
	}

	private VehicleExtraData data(boolean reverse, boolean repeat) {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i < rails.length; i++) {
			final int j = reverse ? rails.length - i - 1 : i;
			path.add(new PathData(rails[j], 0, 0, 0, node(reverse ? j + 1 : j), node(reverse ? j : j + 1)));
		}
		PathData.writePathCache(path, sim, TRAIN);
		SidingPathFinder.generatePathDataDistances(path, 0);
		return VehicleExtraData.create(1, 2, 100, ObjectArrayList.of(new VehicleCar("any", 24, 3, -7, 7, 0, 0)),
				ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, path.size() - 1)), ObjectArrayList.of(path.get(path.size() - 1)),
				path.get(0), repeat, 0.000004, 0.000004, false, 100 / 3600D, 1000);
	}

	private final class Train extends Vehicle {
		Train(double front, boolean equipped, boolean reverse) {
			this(front, equipped, reverse, false);
		}

		Train(double front, boolean equipped, boolean reverse, boolean repeat) {
			this(front, equipped, CbtcMovementTest.this.data(reverse, repeat));
		}

		Train(double front, boolean equipped, VehicleExtraData data) {
			super(data, null, TRAIN, sim);
			vehicleExtraData.setCbtcEnabled(equipped);
			railProgress = front;
			speed = 60 / 3600D;
			nextStoppingIndexAto = nextStoppingIndexManual = rails.length - 1;
		}

		double front() {
			return railProgress;
		}

		void hold() {
			speed = 0;
		}

		void tick() {
			sim.rails.forEach(rail -> rail.tick1(sim));
			Collections.swap(frames, 0, 1);
			frames.get(1).clear();
			if (leader != null) leader.initVehiclePositions(frames.get(1));
			simulate(50, frames, null);
		}

		void runUntilStopped() {
			for (int i = 0; i < 2000 && isMoving(); i++) tick();
			assertFalse(isMoving(), "Still travelling at " + railProgress);
		}

		void stopAt(double point) {
			runUntilStopped();
			assertEquals(point, railProgress, 1E-5);
			for (int i = 0; i < 20; i++) tick();
			assertFalse(isMoving());
			assertEquals(point, railProgress, 1E-5);
		}
	}
}
