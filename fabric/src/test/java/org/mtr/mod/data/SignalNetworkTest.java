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
import org.mtr.mixin.signal.VehicleSchemaAccessor;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignalNetworkTest {

	private static final Position POST = new Position(16, 0, 0);
	private static final Position NEXT = new Position(32, 0, 0);

	@Test
	void trainPathsAreDirectionalAndIndependentOfRouteLabelsAndRedstone(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final GateTestVehicle train = makeTrain(simulator, 1, new int[]{0, 16, 32, 48, 64, 80, 96});
		final IntAVLTreeSet all = new IntAVLTreeSet();
		final float east = Angle.E.angleDegrees, west = Angle.W.angleDegrees;
		final SignalNetwork network = new SignalNetwork(simulator);
		final SignalNetwork.FaceSample idle = network.sampleFaceWithRoute(NEXT, east, all, true);
		assertFalse(idle.hasTrainPath);
		assertEquals(SignalBlocks.CLEAR, idle.distance);
		assertEquals(SignalBlocks.CLEAR, idle.redstoneDistance);

		train.moveTo(15, simulator);
		network.indexApproaches(train);
		final SignalNetwork.FaceSample routed = network.sampleFaceWithRoute(NEXT, east, all, true);
		assertTrue(routed.hasTrainPath, "Unpainted bidirectional track still has an approaching train");
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, routed.routeColor);
		assertEquals(SignalBlocks.CLEAR, routed.distance);
		assertEquals(routed.distance, routed.redstoneDistance);
		assertFalse(network.sampleFaceWithRoute(NEXT, west, all, true).hasTrainPath);
		assertFalse(network.sampleFaceWithRoute(NEXT, east, new IntAVLTreeSet(new int[]{1}), true).hasTrainPath);
		assertTrue(network.sampleFaceWithRoute(NEXT, east, all, true, NEXT.offset(16, 0, 0), Collections.emptyMap()).hasTrainPath,
				"A missing junction label does not cancel the local train path");

		train.moveTo(36, simulator);
		assertTrue(indexTrain(simulator, train, NEXT, east).sampleFaceWithRoute(NEXT, east, all, true).hasTrainPath);
		train.moveTo(41, simulator);
		assertFalse(indexTrain(simulator, train, NEXT, east).sampleFaceWithRoute(NEXT, east, all, true).hasTrainPath);
	}

	@Test
	void diagnosticReasonsDescribeTheOrdinaryRouteDecision(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final int blue = SignalProfiles.DYE_COLORS[11], pink = SignalProfiles.DYE_COLORS[6], orange = SignalProfiles.DYE_COLORS[1];
		final Position before = POST.offset(-16, 0, 0);
		final Position end = NEXT.offset(16, 0, 0);
		final Position distant = NEXT.offset(8192, 0, 0);
		final Position missing = NEXT.offset(0, 4, 4);
		final Map<Position, Integer> automatic = Collections.emptyMap();
		final Rail incoming = simulator.addRail(before, POST, 80, 0);
		final Rail local = simulator.addRail(POST, NEXT, 80, 80, blue);
		final Rail exit = simulator.addRail(NEXT, end, 80, 80);
		simulator.addRail(distant, distant.offset(16, 0, 0), 80, 0, pink);
		final SignalNetwork signals = new SignalNetwork(simulator);
		assertEquals(SignalNetwork.Reason.NO_NODE, new SignalNetwork.Trace().reason());
		assertEquals(SignalNetwork.Reason.NO_TRAIN, inspect(signals, null, null, false, automatic).reason());
		assertEquals(SignalNetwork.Reason.MISSING_JUNCTION, inspect(signals, missing, null, false, automatic).reason());
		final SignalNetwork.Trace noTrack = new SignalNetwork.Trace(), filtered = new SignalNetwork.Trace();
		signals.sampleFaceWithRoute(missing, Angle.E.angleDegrees, new IntAVLTreeSet(), true, null, null, false, automatic, noTrack);
		signals.sampleFaceWithRoute(POST, Angle.E.angleDegrees, new IntAVLTreeSet(new int[]{pink}), true, null, null, false, automatic, filtered);
		assertEquals(SignalNetwork.Reason.MISSING_TRACK, noTrack.reason());
		assertEquals(SignalNetwork.Reason.FILTERED, filtered.reason());

		final GateTestVehicle train = makeTrain(simulator, 8, ObjectArrayList.of(
				new PathData(incoming, 0, 0, 0, 0, 16, before, Angle.E, POST, Angle.W),
				new PathData(local, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
				new PathData(exit, 0, 0, 0, 32, 48, NEXT, Angle.E, end, Angle.W)));
		train.moveTo(15, simulator);
		signals.indexApproaches(train);
		final SignalNetwork.Trace localTrace = inspect(signals, null, null, false, automatic);
		assertEquals(SignalNetwork.Reason.RESOLVED, localTrace.reason());
		assertTrue(localTrace.train().contains(Long.toHexString(train.getId())));
		assertFalse(localTrace.passing());
		assertEquals(NEXT, localTrace.exit());
		assertEquals(SignalPaths.bit(blue), localTrace.connectors());
		assertEquals(SignalNetwork.Reason.BYPASS, inspect(signals, distant, null, false, automatic).reason());
		assertEquals(SignalNetwork.Reason.MISSING_APPROACH, inspect(signals, NEXT, missing, false, automatic).reason());
		assertEquals(SignalNetwork.Reason.DIRECTION, inspect(signals, NEXT, end, false, automatic).reason());
		assertEquals(SignalNetwork.Reason.NO_CONNECTOR, inspect(signals, NEXT, POST, false, automatic).reason());
		assertEquals(SignalNetwork.Reason.NO_LABEL, inspect(signals, NEXT, POST, true, automatic).reason());
		assertEquals(SignalNetwork.Reason.RESOLVED, inspect(signals, NEXT, POST, true, Collections.singletonMap(end, pink)).reason());

		final SignalModification paint = new SignalModification(NEXT, end, false);
		paint.putColorToAdd(orange);
		paint.putColorToAdd(pink);
		exit.applyModification(paint);
		final SignalNetwork.Trace ambiguous = inspect(signals, NEXT, POST, false, automatic);
		assertEquals(SignalNetwork.Reason.AMBIGUOUS, ambiguous.reason());
		assertEquals(end, ambiguous.exit());
		assertEquals(SignalPaths.bit(orange) | SignalPaths.bit(pink), ambiguous.connectors());
		assertEquals(SignalNetwork.Reason.RESOLVED, inspect(signals, NEXT, POST, false, Collections.singletonMap(end, pink)).reason());
	}

	private static SignalNetwork.Trace inspect(SignalNetwork signals, Position junction, Position approach, boolean manual, Map<Position, Integer> choices) {
		final SignalNetwork.Trace trace = new SignalNetwork.Trace();
		final SignalNetwork.FaceSample normal = signals.sampleFaceWithRoute(POST, Angle.E.angleDegrees, new IntAVLTreeSet(), true, junction, approach, manual, choices);
		final SignalNetwork.FaceSample inspected = signals.sampleFaceWithRoute(POST, Angle.E.angleDegrees, new IntAVLTreeSet(), true, junction, approach, manual, choices, trace);
		assertEquals(normal.distance, inspected.distance);
		assertEquals(normal.redstoneDistance, inspected.redstoneDistance);
		assertEquals(normal.routeColor, inspected.routeColor);
		assertEquals(normal.routeColor == SignalNetwork.NO_ROUTE_COLOR, trace.reason() != SignalNetwork.Reason.RESOLVED);
		return trace;
	}

	@Test
	void pathEditorSeparatesPhysicalColoursFromUsableProfiles(@TempDir Path save) {
		final int pink = SignalProfiles.DYE_COLORS[6], blue = SignalProfiles.DYE_COLORS[11], green = SignalProfiles.DYE_COLORS[13], red = SignalProfiles.DYE_COLORS[14];
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final Position before = POST.offset(-16, 0, 0);
		final Position other = NEXT.offset(0, 0, 4);
		final Position oneWay = NEXT.offset(0, 0, 8);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		final IntAVLTreeSet redOnly = new IntAVLTreeSet(new int[]{red});
		final float forward = Angle.E.angleDegrees;
		simulator.addRail(before, POST, 80, 80, red);
		simulator.addRail(POST, NEXT, 80, 80, pink, blue, green);
		simulator.addRail(POST, other, 80, 0, pink, green);
		simulator.addRail(POST, oneWay, 0, 80, red);

		final SignalPaths remote = signals.getSignalPaths(null, 0, redOnly, POST, before, false, Collections.emptyMap());
		assertFalse(remote.missing);
		assertTrue(remote.localUnavailable);
		final SignalPaths noMatch = signals.getSignalPaths(POST, forward, redOnly, POST, before, false, Collections.emptyMap());
		assertTrue(noMatch.localUnavailable);
		assertEquals(remote.routes, noMatch.routes);
		assertFalse(signals.getSignalPaths(before, forward, redOnly, POST, before, false, Collections.emptyMap()).localUnavailable);
		assertEquals(2, remote.colors.size(), "Exclude the bidirectional approach and inbound-only exit");
		assertEquals(SignalPaths.bit(pink) | SignalPaths.bit(green), remote.shared);
		assertEquals(SignalPaths.bit(blue), remote.available);
		assertEquals(blue, remote.routes.get(NEXT).intValue());
		assertEquals(SignalProfiles.DEFAULT_ROUTE, remote.routes.get(other).intValue());
		assertEquals(remote.colors, signals.getSignalPaths(POST, forward, all, null, null, false, Collections.emptyMap()).colors);
		assertEquals(0, signals.getSignalPaths(POST, forward, redOnly, null, null, false, Collections.emptyMap()).colors.size());
		assertTrue(signals.getSignalPaths(null, 0, all, POST, other, false, Collections.emptyMap()).missing, "Cannot approach on an outbound-only rail");
		assertTrue(signals.getSignalPaths(null, 0, all, POST, NEXT.offset(96, 0, 0), false, Collections.emptyMap()).missing);
		assertTrue(signals.getSignalPaths(null, 0, all, null, null, false, Collections.emptyMap()).missing);

		final Map<Position, Integer> labels = Collections.singletonMap(NEXT, red);
		final SignalPaths legacy = signals.getSignalPaths(null, 0, all, POST, before, true, labels);
		assertEquals(red, legacy.routes.get(NEXT).intValue());
		assertEquals(SignalPaths.bit(red), legacy.available);
		assertEquals(blue, signals.getSignalPaths(null, 0, all, POST, before, false, labels).routes.get(NEXT).intValue(),
				"A stale choice cannot override an unambiguous live colour");
	}

	@Test
	void unpaintedAndGroupedExitsCanBeLinkedAndAmbiguityNeedsAPhysicalChoice(@TempDir Path save) {
		final int blue = SignalProfiles.DYE_COLORS[11], green = SignalProfiles.DYE_COLORS[13], red = SignalProfiles.DYE_COLORS[14];
		final TestSimulator simulator = new TestSimulator(save);
		final SignalNetwork signals = new SignalNetwork(simulator);
		final Position before = POST.offset(-16, 0, 0);
		final Position other = NEXT.offset(0, 0, 4);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		simulator.addRail(before, POST, 80, 0);
		final Rail first = simulator.addRail(POST, NEXT, 80, 80);
		final Rail second = simulator.addRail(POST, other, 80, 80);
		final SignalPaths unpainted = signals.getSignalPaths(null, 0, all, POST, before, false, Collections.emptyMap());
		assertFalse(unpainted.missing);
		assertEquals(2, unpainted.colors.size());
		assertEquals(0, unpainted.colors.get(NEXT).intValue());
		assertEquals(0, unpainted.available);

		final SignalModification firstPaint = new SignalModification(POST, NEXT, false);
		firstPaint.putColorToAdd(blue);
		first.applyModification(firstPaint);
		final SignalModification secondPaint = new SignalModification(POST, other, false);
		secondPaint.putColorToAdd(blue);
		second.applyModification(secondPaint);
		final SignalPaths group = signals.getSignalPaths(null, 0, all, POST, before, false, Collections.emptyMap());
		assertEquals(SignalPaths.bit(blue), group.available);
		assertEquals(blue, group.routes.get(NEXT).intValue());
		assertEquals(blue, group.routes.get(other).intValue());
		assertEquals(0, unpainted.available);

		final SignalModification extra = new SignalModification(POST, NEXT, false);
		extra.putColorToAdd(green);
		extra.putColorToAdd(red);
		first.applyModification(extra);
		final SignalPaths ambiguous = signals.getSignalPaths(null, 0, all, POST, before, false, Collections.emptyMap());
		assertEquals(SignalProfiles.DEFAULT_ROUTE, ambiguous.routes.get(NEXT).intValue());
		assertEquals(0, ambiguous.available);
		final SignalPaths chosen = signals.getSignalPaths(null, 0, all, POST, before, false, Collections.singletonMap(NEXT, red));
		assertEquals(red, chosen.routes.get(NEXT).intValue());
		assertEquals(SignalPaths.bit(red), chosen.available);
		assertEquals(ambiguous.colors, chosen.colors);
		assertEquals(SignalProfiles.DEFAULT_ROUTE, signals.getSignalPaths(null, 0, all, POST, before, false,
				Collections.singletonMap(NEXT, SignalProfiles.DYE_COLORS[0])).routes.get(NEXT).intValue());
	}

	@Test
	void identicalEntriesCanSplitEvenWhenAnExitKeepsAllEntryColours(@TempDir Path save) {
		final int blue = SignalProfiles.DYE_COLORS[11], pink = SignalProfiles.DYE_COLORS[6];
		final TestSimulator simulator = new TestSimulator(save);
		final Position approach = POST.offset(-16, 0, 0);
		final Position parallel = NEXT.offset(0, 0, 4);
		final Position top = NEXT.offset(16, 0, 0);
		final Position bottom = top.offset(0, 0, 4);
		final Position blank = top.offset(0, 0, 8);
		final Rail before = simulator.addRail(approach, POST, 80, 0);
		final Rail entry = simulator.addRail(POST, NEXT, 80, 80, blue, pink);
		simulator.addRail(POST, parallel, 80, 80, blue, pink);
		final Rail main = simulator.addRail(NEXT, top, 80, 80, blue, pink);
		final Rail branch = simulator.addRail(NEXT, bottom, 80, 80, pink);
		simulator.addRail(NEXT, blank, 80, 80);
		final float forward = Angle.E.angleDegrees;
		final IntAVLTreeSet all = new IntAVLTreeSet();
		final Map<Position, Integer> automatic = Collections.emptyMap();
		final SignalNetwork editor = new SignalNetwork(simulator);
		final SignalPaths local = editor.getSignalPaths(POST, forward, all, null, null, false, automatic);
		final SignalPaths remote = editor.getSignalPaths(null, 0, all, NEXT, POST, false, automatic);
		assertEquals(SignalPaths.bit(blue), local.available);
		assertEquals(SignalPaths.bit(blue), remote.available);
		assertEquals(SignalPaths.bit(pink), remote.shared);
		assertEquals(SignalProfiles.DEFAULT_ROUTE, remote.routes.get(blank).intValue());
		assertEquals(SignalProfiles.DEFAULT_ROUTE, remote.routes.get(bottom).intValue());
		for (boolean straight : new boolean[]{true, false}) {
			final Position destination = straight ? top : bottom;
			final GateTestVehicle train = makeTrain(simulator, 8, ObjectArrayList.of(
					new PathData(before, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
					new PathData(entry, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
					new PathData(straight ? main : branch, 0, 0, 0, 32, 48, NEXT, Angle.E, destination, Angle.W)));
			train.moveTo(15, simulator);
			final SignalNetwork network = indexTrain(simulator, train, POST, forward);
			final int expected = straight ? blue : SignalNetwork.NO_ROUTE_COLOR;
			assertEquals(expected, network.sampleFaceWithRoute(POST, forward, all, false, null, null, false, automatic).routeColor);
			assertEquals(expected, network.sampleFaceWithRoute(POST, forward, all, false, NEXT, POST, false, automatic).routeColor);
		}
	}

	@Test
	void advanceFacesUseTheirOwnApproachingTrainAndLocalOccupancy(@TempDir Path save) {
		final int blue = SignalProfiles.DYE_COLORS[11], pink = SignalProfiles.DYE_COLORS[6], orange = SignalProfiles.DYE_COLORS[1], red = SignalProfiles.DYE_COLORS[14];
		final TestSimulator simulator = new TestSimulator(save);
		final Position approach = POST.offset(-16, 0, 0);
		final Position third = NEXT.offset(16, 0, 0);
		final Position fork = third.offset(16, 0, 0);
		final Position top = fork.offset(16, 0, 0);
		final Position bottom = fork.offset(16, 0, 4);
		final Rail before = simulator.addRail(approach, POST, 80, 0);
		final Rail firstRail = simulator.addRail(POST, NEXT, 80, 80, blue);
		final Rail secondRail = simulator.addRail(NEXT, third, 80, 80, pink);
		final Rail thirdRail = simulator.addRail(third, fork, 80, 80, blue);
		final Map<Position, Integer> exits = new HashMap<>();
		exits.put(top, pink);
		exits.put(bottom, red);
		final GateTestVehicle[] trains = new GateTestVehicle[2];
		final Position[] posts = {POST, NEXT, third, fork};
		final int[] localDyes = {blue, pink, blue, orange};
		final float forward = Angle.E.angleDegrees;
		final IntAVLTreeSet all = new IntAVLTreeSet();
		final Rail upper = simulator.addRail(fork, top, 80, 80, pink, orange);
		final Rail lower = simulator.addRail(fork, bottom, 80, 80, red, orange);
		final SignalNetwork empty = new SignalNetwork(simulator);
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, empty.sampleFaceWithRoute(POST, forward, all, false, fork, exits).routeColor);
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, empty.sampleFaceWithRoute(POST, forward, all, false, fork, third, false, Collections.emptyMap()).routeColor);
		final SignalPaths paths = empty.getSignalPaths(POST, forward, all, fork, third, false, Collections.emptyMap());
		assertEquals(exits, paths.routes);
		assertEquals(SignalPaths.bit(orange), paths.shared);
		assertEquals(SignalPaths.bit(pink) | SignalPaths.bit(red), paths.available);
		assertEquals(Collections.singletonList(NEXT), empty.getOutgoingTrainExits(POST));

		for (int i = 0; i < trains.length; i++) {
			final Position exit = i == 0 ? top : bottom;
			final Position end = exit.offset(16, 0, 0);
			final Rail branch = i == 0 ? upper : lower;
			final Rail after = simulator.addRail(exit, end, 80, 80);
			final GateTestVehicle train = trains[i] = makeTrain(simulator, 8, ObjectArrayList.of(
					new PathData(before, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
					new PathData(firstRail, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
					new PathData(secondRail, 0, 0, 0, 32, 48, NEXT, Angle.E, third, Angle.W),
					new PathData(thirdRail, 0, 0, 0, 48, 64, third, Angle.E, fork, Angle.W),
					new PathData(branch, 0, 0, 0, 64, 80, fork, Angle.E, exit, Angle.W),
					new PathData(after, 0, 0, 0, 80, 96, exit, Angle.E, end, Angle.W)));
			train.moveTo(15, simulator);
			final SignalNetwork signals = indexTrain(simulator, train, POST, forward);
			for (int post = 0; post < posts.length; post++) {
				final IntAVLTreeSet filter = new IntAVLTreeSet(new int[]{localDyes[post]});
				final SignalNetwork.FaceSample sample = signals.sampleFaceWithRoute(posts[post], forward, filter, true, fork, exits);
				final SignalNetwork.FaceSample automatic = signals.sampleFaceWithRoute(posts[post], forward, filter, true, fork, third, false, Collections.emptyMap());
				assertEquals(sample.routeColor, automatic.routeColor);
				assertEquals(sample.distance, automatic.distance);
				assertEquals(sample.redstoneDistance, automatic.redstoneDistance);
				assertEquals(exits.get(exit).intValue(), sample.routeColor);
				assertEquals(SignalBlocks.CLEAR, sample.distance);
				assertEquals(SignalBlocks.CLEAR, sample.redstoneDistance);
			}
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, Angle.W.angleDegrees, all, false, fork, exits).routeColor);
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false, fork,
					Collections.singletonMap(i == 0 ? bottom : top, red)).routeColor);
			assertEquals(blue, signals.sampleFaceWithRoute(POST, forward, all, false, fork, Collections.singletonMap(exit, blue)).routeColor,
					"An exit label works even when its colour is absent from the exit rail");
			assertEquals(orange, signals.sampleFaceWithRoute(POST, forward, all, false, fork, third, false, Collections.singletonMap(exit, orange)).routeColor);
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false, fork, top, false, Collections.emptyMap()).routeColor,
					"The other arrival side must not show this train's exit");
		}
		for (int i = 0; i < trains.length; i++) {
			final GateTestVehicle train = trains[i];
			train.moveTo(15, simulator);
			final SignalNetwork signals = indexTrain(simulator, train, POST, forward);
			train.moveTo(17, simulator);
			assertEquals(i == 0 ? pink : red, signals.sampleFaceWithRoute(POST, forward, all, false, fork, exits).routeColor);
		}

		// Pink is already near the fork. Red is still approaching the first signal.
		trains[0].moveTo(62, simulator);
		trains[1].moveTo(15, simulator);
		trains[0].initVehiclePositions(simulator.frame);
		final SignalNetwork signals = indexTrain(simulator, trains[0], POST, forward);
		signals.indexApproaches(trains[1]);
		assertEquals(red, signals.sampleFaceWithRoute(POST, forward, all, false, fork, exits).routeColor);
		assertEquals(pink, signals.sampleFaceWithRoute(fork, forward, all, false, fork, exits).routeColor);

		simulator.addTrain(fork, bottom, trains[0].getId() + 1000);
		final SignalNetwork.FaceSample blocked = signals.sampleFaceWithRoute(fork, forward, all, true, fork, exits);
		assertEquals(0, blocked.distance, "A train on the other Orange branch holds the fork at Stop");
		assertEquals(0, blocked.redstoneDistance);
		assertEquals(pink, blocked.routeColor);
		final SignalNetwork.FaceSample automatic = signals.sampleFaceWithRoute(fork, forward, all, true, fork, third, false, Collections.emptyMap());
		assertEquals(0, automatic.distance);
		assertEquals(0, automatic.redstoneDistance);
		assertEquals(pink, automatic.routeColor);
		for (Position post : posts) {
			final SignalNetwork.FaceSample local = signals.sampleFaceWithRoute(post, forward, all, true);
			final SignalNetwork.FaceSample linked = signals.sampleFaceWithRoute(post, forward, all, true, fork, exits);
			assertEquals(local.distance, linked.distance);
			assertEquals(local.redstoneDistance, linked.redstoneDistance);
		}
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false,
				top, Collections.singletonMap(top.offset(16, 0, 0), pink)).routeColor, "Red never traverses the junction on the top branch");
		simulator.rails.remove(lower);
		simulator.sync();
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false, fork, exits).routeColor);
		simulator.addRail(fork, bottom, 0, 80, red, orange);
		assertFalse(signals.getOutgoingTrainExits(fork).contains(bottom));
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false, fork, exits).routeColor,
				"The old plan cannot select an exit that is now inbound only");
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, all, false, fork, third, false, Collections.emptyMap()).routeColor);
	}

	@Test
	void advanceIndicationEndsAtTheNextScheduledStopOrReversal(@TempDir Path save) {
		for (boolean turnback : new boolean[]{false, true}) {
			final TestSimulator simulator = new TestSimulator(save.resolve(Boolean.toString(turnback)));
			final Position far = NEXT.offset(16, 0, 0);
			final Position end = (turnback ? POST : far).offset(16, 0, 4);
			final Position approach = POST.offset(-16, 0, 0);
			final Rail incoming = simulator.addRail(approach, POST, 80, 80);
			final Rail platform = simulator.addRail(POST, NEXT, 80, 80);
			final Position outgoingEnd = turnback ? POST : far;
			final Rail outgoing = turnback ? platform : simulator.addRail(NEXT, far, 80, 80);
			final Rail last = simulator.addRail(outgoingEnd, end, 80, 80);
			final Angle direction = turnback ? Angle.W : Angle.E;
			final GateTestVehicle train = makeTrain(simulator, 8, ObjectArrayList.of(
					new PathData(incoming, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
					new PathData(platform, turnback ? 0 : 777, turnback ? 0 : 1000, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
					new PathData(outgoing, 0, 0, 0, 32, 48, NEXT, direction, outgoingEnd, direction.getOpposite()),
					new PathData(last, 0, 0, 0, 48, 64, outgoingEnd, Angle.E, end, Angle.W)));
			train.moveTo(15, simulator);
			final SignalNetwork signals = indexTrain(simulator, train, POST, Angle.E.angleDegrees);
			assertEquals(turnback ? SignalNetwork.Reason.REVERSAL : SignalNetwork.Reason.STOP,
					inspect(signals, NEXT, POST, false, Collections.emptyMap()).reason());
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, Angle.E.angleDegrees, new IntAVLTreeSet(), false,
					NEXT, Collections.singletonMap(outgoingEnd, 123)).routeColor);
			train.moveTo(24, simulator);
			final SignalNetwork atPlatform = indexTrain(simulator, train, NEXT, direction.angleDegrees);
			assertFalse(atPlatform.sampleFaceWithRoute(NEXT, direction.angleDegrees, new IntAVLTreeSet(), false).hasTrainPath,
					"A future leg must not clear the face across a stop or reversal");
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, atPlatform.sampleFaceWithRoute(NEXT, direction.angleDegrees, new IntAVLTreeSet(), false,
					NEXT, Collections.singletonMap(outgoingEnd, 123)).routeColor, "An approach across a stop or reversal belongs to the next leg");
		}
	}

	@Test
	void routeColourFollowsTheSelectedTrainThroughTheSharedThroat(@TempDir Path save) {
		final int blue = 0x334CB2;
		final int green = 0x667F33;
		final TestSimulator simulator = new TestSimulator(save);
		final Position approach = POST.offset(-16, 0, 0);
		final Position fork = NEXT.offset(16, 0, 0);
		final Rail before = simulator.addRail(approach, POST, 80, 80);
		final Rail entry = simulator.addRail(POST, NEXT, 80, 80, blue, green);
		final Rail shared = simulator.addRail(NEXT, fork, 80, 80, blue, green);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		final float forward = Angle.E.angleDegrees;
		final int[] colours = {blue, green};
		final Rail[] branches = new Rail[2];
		final Position[] ends = {fork.offset(16, 0, 0), fork.offset(16, 0, 4)};
		for (int i = 0; i < branches.length; i++) branches[i] = simulator.addRail(fork, ends[i], 80, 80, colours[i]);
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, new SignalNetwork(simulator).sampleFaceWithRoute(POST, forward, all, false).routeColor);

		for (int i = 0; i < branches.length; i++) {
			final GateTestVehicle train = makeTrain(simulator, 10, ObjectArrayList.of(
					new PathData(before, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
					new PathData(entry, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
					new PathData(shared, 0, 0, 0, 32, 48, NEXT, Angle.E, fork, Angle.W),
					new PathData(branches[i], 0, 0, 0, 48, 64, fork, Angle.E, ends[i], Angle.W)));
			train.moveTo(15, simulator);
			final SignalNetwork network = indexTrain(simulator, train, POST, forward);
			assertEquals(colours[i], network.sampleFaceWithRoute(POST, forward, all, false).routeColor);
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, network.sampleFaceWithRoute(POST, Angle.W.angleDegrees, all, false).routeColor);
			simulator.addTrain(POST, NEXT, train.getId() + 1);
			final SignalNetwork.FaceSample stopped = network.sampleFaceWithRoute(POST, forward, all, true);
			assertTrue(stopped.hasTrainPath);
			assertEquals(0, stopped.distance);
			assertEquals(colours[i], stopped.routeColor, "A routed Stop can have its own appearance");
			train.moveTo(19, simulator);
			assertEquals(colours[i], network.sampleFaceWithRoute(POST, forward, all, false).routeColor, "Same route while passing the face");
		}
	}

	@Test
	void selectedRouteDyesResolveBothBranchesWhilePinkProtectsTheEntireJunction(@TempDir Path save) {
		final int blue = SignalProfiles.DYE_COLORS[11];
		final int green = SignalProfiles.DYE_COLORS[13];
		final int pink = SignalProfiles.DYE_COLORS[6];
		final IntAVLTreeSet routes = new IntAVLTreeSet(new int[]{blue, green});
		final IntAVLTreeSet blueOnly = new IntAVLTreeSet(new int[]{blue});
		final float forward = Angle.E.angleDegrees;
		for (int route : routes) {
			final TestSimulator simulator = new TestSimulator(save.resolve(Integer.toHexString(route)));
			final Position approach = POST.offset(-16, 0, 0);
			final Position fork = NEXT.offset(16, 0, 0);
			final Position top = fork.offset(16, 0, 0);
			final Position bottom = fork.offset(16, 0, 4);
			final Position destination = route == blue ? top : bottom;
			final Position other = route == blue ? bottom : top;
			final Position exit = destination.offset(32, 0, 0);
			final Position conflictEnd = other.offset(32, 0, 0);
			final Rail before = simulator.addRail(approach, POST, 80, 80);
			final Rail entry = simulator.addRail(POST, NEXT, 80, 80, blue, green, pink);
			final Rail shared = simulator.addRail(NEXT, fork, 80, 80, blue, green, pink);
			final Rail upper = simulator.addRail(fork, top, 80, 80, blue, pink);
			final Rail lower = simulator.addRail(fork, bottom, 80, 80, green, pink);
			simulator.addRail(fork, bottom.offset(0, 0, 4), 80, 80);
			final Rail after = simulator.addRail(destination, exit, 80, 80);
			final Rail conflict = simulator.addRail(other, conflictEnd, 80, 80, pink);
			final GateTestVehicle train = makeTrain(simulator, 10, ObjectArrayList.of(
					new PathData(before, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
					new PathData(entry, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
					new PathData(shared, 0, 0, 0, 32, 48, NEXT, Angle.E, fork, Angle.W),
					new PathData(route == blue ? upper : lower, 0, 0, 0, 48, 64, fork, Angle.E, destination, Angle.W),
					new PathData(after, 0, 0, 0, 64, 96, destination, Angle.E, exit, Angle.W)));
			train.moveTo(15, simulator);
			final SignalNetwork signals = indexTrain(simulator, train, POST, forward);

			final SignalNetwork.FaceSample clear = signals.sampleFaceWithRoute(POST, forward, routes, true);
			assertEquals(route, clear.routeColor);
			assertEquals(SignalBlocks.CLEAR, clear.distance);
			assertEquals(SignalBlocks.CLEAR, clear.redstoneDistance);
			assertEquals(SignalNetwork.NO_ROUTE_COLOR, signals.sampleFaceWithRoute(POST, forward, new IntAVLTreeSet(), false).routeColor, "Without a filter both the branch dye and Pink remain");
			final int expectedForBlueOnly = route == blue ? blue : SignalNetwork.NO_ROUTE_COLOR;
			assertEquals(expectedForBlueOnly, signals.sampleFaceWithRoute(POST, forward, blueOnly, false).routeColor, "The blue filter must follow the train past both shared rails");
			final IntAVLTreeSet all = new IntAVLTreeSet();
			final SignalPaths local = signals.getSignalPaths(POST, forward, all, null, null, false, Collections.emptyMap());
			assertEquals(SignalPaths.bit(blue) | SignalPaths.bit(green), local.available);
			final SignalNetwork.Trace split = new SignalNetwork.Trace();
			assertEquals(route, signals.sampleFaceWithRoute(POST, forward, all, false, null, null, false, Collections.emptyMap(), split).routeColor);
			assertEquals(fork, split.split());
			assertEquals(destination, split.exit());
			assertEquals(SignalPaths.bit(route) | SignalPaths.bit(pink), split.connectors());
			assertEquals(expectedForBlueOnly, signals.sampleFaceWithRoute(POST, forward, blueOnly, false, null, null, false, Collections.emptyMap()).routeColor);
			assertEquals(pink, signals.sampleFaceWithRoute(POST, forward, all, false, null, null, false, Collections.singletonMap(NEXT, pink)).routeColor);
			assertEquals(route, signals.sampleFaceWithRoute(POST, forward, routes, false, null, null, false, Collections.singletonMap(NEXT, pink)).routeColor,
					"An explicit local choice cannot bypass the face's filter");

			// This off-route rail shares only Pink with the entry. Both physical occupancy and a reservation must hold Stop.
			simulator.addTrain(other, conflictEnd, train.getId() + 1);
			final SignalNetwork.FaceSample occupied = signals.sampleFaceWithRoute(POST, forward, routes, true);
			assertEquals(0, occupied.distance);
			assertEquals(0, occupied.redstoneDistance);
			assertEquals(route, occupied.routeColor);
			train.moveTo(15, simulator); // Clear the other train's position before reserving its rail.
			assertEquals(SignalBlocks.CLEAR, signals.sampleFaceWithRoute(POST, forward, routes, false).distance);
			final PathData pinkOnly = new PathData(conflict, 0, 0, 0, 0, 32, other, Angle.E, conflictEnd, Angle.W);
			assertFalse(pinkOnly.isSignalBlocked(train.getId() + 1, Rail.BlockReservation.CURRENTLY_RESERVE));
			final SignalNetwork.FaceSample reserved = signals.sampleFaceWithRoute(POST, forward, routes, true);
			assertEquals(0, reserved.distance);
			assertEquals(0, reserved.redstoneDistance);
			assertEquals(route, reserved.routeColor);
			final SignalNetwork.FaceSample filteredStop = signals.sampleFaceWithRoute(POST, forward, blueOnly, true);
			assertEquals(0, filteredStop.distance);
			assertEquals(0, filteredStop.redstoneDistance);
			assertEquals(expectedForBlueOnly, filteredStop.routeColor);
		}
	}

	@Test
	void unresolvedEntryDyesCannotSelectAColourFromTheFollowingBlock(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final Position approach = POST.offset(-16, 0, 0);
		final Position boundary = NEXT.offset(16, 0, 0);
		final Position end = boundary.offset(16, 0, 0);
		final Rail before = simulator.addRail(approach, POST, 80, 80);
		final Rail entry = simulator.addRail(POST, NEXT, 80, 80, 1, 2);
		final Rail plain = simulator.addRail(NEXT, boundary, 80, 80);
		final Rail later = simulator.addRail(boundary, end, 80, 80, 1);
		final GateTestVehicle train = makeTrain(simulator, 10, ObjectArrayList.of(
				new PathData(before, 0, 0, 0, 0, 16, approach, Angle.E, POST, Angle.W),
				new PathData(entry, 0, 0, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
				new PathData(plain, 0, 0, 0, 32, 48, NEXT, Angle.E, boundary, Angle.W),
				new PathData(later, 0, 0, 0, 48, 64, boundary, Angle.E, end, Angle.W)));
		train.moveTo(15, simulator);
		final float forward = Angle.E.angleDegrees;
		final SignalNetwork network = indexTrain(simulator, train, POST, forward);
		assertEquals(SignalNetwork.NO_ROUTE_COLOR, network.sampleFaceWithRoute(POST, forward, new IntAVLTreeSet(), false).routeColor);
	}

	@Test
	void onlyThePassedFaceWaitsForEightBlocksOfHeadTravel(@TempDir Path save) {
		for (Angle direction : new Angle[]{Angle.E, Angle.W}) {
			final TestSimulator simulator = new TestSimulator(save.resolve(direction.name()));
			final int step = direction == Angle.E ? 1 : -1;
			final GateTestVehicle train = makeTrain(simulator, step, new int[]{0, 16, 32, 48, 64, 80, 96});
			final Position s1 = new Position(step * 32, 0, 0);
			final Position s2 = new Position(step * 48, 0, 0);
			final Position s3 = new Position(step * 64, 0, 0);
			final Position behind = new Position(step * 16, 0, 0);
			final IntAVLTreeSet all = new IntAVLTreeSet();
			final float forward = direction.angleDegrees;
			final float opposing = direction.getOpposite().angleDegrees;

			train.moveTo(31, simulator);
			final SignalNetwork signals = indexTrain(simulator, train, s1, forward);
			assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(s1, forward, all));
			for (double progress : new double[]{32.1, 39.99, 40, 41}) {
				train.moveTo(progress, simulator);
				final int expected = progress < 40 ? SignalBlocks.CLEAR : 0;
				assertEquals(expected, signals.distanceToStop(s1, forward, all), "Driver-facing S1 at " + progress);
				train.gateReads = 0;
				final int face = signals.sampleFace(s1, forward, all, true);
				final int normalReads = train.gateReads;
				train.gateReads = 0;
				final SignalNetwork.Trace trace = new SignalNetwork.Trace();
				final SignalNetwork.FaceSample detailed = signals.sampleFaceWithRoute(s1, forward, all, true, null, null, false, Collections.emptyMap(), trace);
				assertEquals(normalReads, train.gateReads, "Inspection must not repeat signal checks");
				assertEquals(progress < 40, trace.passing());
				assertEquals(expected, detailed.distance);
				assertEquals(0, detailed.redstoneDistance);
				assertEquals(expected, face & 3, "Visual aspect");
				assertEquals(0, face >> 2 & 3, "Redstone reads actual occupancy throughout");
				assertEquals(0, signals.distanceToStop(s2, opposing, all), "Opposing S2");
				assertEquals(1, signals.distanceToStop(s3, opposing, all), "Opposing S3 warns immediately");
				assertEquals(0, signals.distanceToStop(s1, opposing, all), "Other side of S1 sees the tail");
				assertEquals(0, signals.distanceToStop(behind, forward, all), "Following signal sees the tail");
			}

			train.moveTo(34, simulator);
			final SignalNetwork justEntered = indexTrain(simulator, train, s1, forward);
			simulator.addTrain(s2, s3, train.getId() + 1);
			assertEquals(1, justEntered.distanceToStop(s1, forward, all), "A train ahead still gives caution");
			simulator.addTrain(s1, s2, train.getId() + 2);
			assertEquals(0, justEntered.distanceToStop(s1, forward, all), "Another train on the protected rail still gives stop");
		}
	}

	@Test
	void bufferContinuesOverShortRailsOfAColouredSection(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final GateTestVehicle train = makeTrain(simulator, 1, new int[]{0, 16, 32, 36, 48, 64, 80, 96}, 2, 3);
		final Position entry = new Position(32, 0, 0);
		final Position junction = new Position(36, 0, 0);
		final Position exit = new Position(48, 0, 0);
		final IntAVLTreeSet filter = new IntAVLTreeSet(new int[]{1});
		train.moveTo(39.99, simulator);
		final SignalNetwork signals = indexTrain(simulator, train, entry, Angle.E.angleDegrees);
		assertEquals(SignalBlocks.CLEAR, signals.distanceToStop(entry, Angle.E.angleDegrees, filter), "Head is on the second rail");
		assertEquals(0, signals.distanceToStop(exit, Angle.W.angleDegrees, filter));
		simulator.addTrain(junction, exit, train.getId() + 1);
		assertEquals(0, signals.distanceToStop(entry, Angle.E.angleDegrees, filter), "Another occupant on the second rail");
		train.moveTo(40, simulator);
		assertEquals(0, signals.distanceToStop(entry, Angle.E.angleDegrees, filter), "Eight blocks from the original entry");
	}

	@Test
	void anotherTrainsReservationStopsThePassedFace(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final GateTestVehicle train = makeTrain(simulator, 1, new int[]{0, 16, 32, 48, 64, 80}, 2);
		final PathData entry = train.vehicleExtraData.immutablePath.get(2);
		assertFalse(entry.isSignalBlocked(train.getId() + 1, Rail.BlockReservation.CURRENTLY_RESERVE));
		train.moveTo(34, simulator);
		assertTrue(entry.isSignalBlocked(train.getId(), Rail.BlockReservation.DO_NOT_RESERVE));
		final SignalNetwork signals = indexTrain(simulator, train, NEXT, Angle.E.angleDegrees);
		assertEquals(0, signals.distanceToStop(NEXT, Angle.E.angleDegrees, new IntAVLTreeSet(new int[]{1})));
	}

	@Test
	void swappingEndsAtATurnbackDoesNotCountAsPassingThePost(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final Position start = new Position(0, 0, 0);
		final Rail siding = simulator.addRail(start, POST, 80, 80);
		final Rail platform = simulator.addRail(POST, NEXT, 80, 80);
		final GateTestVehicle train = makeTrain(simulator, 4, ObjectArrayList.of(
				new PathData(siding, 0, 0, 0, 0, 16, start, Angle.E, POST, Angle.W),
				new PathData(platform, 777, 1000, 0, 16, 32, POST, Angle.E, NEXT, Angle.W),
				new PathData(platform, 0, 0, 0, 32, 48, NEXT, Angle.W, POST, Angle.E),
				new PathData(siding, 0, 0, 0, 48, 64, POST, Angle.W, start, Angle.E)));
		// At the turnback the head jumps forward by the car length while the physical train stays on the platform.
		train.moveTo(32 + train.vehicleExtraData.getTotalVehicleLength(), simulator);
		final SignalNetwork signals = indexTrain(simulator, train, NEXT, Angle.W.angleDegrees);
		assertEquals(0, signals.distanceToStop(NEXT, Angle.W.angleDegrees, new IntAVLTreeSet()));
	}

	@Test
	void reenteringARailAlreadyOccupiedByTheTailKeepsTheFaceAtStop(@TempDir Path save) {
		final TestSimulator simulator = new TestSimulator(save);
		final Position start = new Position(0, 0, 0);
		final Position fork = new Position(22, 0, 0);
		final Position bend = new Position(19, 0, 4);
		final Rail siding = simulator.addRail(start, POST, 80, 80);
		final Rail repeated = simulator.addRail(POST, fork, 80, 80);
		final Rail outgoing = simulator.addRail(fork, bend, 80, 80);
		final Rail returning = simulator.addRail(bend, POST, 80, 80);
		final Rail exit = simulator.addRail(fork, NEXT, 80, 80);
		final GateTestVehicle train = makeTrain(simulator, 16, ObjectArrayList.of(
				new PathData(siding, 0, 0, 0, 0, 16, start, Angle.E, POST, Angle.W),
				new PathData(repeated, 0, 0, 0, 16, 22, POST, Angle.E, fork, Angle.W),
				new PathData(outgoing, 0, 0, 0, 22, 27, fork, Angle.W, bend, Angle.E),
				new PathData(returning, 0, 0, 0, 27, 32, bend, Angle.W, POST, Angle.E),
				new PathData(repeated, 0, 0, 0, 32, 38, POST, Angle.E, fork, Angle.W),
				new PathData(exit, 0, 0, 0, 38, 48, fork, Angle.E, NEXT, Angle.W)));
		train.moveTo(31, simulator);
		final SignalNetwork signals = indexTrain(simulator, train, POST, Angle.E.angleDegrees);
		final IntAVLTreeSet all = new IntAVLTreeSet();
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, all), "Tail still occupies the first traversal");
		train.moveTo(33, simulator);
		assertEquals(0, signals.distanceToStop(POST, Angle.E.angleDegrees, all), "Head has entered the same rail again");
	}

	private static GateTestVehicle makeTrain(TestSimulator simulator, int step, int[] distances, int... colouredEdges) {
		final Angle direction = step > 0 ? Angle.E : Angle.W;
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		final IntAVLTreeSet coloured = new IntAVLTreeSet(colouredEdges);
		for (int i = 0; i + 1 < distances.length; i++) {
			final Position from = new Position(step * distances[i], 0, 0);
			final Position to = new Position(step * distances[i + 1], 0, 0);
			final Rail rail = simulator.addRail(from, to, 80, 80, coloured.contains(i) ? new int[]{1} : new int[]{});
			path.add(new PathData(rail, 0, 0, 0, distances[i], distances[i + 1], from, direction, to, direction.getOpposite()));
		}
		return makeTrain(simulator, 10, path);
	}

	private static GateTestVehicle makeTrain(TestSimulator simulator, int length, ObjectArrayList<PathData> path) {
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar("test", length, 2, -1, 1, 0, 0));
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 16, cars, ObjectArrayList.of(path.get(0)),
				new ObjectArrayList<>(path.subList(1, path.size() - 1)), ObjectArrayList.of(path.get(path.size() - 1)), path.get(0), false, 1, 1, false, 80, 0);
		return new GateTestVehicle(data, simulator);
	}

	private static SignalNetwork indexTrain(TestSimulator simulator, GateTestVehicle train, Position entry, float angle) {
		final SignalNetwork signals = new SignalNetwork(simulator);
		// Core's final Siding gets its vehicle accessor from Mixin in-game. Populate the same index directly in JUnit.
		signals.distanceToStop(entry, angle, new IntAVLTreeSet());
		signals.indexApproaches(train);
		return signals;
	}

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
			addTrain(from, to, id);
		}

		void addTrain(Position from, Position to, long id) {
			final boolean reverse = from.compareTo(to) > 0;
			frame.computeIfAbsent(reverse ? to : from, unused -> new Object2ObjectAVLTreeMap<>())
					.computeIfAbsent(reverse ? from : to, unused -> new VehiclePosition()).addSegment(2, 12, id);
		}

		@Override
		public ObjectImmutableList<ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>>> mtr$getVehiclePositions() {
			return ObjectImmutableList.of(ObjectArrayList.of(frame, new Object2ObjectAVLTreeMap<>()));
		}
	}

	// Forward the Mixin invoker to Core's actual reservation and exit-clearance check in plain JUnit.
	private static final class GateTestVehicle extends Vehicle implements VehicleAccessor, VehicleSchemaAccessor {
		private int gateReads;

		GateTestVehicle(VehicleExtraData data, Simulator simulator) {
			super(data, null, TransportMode.TRAIN, simulator);
		}

		void moveTo(double progress, TestSimulator simulator) {
			railProgress = progress;
			simulator.frame.clear();
			initVehiclePositions(simulator.frame);
		}

		@Override
		public double mtr$getRailProgress() {
			return railProgress;
		}

		@Override
		public double mtr$getSpeed() {
			return speed;
		}

		@Override
		public boolean mtr$checkSignal(int index, ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> positions, boolean reserve, boolean secondPass) {
			assertFalse(reserve, "Signal inspection must never reserve rails");
			gateReads++;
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
