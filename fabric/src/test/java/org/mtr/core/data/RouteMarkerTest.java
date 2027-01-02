package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.ListDataResponse;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class RouteMarkerTest {

	private static final TransportMode TRAIN = TransportMode.TRAIN;
	private static final String BRIDGE_STYLE = "shinkansen_bridge_2";
	@TempDir Path save;

	@Test
	void usingMarkerConnectorOnExistingTrackPreservesOneWayLimitSignalsAndStyles() {
		final Network network = new Network(save);
		final Rail existing = network.fastTrack;
		final Position start = existing.getPosition1(), end = existing.getPosition2();
		final SignalModification signal = new SignalModification(start, end, false);
		signal.putColorToAdd(0x123456);
		existing.applyModification(signal);
		final JsonObject before = Utilities.getJsonObjectFromData(existing);

		final Rail newTrack = Rail.newRail(end, Angle.W, start, Angle.E, Rail.Shape.QUADRATIC, 0,
				ObjectArrayList.of("default"), 300, 300, false, false, true, false, true, TRAIN);
		final UpdateDataRequest placement = new UpdateDataRequest(network.simulator).addRail(newTrack).setRouteMarker(newTrack.getHexId(), true);
		new UpdateDataRequest(new JsonReader(Utilities.getJsonObjectFromData(placement)), network.simulator).update();

		assertSame(existing, network.simulator.railIdMap.get(newTrack.getHexId()));
		final JsonObject after = Utilities.getJsonObjectFromData(existing);
		assertTrue(after.remove("routeMarker").getAsBoolean());
		assertEquals(before, after);
	}

	@Test
	void selectedServiceUsesSlowerBranchWithoutAddingStops() {
		final Network network = new Network(save);
		network.generate();
		assertTrue(network.pathRails().contains(network.fastTrack));
		assertFalse(network.pathRails().contains(network.firstMarker));

		network.arrival.getRouteMarkerIds().add(network.firstMarker.getHexId());
		network.arrival.getRouteMarkerIds().add(network.secondMarker.getHexId());
		network.generate();
		assertFalse(network.pathRails().contains(network.fastTrack));
		final List<PathData> markers = network.depot.getPath().stream().filter(segment -> segment.getRail().isRouteMarker()).collect(Collectors.toList());
		assertEquals(Arrays.asList(network.firstMarker, network.secondMarker), markers.stream().map(PathData::getRail).collect(Collectors.toList()));
		for (final PathData marker : markers) {
			assertEquals(0, marker.getDwellTime());
			assertEquals(0, marker.getSavedRailBaseId());
			assertEquals(0, marker.getStopIndex());
			assertEquals(80, marker.getSpeedLimitKilometersPerHour());
		}
		final PathData destination = network.depot.getPath().get(network.depot.getPath().size() - 1);
		assertEquals(network.end.getId(), destination.getSavedRailBaseId());
		assertEquals(network.end.getDwellTime(), destination.getDwellTime());
		assertEquals(1, destination.getStopIndex());
		assertEquals(2, network.route.getRoutePlatforms().size());
	}

	@Test
	void returnServiceCanUseDifferentRailsBetweenTheSameTwoPlatforms() {
		final Network network = new Network(save);
		final Position returnJunction = node(75, -10);
		final Rail returnMarker = Rail.newRail(node(0, 0), Angle.E, returnJunction, Angle.W, Rail.Shape.QUADRATIC, 0,
				new ObjectArrayList<>(), 0, 80, false, false, true, false, true, TRAIN);
		final Rail returnTrack = Rail.newRail(returnJunction, Angle.E, node(150, 0), Angle.W, Rail.Shape.QUADRATIC, 0,
				new ObjectArrayList<>(), 0, 80, false, false, true, false, true, TRAIN);
		returnMarker.setRouteMarker(true);
		network.simulator.rails.addAll(Arrays.asList(returnMarker, returnTrack,
				Rail.newTurnBackRail(node(180, 0), Angle.E, node(230, 0), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN)));
		final Platform origin = network.route.getRoutePlatforms().get(0).platform;
		network.arrival.getRouteMarkerIds().add(network.firstMarker.getHexId());
		final RoutePlatformData returnStop = new RoutePlatformData(origin.getId());
		returnStop.getRouteMarkerIds().add(returnMarker.getHexId());
		network.route.getRoutePlatforms().add(returnStop);
		network.generate();

		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, network.depot.getLastGeneratedStatus());
		final ObjectArrayList<String> visits = new ObjectArrayList<>();
		for (final PathData section : network.depot.getPath()) {
			if (section.getRail() == network.firstMarker || section.getRail() == returnMarker) {
				visits.add(section.getRail() == returnMarker ? "M2" : "M1");
				assertEquals(0, section.getSavedRailBaseId());
				assertEquals(0, section.getDwellTime());
			} else if (section.getSavedRailBaseId() == network.end.getId()) {
				visits.add("B");
			} else if (section.getSavedRailBaseId() == origin.getId()) {
				visits.add("A");
			}
		}
		// The depot's main path begins on departure from A, after the siding approach.
		assertEquals(Arrays.asList("M1", "B", "M2", "A"), visits);
		final ObjectArrayList<SimplifiedRoute> passengerRoutes = new ObjectArrayList<>();
		SimplifiedRoute.addToList(passengerRoutes, network.route);
		assertEquals(Arrays.asList(origin.getId(), network.end.getId(), origin.getId()), passengerRoutes.get(0).getPlatforms()
				.stream().map(SimplifiedRoutePlatform::getPlatformId).collect(Collectors.toList()));
	}

	@Test
	void wrongOrderOrRemovedMarkerFailsGenerationOnTheAffectedLeg() {
		final Network network = new Network(save);
		network.arrival.getRouteMarkerIds().add(network.secondMarker.getHexId());
		network.arrival.getRouteMarkerIds().add(network.firstMarker.getHexId());
		network.generate();
		assertEquals(Depot.GeneratedStatus.PATH_NOT_FOUND, network.depot.getLastGeneratedStatus());
		assertTrue(network.depot.getPath().isEmpty());

		network.arrival.getRouteMarkerIds().remove(0);
		new UpdateDataRequest(network.simulator).setRouteMarker(network.firstMarker.getHexId(), false).update();
		network.generate();
		assertEquals(Depot.GeneratedStatus.PATH_NOT_FOUND, network.depot.getLastGeneratedStatus());
		assertTrue(network.depot.getPath().isEmpty());
		assertEquals(1, network.arrival.getRouteMarkerIds().size());
	}

	@Test
	void worldAndDashboardRoundTripRetainOrderedMarkersAndCustomRailStyles() {
		final Network network = new Network(save);
		network.arrival.getRouteMarkerIds().add(network.firstMarker.getHexId());
		network.arrival.getRouteMarkerIds().add(network.secondMarker.getHexId());
		network.arrival.setCustomDestination("Central");
		network.route.getRoutePlatforms().get(0).setStopType(RoutePlatformData.StopType.PICK_UP_ONLY);
		network.arrival.setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
		network.simulator.stop();
		final Simulator reloaded = openWorld(save);
		final ClientData dashboard = new ClientData();
		final ListDataResponse snapshot = new ListDataResponse(reloaded).list();
		new ListDataResponse(new JsonReader(Utilities.getJsonObjectFromData(snapshot)), dashboard).write();

		for (final Data data : Arrays.asList(reloaded, dashboard)) {
			final Route route = data.routeIdMap.get(network.route.getId());
			assertEquals(network.arrival.getRouteMarkerIds(), route.getRoutePlatforms().get(1).getRouteMarkerIds());
			assertEquals("Central", route.getRoutePlatforms().get(1).getCustomDestination());
			assertEquals(RoutePlatformData.StopType.PICK_UP_ONLY, route.getRoutePlatforms().get(0).getStopType());
			assertEquals(RoutePlatformData.StopType.DROP_OFF_ONLY, route.getRoutePlatforms().get(1).getStopType());
			final Rail marker = data.railIdMap.get(network.firstMarker.getHexId());
			assertTrue(marker.isRouteMarker());
			assertEquals(Arrays.asList(BRIDGE_STYLE), marker.getStyles());
			assertEquals(0, marker.getSpeedLimitKilometersPerHour(true));
			assertFalse(marker.isPlatform());
		}
		assertEquals(2, dashboard.rails.size());
		assertFalse(Utilities.getJsonObjectFromData(network.fastTrack).has("routeMarker"));
		assertFalse(Utilities.getJsonObjectFromData(network.route.getRoutePlatforms().get(0)).has("routeMarkerIds"));
	}

	@Test
	void oldStopsAndUnknownPidRulesDefaultToNormalAndResetCleanly() {
		final RoutePlatformData stop = new RoutePlatformData(new JsonReader(Utilities.parseJson("{\"platformId\":42}")));
		assertEquals(42, stop.getPlatformId());
		assertEquals(RoutePlatformData.StopType.NORMAL, stop.getStopType());
		stop.setStopType(RoutePlatformData.StopType.PICK_UP_ONLY);
		stop.updateData(new JsonReader(Utilities.parseJson("{\"pidStopType\":\"FUTURE_VALUE\"}")));
		assertEquals(RoutePlatformData.StopType.NORMAL, stop.getStopType());
		stop.setStopType(RoutePlatformData.StopType.DROP_OFF_ONLY);
		stop.updateData(new JsonReader(Utilities.getJsonObjectFromData(new RoutePlatformData(42))));
		assertEquals(RoutePlatformData.StopType.NORMAL, stop.getStopType());
	}

	private static Simulator openWorld(Path save) {
		return new Simulator("test", new String[]{"test"}, save, false);
	}

	private static Position node(int x, int z) {
		return new Position(x, 64, z);
	}

	private static class Network {

		final Simulator simulator;
		final Depot depot;
		final Route route;
		final Platform end;
		final RoutePlatformData arrival;
		final Rail fastTrack, firstMarker, secondMarker;

		Network(Path save) {
			simulator = openWorld(save);
			final Position start1 = node(-30, 0), split = node(0, 0), merge = node(150, 0), end2 = node(180, 0);
			final Position via1 = node(50, 10), via2 = node(100, 10);
			final Position yard1 = node(-90, 0), yard2 = node(-60, 0);
			simulator.rails.add(Rail.newRail(yard2, Angle.E, start1, Angle.W, Rail.Shape.QUADRATIC, 0,
					new ObjectArrayList<>(), 120, 120, false, false, true, false, true, TRAIN));
			fastTrack = track(split, merge, 160);
			firstMarker = track(split, via1, 80);
			secondMarker = track(via1, via2, 80);
			track(via2, merge, 80);
			simulator.rails.add(Rail.newSidingRail(yard1, Angle.E, yard2, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
			simulator.sidings.add(new Siding(yard1, yard2, 30, TRAIN, simulator));
			final Platform start = platform(start1, split);
			end = platform(merge, end2);
			end.setDwellTime(6000);
			route = new Route(TRAIN, simulator);
			route.setName("Through service");
			route.getRoutePlatforms().add(new RoutePlatformData(start.getId()));
			arrival = new RoutePlatformData(end.getId());
			route.getRoutePlatforms().add(arrival);
			simulator.routes.add(route);
			depot = new Depot(TRAIN, simulator);
			depot.setName("Test depot");
			depot.setCorners(yard1, yard2);
			depot.getRouteIds().add(route.getId());
			simulator.depots.add(depot);
			simulator.sync();
			new UpdateDataRequest(simulator).setRouteMarker(firstMarker.getHexId(), true).update();
			new UpdateDataRequest(simulator).setRouteMarker(secondMarker.getHexId(), true).update();
		}

		private Platform platform(Position start, Position end) {
			simulator.rails.add(Rail.newPlatformRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
			final Platform platform = new Platform(start, end, TRAIN, simulator);
			simulator.platforms.add(platform);
			return platform;
		}

		private Rail track(Position start, Position end, int speed) {
			final Rail rail = Rail.newRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0,
					ObjectArrayList.of(BRIDGE_STYLE), speed, 0, false, false, true, false, true, TRAIN);
			simulator.rails.add(rail);
			return rail;
		}

		void generate() {
			simulator.sync();
			Depot.generateDepots(simulator, ObjectArrayList.of(depot));
			for (int tick = 0; tick < 100; tick++) {
				depot.tick();
				simulator.sidings.forEach(Siding::tick);
			}
		}

		List<Rail> pathRails() {
			return depot.getPath().stream().map(PathData::getRail).collect(Collectors.toList());
		}
	}
}
