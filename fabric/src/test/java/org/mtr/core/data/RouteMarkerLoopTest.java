package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RouteMarkerLoopTest {

	@Test
	void returningToTheSamePlatformViaAMarkerProducesASecondArrival(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final TransportMode train = TransportMode.TRAIN;
		final Rail.Shape shape = Rail.Shape.QUADRATIC;
		final ObjectArrayList<String> styles = new ObjectArrayList<>();
		final Position yardStart = new Position(-32, 64, 0);
		final Position yardEnd = new Position(-16, 64, 0);
		final Position loopStart = new Position(0, 64, 0);
		final Position loopEnd = new Position(16, 64, 0);
		final Position turnStart = new Position(32, 64, 0);
		final Position turnEnd = new Position(48, 64, 0);

		final Rail marker = Rail.newRail(loopEnd, Angle.E, turnStart, Angle.W, shape, 0, styles, 80, 80, false, false, true, false, true, train);
		marker.setRouteMarker(true);
		final Rail turnBack = Rail.newTurnBackRail(turnStart, Angle.E, turnEnd, Angle.W, shape, 0, styles, train);
		simulator.rails.addAll(Arrays.asList(
				Rail.newSidingRail(yardStart, Angle.E, yardEnd, Angle.W, shape, 0, styles, train),
				Rail.newPlatformRail(yardEnd, Angle.E, loopStart, Angle.W, shape, 0, styles, train),
				Rail.newPlatformRail(loopStart, Angle.E, loopEnd, Angle.W, shape, 0, styles, train), marker, turnBack));
		final Siding siding = new Siding(yardStart, yardEnd, 16, train, simulator);
		simulator.sidings.add(siding);
		final Platform loopPlatform = new Platform(loopStart, loopEnd, train, simulator);
		final Platform finalPlatform = new Platform(yardEnd, loopStart, train, simulator);
		simulator.platforms.add(loopPlatform);
		simulator.platforms.add(finalPlatform);

		final Route loop = new Route(train, simulator);
		loop.getRoutePlatforms().add(new RoutePlatformData(loopPlatform.getId()));
		final RoutePlatformData returnStop = new RoutePlatformData(loopPlatform.getId());
		returnStop.getRouteMarkerIds().add(marker.getHexId());
		loop.getRoutePlatforms().add(returnStop);
		final Route onward = new Route(train, simulator);
		onward.getRoutePlatforms().add(new RoutePlatformData(loopPlatform.getId()));
		onward.getRoutePlatforms().add(new RoutePlatformData(finalPlatform.getId()));
		simulator.routes.add(loop);
		simulator.routes.add(onward);

		final Depot depot = new Depot(train, simulator);
		depot.setCorners(yardStart, yardEnd);
		depot.getRouteIds().add(loop.getId());
		depot.getRouteIds().add(onward.getId());
		depot.setUseRealTime(true);
		depot.getRealTimeDepartures().add(14400000L);
		simulator.depots.add(depot);
		simulator.sync();

		Depot.generateDepots(simulator, ObjectArrayList.of(depot));
		for (int i = 0; i < 100 && depot.getLastGeneratedStatus() == Depot.GeneratedStatus.NONE; i++) {
			depot.tick();
			siding.tick();
		}
		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, depot.getLastGeneratedStatus());
		assertEquals(2, depot.getPath().stream().filter(section -> section.getRail() == marker).count());
		assertTrue(depot.getPath().stream().filter(section -> section.getRail() == marker).allMatch(section -> section.getDwellTime() == 0 && section.getSavedRailBaseId() == 0));
		assertTrue(depot.getPath().stream().anyMatch(section -> section.getRail() == turnBack && section.getDwellTime() > 0));

		final ObjectArrayList<ArrivalResponse> arrivals = new ObjectArrayList<>();
		siding.getArrivals(86400000L, loopPlatform, 2, arrivals);
		assertEquals(2, arrivals.size());
		assertEquals(loop.getId(), arrivals.get(0).getRouteId());
		assertEquals(onward.getId(), arrivals.get(1).getRouteId());
		assertTrue(arrivals.get(1).getArrival() > arrivals.get(0).getDeparture());
	}
}
