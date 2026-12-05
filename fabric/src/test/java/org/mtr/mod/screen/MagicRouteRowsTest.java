package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.*;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MagicRouteRowsTest {

	private final ClientData data = new ClientData();
	private final Route route = new Route(TransportMode.TRAIN, data);
	private final Platform a = platform(0), b = platform(50);
	private final RouteEditorPoint departure = stop(a), intermediate = stop(b), arrival = stop(a);
	private final RouteEditorPoint m1 = new RouteEditorPoint("outbound", null), m2 = new RouteEditorPoint("inbound", null);
	private final List<RouteEditorPoint> points = Arrays.asList(departure, m1, intermediate, m2, arrival);
	private final DashboardListItem firstA = new DashboardListItem(a), stopB = new DashboardListItem(b), lastA = new DashboardListItem(a);

	@Test
	void repeatedPlatformAndPendingMarkerKeepTheirOwnRowIndices() {
		final RouteEditorPoint pending = new RouteEditorPoint("outbound", null);
		final MagicRouteRows.Layout layout = new MagicRouteRows.Layout(route, Arrays.asList(departure, m1, intermediate, m2, arrival, pending),
				Arrays.asList(firstA, stopB, lastA), new int[]{0, 1, 2}, new boolean[3]);
		assertEquals(Arrays.asList(firstA, m1, stopB, m2, lastA, pending), layout.rows);
		assertEquals(Arrays.asList(0, -1, 1, -1, 2, -1), layout.originalIndices);
		assertEquals(Arrays.asList(departure, m1, intermediate, m2, arrival, pending), layout.dragPoints);
	}

	@Test
	void expandingAFolderShowsItsMemberWithItsIncomingMarker() {
		final DashboardListItem folder = new DashboardListItem(100, "Branch", 0);
		final MagicRouteRows.Layout collapsed = new MagicRouteRows.Layout(route, points, Arrays.asList(folder, firstA, lastA),
				new int[]{-1, 0, 2}, new boolean[3]);
		assertEquals(Arrays.asList(folder, firstA, m2, lastA), collapsed.rows);
		final MagicRouteRows.Layout expanded = new MagicRouteRows.Layout(route, points, Arrays.asList(folder, stopB, firstA, lastA),
				new int[]{-1, 1, 0, 2}, new boolean[]{false, true, false, false});
		assertEquals(Arrays.asList(folder, m1, stopB, firstA, m2, lastA), expanded.rows);
		assertEquals(Arrays.asList(0, -1, 1, 2, -1, 3), expanded.originalIndices);
	}

	private Platform platform(int x) {
		return new Platform(new Position(x, 0, 0), new Position(x + 10, 0, 0), TransportMode.TRAIN, data);
	}

	private RouteEditorPoint stop(Platform platform) {
		final RoutePlatformData stop = new RoutePlatformData(platform.getId());
		stop.platform = platform;
		route.getRoutePlatforms().add(stop);
		return new RouteEditorPoint(stop);
	}
}
