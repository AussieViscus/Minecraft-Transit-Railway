package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.*;
import org.mtr.mixin.signal.SimulatorAccessor;
import org.mtr.mixin.signal.VehicleAccessor;

import java.lang.reflect.Method;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignalNetworkTest {

	private static final Position POST = new Position(16, 0, 0);
	private static final Position NEXT = new Position(32, 0, 0);

	@Test
	void occupiedIncomingBranchBesideTheOutgoingBranchStopsTheSignal(@TempDir Path save) {
		checkOneWayJunction(save, 16);
	}

	@Test
	void occupiedIncomingRailBehindThePostStopsTheSameColourOutgoingBlock(@TempDir Path save) {
		checkOneWayJunction(save, -16);
	}

	private static void checkOneWayJunction(Path save, int upstreamStep) {
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final int red = 0xFF0000;
		final int blue = 0x0000FF;
		final IntAVLTreeSet redFilter = new IntAVLTreeSet(new int[]{red});
		final Position incoming = POST.offset(upstreamStep, 0, 4);
		final Position farther = incoming.offset(upstreamStep, 0, 0);
		final Position boundary = farther.offset(upstreamStep, 0, 0);
		final Position beyond = boundary.offset(upstreamStep, 0, 0);
		final Position previousPost = POST.offset(-24, 0, 0);
		simulator.addRail(POST, NEXT, 80, 0, red);
		simulator.addRail(incoming, POST, 80, 0, red);
		simulator.addRail(farther, incoming, 80, 0, red, blue);
		simulator.addRail(boundary, farther, 80, 0, blue);
		simulator.addRail(beyond, boundary, 80, 0, red);

		simulator.placeTrain(beyond, boundary, 10);
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Same colour beyond a different block");
		simulator.placeTrain(boundary, farther, 10);
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Red block cannot switch to blue at the shared red/blue rail");
		simulator.placeTrain(farther, incoming, 10);
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Incoming train in the same block, two rails from the node");
		simulator.placeTrain(incoming, POST, 10);
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Incoming train beside the post");
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, new IntAVLTreeSet()), "Unfiltered face");
		simulator.addRail(previousPost, POST, 80, 0);
		assertEquals(1, signals.distanceToStop(previousPost, Angle.E.angleDegrees, new IntAVLTreeSet()), "Occupied junction one plain rail ahead");
		simulator.frame.clear();
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Rear has cleared the block");

		final Position otherBranch = POST.offset(upstreamStep, 0, -4);
		simulator.addRail(otherBranch, POST, 80, 0, blue);
		simulator.placeTrain(otherBranch, POST, 10);
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, redFilter), "Different-colour incoming branch at the same node");
	}

	@Test
	void routedTrainCanEnterFromBehindTheSignal(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final Position approach = POST.offset(-16, 0, 0);
		final Position opposing = POST.offset(16, 0, 4);
		final Position exit = NEXT.offset(32, 0, 0);
		final Rail outgoing = simulator.addRail(POST, NEXT, 80, 0, 1);
		final Rail straightApproach = simulator.addRail(approach, POST, 80, 0, 1);
		simulator.addRail(opposing, POST, 80, 0, 1);
		final Rail plainExit = simulator.addRail(NEXT, exit, 80, 0);
		final PathData entry = new PathData(outgoing, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W);
		final PathData after = new PathData(plainExit, 0, 0, 0, 32, 64, NEXT, Angle.E, exit, Angle.W);

		final PathData before = new PathData(straightApproach, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W);
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("test", 10, 2, -3, 3, 0, 0));
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 16, cars, ObjectArrayList.of(before), ObjectArrayList.of(entry), ObjectArrayList.of(after), before, false, 1, 1, false, 80, 0);
		final GateTestVehicle train = new GateTestVehicle(data, simulator);
		assertFalse(entry.isSignalBlocked(train.getId(), Rail.BlockReservation.CURRENTLY_RESERVE));
		assertTrue(entry.isSignalBlocked(train.getId() + 1, Rail.BlockReservation.DO_NOT_RESERVE));
		simulator.placeTrain(approach, POST, train.getId());
		assertEquals(SignalBlocks.CLEAR, signals.routedDistance(train, 1), "Selected train occupies its own approach");
		simulator.placeTrain(approach, POST, train.getId() + 1);
		assertEquals(0, signals.routedDistance(train, 1), "Different train occupies the incoming rail behind the post");
		simulator.placeTrain(opposing, POST, train.getId() + 1);
		assertEquals(0, signals.routedDistance(train, 1), "Different train occupies the incoming branch ahead");
		simulator.frame.clear();
		assertEquals(SignalBlocks.CLEAR, signals.routedDistance(train, 1), "Physical block clears with the selected train's reservation");
	}

	@Test
	void routedPlatformTurnbackStopsUntilItsTailClearsTheIncomingOneWayRail(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final Position far = NEXT.offset(16, 0, 0);
		final Position platformEnd = POST.offset(-16, 0, 0);
		final Position departure = NEXT.offset(0, 0, 4);
		final Position end = departure.offset(16, 0, 0);
		final Rail siding = simulator.addRail(far, NEXT, 80, 0);
		final Rail incoming = simulator.addRail(NEXT, POST, 80, 0, 1);
		final Rail platform = simulator.addRail(POST, platformEnd, 80, 80);
		final Rail outgoing = simulator.addRail(POST, departure, 80, 0, 1);
		final Rail exit = simulator.addRail(departure, end, 80, 0);

		final PathData first = new PathData(siding, 0, 0, 0, 0, 16, far, Angle.W, NEXT, Angle.E);
		final PathData arrival = new PathData(incoming, 0, 0, 0, 16, 32, NEXT, Angle.W, POST, Angle.E);
		final PathData stop = new PathData(platform, 777, 1000, 0, 32, 48, POST, Angle.W, platformEnd, Angle.E);
		final PathData reverse = new PathData(platform, 0, 0, 0, 48, 64, platformEnd, Angle.E, POST, Angle.W);
		final PathData entry = new PathData(outgoing, 0, 0, 0, 64, 80, POST, Angle.E, departure, Angle.W);
		final PathData last = new PathData(exit, 0, 0, 0, 80, 96, departure, Angle.E, end, Angle.W);
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("test", 10, 2, -3, 3, 0, 0));
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 16, cars, ObjectArrayList.of(first),
				ObjectArrayList.of(arrival, stop, reverse, entry), ObjectArrayList.of(last), first, false, 1, 1, false, 80, 0);
		final GateTestVehicle train = new GateTestVehicle(data, simulator);
		assertFalse(entry.isSignalBlocked(train.getId(), Rail.BlockReservation.CURRENTLY_RESERVE));
		assertTrue(entry.isSignalBlocked(train.getId() + 1, Rail.BlockReservation.DO_NOT_RESERVE));

		for (int progress : new int[]{24, 35, 43}) {
			final JsonObject update = new JsonObject();
			update.addProperty("railProgress", progress);
			train.updateData(new JsonReader(update));
			simulator.frame.clear();
			train.initVehiclePositions(simulator.frame);
			final VehiclePosition tail = Data.tryGet(simulator.frame, POST, NEXT);
			final boolean onIncoming = tail != null && tail.getClosestOverlap(0, 16, false, Long.MIN_VALUE) >= 0;
			assertEquals(progress < 42, onIncoming, "Head crosses the node at 32 m, rear at 42 m");
			if (progress == 35) assertEquals(7, 16 - tail.getClosestOverlap(0, 16, true, Long.MIN_VALUE), 0.001, "Seven metres of train remain on the incoming rail");
			// The scheduled platform stop limits route lookahead until the head enters the platform.
			final int distance = progress < 32 ? signals.distanceToStop(POST, Angle.E.angleDegrees, new IntAVLTreeSet()) : signals.routedDistance(train, 4);
			assertEquals(progress < 42 ? 0 : SignalBlocks.CLEAR, distance, "Departure signal at progress " + progress);
		}
	}

	@Test
	void reverseOnlyEntryStopsAndOtherJunctionBranchesRemainUsable(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		simulator.addRail(POST, NEXT, 0, 80);
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, all));
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(NEXT, Angle.W.angleDegrees, all));
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.W.angleDegrees, all));
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, new IntAVLTreeSet(new int[]{1})));

		simulator.placeTrain(POST, NEXT, 1);
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, all));
		assertEquals(0, signals.distanceToStop(NEXT, Angle.W.angleDegrees, all));

		simulator.addRail(POST, new Position(32, 0, 4), 80, 0);
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, all));
	}

	@Test
	void bidirectionalRailStopsForAnOpposingTrainUntilItsTailClears(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final Position[] nodes = {new Position(48, 0, 0), NEXT, POST, new Position(0, 0, 0)};
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i < 3; i++) {
			final Rail rail = simulator.addRail(nodes[i + 1], nodes[i], 80, 80);
			path.add(new PathData(rail, 0, 0, 0, i * 16, (i + 1) * 16, nodes[i], Angle.W, nodes[i + 1], Angle.E));
		}
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		cars.add(new VehicleCar("test", 10, 2, -3, 3, 0, 0));
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 16, cars, new ObjectArrayList<>(path.subList(0, 1)),
				new ObjectArrayList<>(path.subList(1, 2)), new ObjectArrayList<>(path.subList(2, 3)), path.get(0), false, 1, 1, false, 80, 0);
		final Vehicle train = new Vehicle(data, null, TransportMode.TRAIN, simulator);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		for (int progress : new int[]{24, 35, 43}) {
			final JsonObject update = new JsonObject();
			update.addProperty("railProgress", progress);
			train.updateData(new JsonReader(update));
			simulator.frame.clear();
			train.initVehiclePositions(simulator.frame);
			// The head passes the post at 32 m of progress and the rear at 42 m.
			assertEquals(progress < 42 ? 0 : SignalBlocks.CLEAR, signals.distanceToStop(POST, Angle.E.angleDegrees, all));
			if (progress < 42) assertEquals(0, signals.distanceToStop(NEXT, Angle.W.angleDegrees, all));
		}
	}

	// Supply the same position-frame accessor that Mixin adds to Simulator in-game.
	private static final class TestSimulator extends Simulator implements SimulatorAccessor {
		private final Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>> frame = new Object2ObjectAVLTreeMap<>();

		TestSimulator(Path save) {
			super("test", new String[]{"test"}, save, false);
		}

		Rail addRail(Position from, Position to, int forwardSpeed, int reverseSpeed, int... colors) {
			final Angle direction = from.getX() < to.getX() ? Angle.E : Angle.W;
			final Rail rail = Rail.newRail(from, direction, to, direction.getOpposite(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), forwardSpeed, reverseSpeed, false, false, true, false, true, TransportMode.TRAIN);
			final SignalModification modification = new SignalModification(from, to, false);
			for (int color : colors) modification.putColorToAdd(color);
			rail.applyModification(modification);
			rails.add(rail);
			sync();
			return rail;
		}

		void placeTrain(Position from, Position to, long id) {
			frame.clear();
			final VehiclePosition occupied = new VehiclePosition();
			occupied.addSegment(2, 12, id);
			final boolean reverse = from.compareTo(to) > 0;
			frame.computeIfAbsent(reverse ? to : from, unused -> new Object2ObjectAVLTreeMap<>()).put(reverse ? from : to, occupied);
		}

		@Override
		public ObjectImmutableList<ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>>> mtr$getVehiclePositions() {
			return ObjectImmutableList.of(ObjectArrayList.of(frame, new Object2ObjectAVLTreeMap<>()));
		}
	}

	// Forward the Mixin invoker to Core's actual reservation and exit-clearance check in plain JUnit.
	private static final class GateTestVehicle extends Vehicle implements VehicleAccessor {
		GateTestVehicle(VehicleExtraData data, Simulator simulator) {
			super(data, null, TransportMode.TRAIN, simulator);
		}

		@Override
		public boolean mtr$checkSignal(int index, ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions, boolean reserve, boolean secondPass) {
			try {
				final Method gate = Vehicle.class.getDeclaredMethod("checkAndBlockSignal", int.class, ObjectArrayList.class, boolean.class, boolean.class);
				gate.setAccessible(true);
				return (boolean) gate.invoke(this, index, positions, reserve, secondPass);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		}
	}
}
