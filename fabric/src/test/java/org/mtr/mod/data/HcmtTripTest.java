package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.*;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.client.HcmtTripTexture;

import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class HcmtTripTest {

	private static final Position A = new Position(10, 0, 0);
	private static final Position B = new Position(90, 0, 0);
	private static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);

	private static SimplifiedRoute route(int... platforms) {
		final SimplifiedRoute route = new SimplifiedRoute(new JsonReader(new JsonObject()));
		for (int platform : platforms) route.getPlatforms().add(new SimplifiedRoutePlatform(platform, platform, "", "Stop " + platform));
		return route;
	}

	private static VehicleExtraData train(long service, int current, int next, String terminus, long savedId, int dwell) {
		final JsonObject json = new JsonObject();
		json.addProperty("cabRouteId", service);
		json.addProperty("thisRouteId", service);
		json.addProperty("cabTerminus", terminus);
		json.addProperty("cabSecondaryText", "Via Town Hall");
		json.addProperty("thisPlatformId", current);
		json.addProperty("thisStationName", "Stop " + current);
		json.addProperty("nextPlatformId", next);
		json.addProperty("nextStationName", "Stop " + next);
		final JsonObject section = new JsonObject();
		section.addProperty("startDistance", 10);
		section.addProperty("endDistance", 90);
		section.addProperty("dwellTime", dwell);
		section.addProperty("savedRailBaseId", savedId);
		final JsonObject a = new JsonObject();
		a.addProperty("x", 10);
		section.add("startPosition", a);
		final JsonObject b = new JsonObject();
		b.addProperty("x", 90);
		section.add("endPosition", b);
		final JsonArray path = new JsonArray();
		path.add(section);
		json.add("path", path);
		return new VehicleExtraData(new JsonReader(json));
	}

	private static Data network(boolean platform, boolean parallel) {
		final Data data = new ClientData();
		final Position a = parallel ? new Position(10, 0, 6) : A;
		final Position b = parallel ? new Position(90, 0, 6) : B;
		final Rail rail = Rail.newRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, platform, false, !platform, false, true, TransportMode.TRAIN);
		data.positionsToRail.computeIfAbsent(a, key -> new Object2ObjectOpenHashMap<>()).put(b, rail);
		data.positionsToRail.computeIfAbsent(b, key -> new Object2ObjectOpenHashMap<>()).put(a, rail);
		final Platform stop = new Platform(b, a, TransportMode.TRAIN, data);
		stop.area = new Station(data);
		stop.area.setName("Hawksburn");
		data.platforms.add(stop);
		return data;
	}

	@Test
	void routeBandOnlyChangesOnTheXTrapolis200AndKeepsItsOwnCacheKey() {
		final VehicleExtraData data = train(41, 2, 3, "Craigieburn", 0, 0);
		final HcmtTrip hcmt = new HcmtTrip();
		final HcmtTrip xt2 = new HcmtTrip(true);
		hcmt.update(data, true, false, 0, null, 0, 0);
		xt2.update(data, true, false, 0, null, 0, 0);
		final HcmtTrip.Page original = hcmt.normalPage(false, false, 0, 10000);
		final HcmtTrip.Page yellow = xt2.normalPage(false, false, 0, 10000);
		assertEquals(0x70D8FF, original.colour);
		assertEquals(0xFFCF39, yellow.colour);
		assertNotEquals(original.key, yellow.key);
		final JsonObject json = new JsonObject();
		json.addProperty("color", 0x14794C);
		final SimplifiedRoute line = new SimplifiedRoute(new JsonReader(json));
		xt2.update(data, true, false, 0, line, 10000, 10000);
		final HcmtTrip.Page green = xt2.normalPage(false, false, 0, 10000);
		assertNotEquals(yellow.key, green.key);
		assertEquals(0x14794C, green.colour);
		assertEquals(0x14794C, xt2.normalPage(true, false, 0, 10000).colour);
		assertEquals(0xFF14794C, HcmtTripTexture.paint(green, FONT, FONT).getRGB(510, 50));
		assertEquals(0xFF70D8FF, HcmtTripTexture.paint(original, FONT, FONT).getRGB(510, 50));
	}

	@Test
	void requiresHeadOnTheExactPlatformRailAndNoScheduledStop() {
		final HcmtTrip trip = new HcmtTrip();
		final Data actual = network(true, false);
		final VehicleExtraData train = train(42, 1, 5, "Stop 7", 0, 0);
		trip.update(train, true, false, 0, route(1, 5, 7), 0, 0);
		final HcmtTrip.Page initial = trip.page(true, false, 0, 0);
		assertEquals(Arrays.asList("Stop 1", "Stop 5", "Stop 7"), initial.names);
		assertEquals("", initial.passing);
		trip.checkExpress(train, 30, network(true, true), 1);
		assertSame(initial, trip.page(true, false, 0, 1));
		trip.checkExpress(train, 30, network(false, false), 2);
		assertSame(initial, trip.page(true, false, 0, 2));
		trip.checkExpress(train, 9, actual, 3);
		assertSame(initial, trip.page(true, false, 0, 3));
		trip.checkExpress(train, 30, actual, 4);
		final HcmtTrip.Page express = trip.page(true, false, 0, 4);
		assertEquals("Hawksburn", express.passing);
		assertEquals("Stop 5", express.names.get(express.active));
		assertEquals("Hawksburn", trip.page(false, false, 0, 4).passing);
		paint(express);
		trip.checkExpress(train, 90, actual, 5);
		assertEquals(initial.key, trip.page(true, false, 0, 5).key);
		int tick = 6;
		for (VehicleExtraData scheduled : Arrays.asList(train(42, 1, 5, "Stop 7", 5, 5000), train(42, 1, 5, "Stop 7", 0, 1), train(42, 1, 5, "Stop 7", 5, 0))) {
			trip.checkExpress(scheduled, 30, actual, tick++);
			assertEquals("", trip.page(true, false, 0, 100).passing);
		}
	}

	@Test
	void expressArtworkIsPreparedOffScreenAndReusedOnlyOnTheActualPlatform() {
		final Data actual = network(true, false);
		final HcmtTrip trip = new HcmtTrip();
		final JsonObject data = Utilities.getJsonObjectFromData(train(42, 1, 5, "Stop 7", 0, 0));
		final JsonArray path = new JsonArray();
		final JsonObject approach = new JsonObject();
		approach.addProperty("startDistance", 0);
		approach.addProperty("endDistance", 10);
		approach.add("startPosition", Utilities.getJsonObjectFromData(new Position(0, 0, 0)));
		approach.add("endPosition", Utilities.getJsonObjectFromData(A));
		path.add(approach);
		path.add(data.getAsJsonArray("path").get(0));
		data.add("path", path);
		final VehicleExtraData train = new VehicleExtraData(new JsonReader(data));
		trip.update(train, true, false, 0, route(1, 5, 7), 0, 0);
		trip.checkExpress(train, 8, network(true, true), 1);
		assertNull(trip.upcomingExpress(true, false));
		trip.checkExpress(train, 9.99, actual, 2);
		final HcmtTrip.Page normal = trip.page(true, false, 0, 2);
		final HcmtTrip.Page prepared = trip.upcomingExpress(true, false);
		final HcmtTrip.Page ceiling = trip.upcomingExpress(false, true);
		assertNotNull(prepared);
		assertNotNull(ceiling);
		assertEquals("Hawksburn", prepared.passing);
		assertEquals("", normal.passing);
		assertEquals("", trip.page(false, true, 0, 2).passing);
		trip.checkExpress(train, 10, actual, 3);
		assertNull(trip.upcomingExpress(true, false));
		assertSame(prepared, trip.page(true, false, 0, 3));
		assertSame(ceiling, trip.page(false, false, 0, 3));
		assertSame(normal, trip.normalPage(true, false, 0, 3));
		assertEquals(HcmtTrip.Layout.SERVICE, trip.normalPage(false, false, 0, 10000).layout);
		assertSame(ceiling, trip.page(false, true, 0, 10000));
		trip.checkExpress(train, 90, actual, 10001);
		assertNull(trip.upcomingExpress(true, false));
		assertSame(normal, trip.page(true, false, 0, 10001));
		trip.checkExpress(train, 9.99, actual, 10002);
		assertNotNull(trip.upcomingExpress(true, false));
		trip.checkExpress(train, 10, network(false, false), 10003);
		assertSame(normal, trip.page(true, false, 0, 10003));
		assertNull(trip.upcomingExpress(true, false));
	}

	@Test
	void stationProgressAndDoorArrowsFlipIndependentlyAcrossACar() {
		final HcmtTrip trip = new HcmtTrip();
		final VehicleExtraData train = train(42, 5, 8, "Stop 11", 8, 1000);
		final SimplifiedRoute route = route(1, 3, 8, 5, 8, 10, 11);
		trip.update(train, true, false, 0, route, 0, 0);
		final HcmtTrip.Page page = trip.page(true, true, 0, 0);
		assertEquals(Arrays.asList("Stop 5", "Stop 8", "Stop 10", "Stop 11"), page.names);
		assertEquals(1, page.active);
		assertTrue(page.rightToLeft);
		assertFalse(page.continues);
		assertNotEquals(page.key, trip.page(true, false, 0, 0).key);
		assertEquals(HcmtTrip.Layout.STATION, trip.page(false, false, 1, 300).layout);
		assertEquals(0, trip.page(false, false, 1, 300).doors);
		assertEquals(HcmtTrip.Layout.SERVICE, trip.page(false, false, 0, 10000).layout);
		trip.update(train, true, true, 8, route, 10000, 10000);
		assertTrue(trip.page(true, true, 0, 10000).stopped);
		assertEquals(2, trip.page(false, true, 1, 10000).doors);
		assertEquals(1, trip.page(false, false, 1, 10000).doors);
		for (int i = 0; i < 4; i++) paint(trip.page(false, false, i, 10000));
		trip.update(train, false, false, 0, null, 11000, 0);
		assertTrue(trip.page(true, true, 0, 11000).names.isEmpty());
		assertEquals("", trip.page(true, false, 0, 11000).destination);
	}

	@Test
	void handlesLateMapsAndChangesOfServiceWithoutInventingStops() {
		final HcmtTrip trip = new HcmtTrip();
		final VehicleExtraData first = train(8, 1, 2, "Stop 12", 0, 0);
		trip.update(first, true, false, 0, null, 0, 0);
		assertEquals(Arrays.asList("Stop 2"), trip.page(true, false, 0, 0).names);
		trip.update(first, true, false, 0, route(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), 10, 10);
		final HcmtTrip.Page full = trip.page(true, false, 0, 10);
		assertEquals(8, full.names.size());
		assertTrue(full.continues);
		paint(full);
		trip.update(train(9, 12, 20, "Stop 20", 0, 0), true, false, 0, route(12, 20), 20, 0);
		final HcmtTrip.Page next = trip.page(true, false, 0, 20);
		assertEquals("Stop 20", next.destination);
		assertEquals(Arrays.asList("Stop 12", "Stop 20"), next.names);
		assertFalse(next.continues);
		assertEquals("Via Town Hall", next.secondary);
	}

	@Test
	void announcementsCannotCreateAnExpressPatternAndStopStationsAreExcluded() {
		final HcmtTrip trip = new HcmtTrip();
		final Data data = network(true, false);
		final VehicleExtraData train = train(7, 1, 2, "Stop 5", 0, 0);
		final SimplifiedRoute service = route(1, 2, 5);
		final JsonObject changes = new JsonObject();
		changes.addProperty("cabRouteId", 7);
		changes.addProperty("cabTerminus", "Stop 5");
		changes.addProperty("cabSecondaryText", "EXPRESS through Hawksburn");
		train.updateData(new JsonReader(changes));
		trip.update(train, true, false, 0, service, 10, 10);
		assertEquals("", trip.page(true, false, 0, 10).secondary);
		assertEquals("", trip.page(false, false, 0, 10010).passing);
		assertEquals("EXPRESS through Hawksburn", train.getCabSecondaryText());
		changes.addProperty("cabSecondaryText", "Via Expressway");
		changes.addProperty("nextStationId", data.platforms.iterator().next().area.getId());
		train.updateData(new JsonReader(changes));
		trip.update(train, true, false, 0, service, 20, 20);
		trip.checkExpress(train, 45, data, 20);
		assertEquals("", trip.page(false, false, 0, 20).passing);
		assertEquals("Via Expressway", trip.page(true, false, 0, 20).secondary);
		changes.addProperty("nextStationId", 0);
		changes.addProperty("thisStationId", data.platforms.iterator().next().area.getId());
		train.updateData(new JsonReader(changes));
		trip.checkExpress(train, 60, data, 30);
		assertEquals("", trip.page(true, false, 0, 30).passing);
		changes.addProperty("thisStationId", 0);
		train.updateData(new JsonReader(changes));
		trip.checkExpress(train, 60, data, 40);
		assertEquals("Hawksburn", trip.page(true, false, 0, 40).passing);
		trip.update(train, true, true, 0, service, 50, 50);
		trip.checkExpress(train, 60, data, 50);
		assertEquals("", trip.page(true, false, 0, 50).passing);
		trip.update(train, false, false, 0, null, 60, 60);
		trip.checkExpress(train, 60, data, 60);
		assertEquals("", trip.page(true, false, 0, 60).passing);
	}

	private static void paint(HcmtTrip.Page page) {
		final BufferedImage image = HcmtTripTexture.paint(page, FONT, FONT);
		assertEquals(page.layout == HcmtTrip.Layout.MAP ? 1820 : 1020, image.getWidth());
		int cyan = 0;
		for (int y = 0; y < image.getHeight(); y += 4) {
			for (int x = 0; x < image.getWidth(); x += 4) {
				if ((image.getRGB(x, y) & 0xFFFFFF) == 0x70D8FF) cyan++;
			}
		}
		assertTrue(cyan > 80);
	}
}
