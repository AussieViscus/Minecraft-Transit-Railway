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

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SignalNetworkTest {

	private static final Position POST = new Position(16, 0, 0);
	private static final Position NEXT = new Position(32, 0, 0);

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

		final VehiclePosition occupied = new VehiclePosition();
		occupied.addSegment(2, 12, 1);
		simulator.frame.computeIfAbsent(POST, unused -> new Object2ObjectAVLTreeMap<>()).put(NEXT, occupied);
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

		Rail addRail(Position from, Position to, int forwardSpeed, int reverseSpeed) {
			final Rail rail = Rail.newRail(from, Angle.E, to, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), forwardSpeed, reverseSpeed, false, false, true, false, true, TransportMode.TRAIN);
			rails.add(rail);
			sync();
			return rail;
		}

		@Override
		public ObjectImmutableList<ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>>> mtr$getVehiclePositions() {
			return ObjectImmutableList.of(ObjectArrayList.of(frame));
		}
	}
}
