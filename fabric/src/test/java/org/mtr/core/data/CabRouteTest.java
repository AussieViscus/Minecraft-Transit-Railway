package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.ListDataResponse;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class CabRouteTest {

	private static final TransportMode TRAIN = TransportMode.TRAIN;
	@TempDir Path save;

	@Test
	void simulatedTurnbacksSwitchAtTheSharedStopIncludingTheRepeatBoundary() throws ReflectiveOperationException {
		final Simulator sim = world();
		final Position yard = new Position(-30, 64, 0);
		final Position exit = new Position(-10, 64, 0);
		sim.rails.add(Rail.newSidingRail(yard, Angle.E, exit, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		final Siding siding = new Siding(yard, exit, 20, TRAIN, sim);
		siding.setVehicleCars(ObjectArrayList.of(new VehicleCar("test", 8, 3, -2, 2, 0, 0)));
		sim.sidings.add(siding);
		final Platform a = platform(sim, 0, "Sunbury");
		final Platform b = platform(sim, 100, "East Pakenham");
		track(sim, -10, 0);
		track(sim, 10, 100);
		final Route east = route(sim, "Via Metro Tunnel", a, b);
		final Route west = route(sim, "Via Town Hall", b, a);
		final Depot depot = depot(sim, east, west);
		depot.setCorners(yard, exit);
		depot.setRepeatInfinitely(true);
		sim.sync();
		Depot.generateDepots(sim, ObjectArrayList.of(depot));
		for (int i = 0; i < 100 && depot.getLastGeneratedStatus() == Depot.GeneratedStatus.NONE; i++) {
			depot.tick();
			siding.tick();
		}
		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, depot.getLastGeneratedStatus());
		siding.simulateTrain(50, null);
		final java.lang.reflect.Field vehicles = Siding.class.getDeclaredField("vehicles");
		vehicles.setAccessible(true);
		final Vehicle train = (Vehicle) ((java.util.Set<?>) vehicles.get(siding)).iterator().next();
		final VehicleExtraData data = train.vehicleExtraData;
		final ObjectArrayList<Object2ObjectAVLTreeMap<Position, Object2ObjectAVLTreeMap<Position, VehiclePosition>>> frames =
				ObjectArrayList.of(new Object2ObjectAVLTreeMap<>(), new Object2ObjectAVLTreeMap<>());
		train.simulate(50, frames, null);
		assertEquals(0, data.getCabRouteId());
		train.startUp(0, sim.getCurrentMillis());

		boolean doorsOpen = false;
		int arrivals = 0;
		for (int tick = 0; tick < 5000 && arrivals < 4; tick++) {
			sim.rails.forEach(rail -> rail.tick1(sim));
			Collections.swap(frames, 0, 1);
			frames.get(1).clear();
			train.simulate(50, frames, null);
			final boolean nowOpen = data.getDoorMultiplier() > 0;
			if (nowOpen && !doorsOpen) {
				if (arrivals % 2 == 0) {
					assertPages(data, east, "East Pakenham");
				} else {
					assertPages(data, west, "Sunbury");
				}
				arrivals++;
			}
			doorsOpen = nowOpen;
			// A turnaround can reverse the vehicle. The original cab and the
			// opposite cab still need the same route for the entire next run.
			if (arrivals > 0 && train.getHeadPosition().x > 11 && train.getHeadPosition().x < 99) {
				assertEquals((arrivals % 2 == 1 ? east : west).getId(), data.getCabRouteId());
			}
		}
		assertEquals(4, arrivals);
		sim.stop();
	}

	private static void track(Simulator sim, int from, int to) {
		sim.rails.add(Rail.newRail(new Position(from, 64, 0), Angle.E, new Position(to, 64, 0), Angle.W, Rail.Shape.QUADRATIC,
				0, new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TRAIN));
	}

	@Test
	void sharedPlatformKeepsIncomingRouteUntilArrivalThenReplacesBothPages() {
		final Simulator sim = world();
		final Platform a = platform(sim, 0, "Sunbury");
		final Platform b = platform(sim, 50, "East Pakenham");
		final Platform c = platform(sim, 100, "Watergardens");
		final Route first = route(sim, "Via Metro Tunnel", a, b);
		first.getRoutePlatforms().get(0).setCustomDestination("Interim override");
		final Route second = route(sim, "Via Town Hall", b, c);
		final Depot depot = depot(sim, first, second);
		assertEquals("Interim override", first.getDestination(0));

		final VehicleExtraData train = journey(a, b, c);
		assertTrue(train.updateCabRoute(depot, 0, 10, true));
		assertPages(train, first, "East Pakenham");
		assertFalse(train.updateCabRoute(depot, 1, 40, false));
		assertFalse(train.updateCabRoute(depot, 2, 54, false)); // rolling into the joint stop
		assertFalse(train.updateCabRoute(depot, 2, 55, true)); // stopped short
		assertPages(train, first, "East Pakenham");

		assertTrue(train.updateCabRoute(depot, 3, 60, true));
		assertPages(train, second, "Watergardens");
		assertFalse(train.updateCabRoute(depot, 3, 70, false));
		assertFalse(train.updateCabRoute(depot, 4, 106, false));
		assertFalse(train.updateCabRoute(depot, 5, 110, true)); // last stop
		assertPages(train, second, "Watergardens");
		assertTrue(train.updateCabRoute(depot, 5, 111, false)); // return to siding
		assertEquals(0, train.getCabRouteId());
		assertEquals("", train.getCabTerminus());
		assertEquals("", train.getCabSecondaryText());
		sim.stop();
	}

	@Test
	void liveEditsAndAnUnservedGapDoNotLeakTextFromAnotherRoute() {
		final Simulator sim = world();
		final Platform a = platform(sim, 0, "Sunbury");
		final Platform b = platform(sim, 50, "East Pakenham");
		final Platform c = platform(sim, 100, "West Footscray");
		final Route first = route(sim, "", a, b);
		final Route second = route(sim, "Via Town Hall", c, a);
		final Depot depot = depot(sim, first, second);
		final VehicleExtraData train = journey(a, b, c);
		assertTrue(train.updateCabRoute(depot, 1, 40, false));
		first.setSecondaryText(" Via Metro Tunnel ");
		assertTrue(train.updateCabRoute(depot, 1, 41, false));
		assertPages(train, first, "East Pakenham");
		first.setSecondaryText("  ");
		assertTrue(train.updateCabRoute(depot, 1, 42, false));
		assertEquals("", train.getCabSecondaryText());
		train.updateCabRoute(depot, 3, 60, true);
		assertPages(train, first, "East Pakenham");
		train.updateCabRoute(depot, 3, 71, false);
		assertEquals(0, train.getCabRouteId());
		train.updateCabRoute(depot, 4, 105, false);
		assertPages(train, second, "Sunbury");
		sim.stop();
	}

	@Test
	void dashboardSaveWorldReloadAndExplicitClearRetainTheRouteNumber() {
		final Simulator sim = world();
		final Route route = route(sim, "", platform(sim, 0, "Sunbury"), platform(sim, 50, "East Pakenham"));
		route.setRouteNumber("42");
		sim.sync();
		final JsonObject legacy = Utilities.getJsonObjectFromData(route);
		legacy.remove("secondaryText");
		final Route edited = new Route(new JsonReader(legacy), sim);
		assertEquals("", edited.getSecondaryText());
		edited.setSecondaryText("  Via Town Hall  ");
		update(sim, edited);
		assertEquals("Via Town Hall", route.getSecondaryText());
		sim.stop();
		final Simulator reloaded = world();
		final ClientData dashboard = new ClientData();
		final ListDataResponse list = new ListDataResponse(reloaded).list();
		new ListDataResponse(new JsonReader(Utilities.getJsonObjectFromData(list)), dashboard).write();
		final Route returned = dashboard.routeIdMap.get(route.getId());
		assertEquals("Via Town Hall", returned.getSecondaryText());
		assertEquals("42", returned.getRouteNumber());
		returned.setSecondaryText("");
		update(reloaded, returned);
		assertEquals("", reloaded.routeIdMap.get(route.getId()).getSecondaryText());
		assertEquals("42", reloaded.routeIdMap.get(route.getId()).getRouteNumber());
		reloaded.stop();
	}

	private static void update(Simulator sim, Route route) {
		final UpdateDataRequest request = new UpdateDataRequest(sim).addRoute(route);
		new UpdateDataRequest(new JsonReader(Utilities.getJsonObjectFromData(request)), sim).update();
	}

	private static void assertPages(VehicleExtraData train, Route expected, String terminus) {
		final VehicleExtraData snapshot = train.copy(0);
		assertEquals(expected.getId(), snapshot.getCabRouteId());
		assertEquals(terminus, snapshot.getCabTerminus());
		assertEquals(expected.getSecondaryText(), snapshot.getCabSecondaryText());
	}

	private Simulator world() {
		return new Simulator("test", new String[]{"test"}, save, false);
	}

	private static Platform platform(Simulator sim, int x, String name) {
		final Position start = new Position(x, 64, 0);
		final Position end = new Position(x + 10, 64, 0);
		sim.rails.add(Rail.newPlatformRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TRAIN));
		final Platform platform = new Platform(start, end, TRAIN, sim);
		sim.platforms.add(platform);
		final Station station = new Station(sim);
		station.setCorners(new Position(x - 1, 60, -1), new Position(x + 11, 70, 1));
		station.setName(name);
		sim.stations.add(station);
		return platform;
	}

	private static Route route(Simulator sim, String secondary, Platform start, Platform end) {
		final Route route = new Route(TRAIN, sim);
		route.setName("Test route");
		route.getRoutePlatforms().add(new RoutePlatformData(start.getId()));
		route.getRoutePlatforms().add(new RoutePlatformData(end.getId()));
		route.setSecondaryText(secondary);
		sim.routes.add(route);
		return route;
	}

	private static Depot depot(Simulator sim, Route first, Route second) {
		final Depot depot = new Depot(TRAIN, sim);
		depot.setName("Test depot");
		depot.getRouteIds().add(first.getId());
		depot.getRouteIds().add(second.getId());
		sim.depots.add(depot);
		sim.sync();
		return depot;
	}

	private static VehicleExtraData journey(Platform a, Platform b, Platform c) {
		final JsonArray path = new JsonArray();
		final long[] ids = {a.getId(), 0, b.getId(), 0, c.getId(), 0};
		final int[] stops = {0, 0, 1, 1, 2, 3};
		final int[] bounds = {0, 10, 50, 60, 100, 110, 150};
		for (int i = 0; i < ids.length; i++) {
			final PathData section = new PathData(null, ids[i], ids[i] == 0 ? 0 : 5000, stops[i], bounds[i], bounds[i + 1],
					new Position(bounds[i], 64, 0), Angle.E, new Position(bounds[i + 1], 64, 0), Angle.W);
			path.add(Utilities.getJsonObjectFromData(section));
		}
		final JsonObject data = new JsonObject();
		data.add("path", path);
		return new VehicleExtraData(new JsonReader(data));
	}
}
