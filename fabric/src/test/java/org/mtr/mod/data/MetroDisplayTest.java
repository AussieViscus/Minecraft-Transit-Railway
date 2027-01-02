package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.SimplifiedRoutePlatform;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mod.client.MetroDisplayTexture;
import org.mtr.mod.data.MetroDisplay.Layout;
import org.mtr.mod.data.MetroDisplay.Page;
import org.mtr.mod.data.MetroDisplay.Stock;

import java.awt.Font;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MetroDisplayTest {

	private static final Font FONT = new Font(Font.SANS_SERIF, Font.PLAIN, 12);

	@Test
	void onlyExplicitlyTaggedDisplaysUseSuburbanSigns() {
		assertNull(Stock.fromOptions(Collections.emptyList()));
		assertNull(Stock.fromOptions(Arrays.asList("ALTERNATE_ROUTE_TEXT", "ROUTE_TERMINUS", "SCROLL_NORMAL")));
		for (final Stock stock : Stock.values()) {
			assertEquals(stock, Stock.fromOptions(Collections.singletonList(stock.option.toString())));
		}
	}

	@Test
	void destinationAndViaAreClippedWithoutBlankFramesEvenWhenOneIsVeryShort() {
		for (final Stock stock : Stock.values()) {
			for (final String destination : Arrays.asList("A", "Werribee", "Flinders Street", "A long destination via a junction")) {
				for (final String via : Arrays.asList("B", "Via City Loop", "Express Richmond to Camberwell")) {
					final Page a = Page.sign(stock, true, destination);
					final Page b = Page.sign(stock, true, via);
					final boolean[] visible = new boolean[b.width];
					final boolean[] overlap = {false};
					for (int millis = 0; millis < 30000; millis += 17) {
						final int[] end = {0};
						final int time = millis;
						MetroDisplay.scroll(a, b, time, (page, left, source, width) -> {
							assertTrue(source >= 0 && source + width <= page.width);
							assertTrue(left >= end[0] && left + width <= a.window && width > 0);
							if (end[0] > 0) {
								overlap[0] = true;
							}
							if (page == b) {
								assertTrue(time > 1000);
								Arrays.fill(visible, source, source + width, true);
							}
							end[0] = left + width;
						});
						assertTrue(end[0] > 0);
					}
					for (final boolean column : visible) {
						assertTrue(column);
					}
					assertTrue(overlap[0]);
				}
			}
		}
	}

	@Test
	void flindersStreetFitsTheMixedCaseBoards() {
		for (final Stock stock : Arrays.asList(Stock.COMENG, Stock.SIEMENS)) {
			final Page page = Page.sign(stock, true, "Flinders Street");
			for (final long t : new long[]{0, 1500, 4300, 18000}) {
				final List<Integer> result = new ArrayList<>();
				MetroDisplay.scroll(page, null, t, (p, left, source, width) -> Collections.addAll(result, left, source, width));
				assertEquals(Arrays.asList((page.window - page.width) / 2, 0, page.width), result);
			}
		}
	}

	@Test
	void longXtrapolisDestinationClearsBeforeTheNextPass() {
		final Page page = Page.sign(Stock.XTRAPOLIS, true, "Flinders Street");
		assertEquals(89, page.width);
		for (final int[] sample : new int[][]{
				{0, 0, 0, 64}, {1000, 0, 32, 57}, {2000, 0, 64, 25},
				{2900}, {3200, 61, 0, 3}, {4000, 35, 0, 29}, {5100, 0, 0, 64}
		}) {
			final List<Integer> result = new ArrayList<>();
			MetroDisplay.scroll(page, null, sample[0], (p, left, source, width) -> {
				assertSame(page, p);
				Collections.addAll(result, left, source, width);
			});
			assertArrayEquals(Arrays.copyOfRange(sample, 1, sample.length), result.stream().mapToInt(Integer::intValue).toArray());
		}
	}

	@Test
	void cabsStayTogetherAcrossSnapshotsAndRestartOnRouteOrTextChange() {
		for (final Stock stock : Stock.values()) {
			final CabDisplayState clock = new CabDisplayState();
			final MetroDisplay display = new MetroDisplay(stock);
			final VehicleExtraData trip = data(24, "Werribee", "Via Altona", 3, 4);
			update(display, clock, trip, true, false, null, 0);
			final String primary = first(display, true, 0).text;
			assertTrue("Werribee".equalsIgnoreCase(primary));
			boolean sawVia = false;
			for (int t = 0; t <= 12500; t += 250) {
				final List<String> front = slices(display, t);
				update(display, clock, data(24, "Werribee", "Via Altona", 3, 4), true, false, null, t);
				assertEquals(front, slices(display, t));
				if (first(display, true, t).text.equalsIgnoreCase("Via Altona")) {
					sawVia = true;
				}
			}
			assertTrue(sawVia);
			update(display, clock, data(30, "Sunbury", "Via Loop", 4, 5), true, false, null, 12530);
			assertTrue(first(display, true, 12530).text.equalsIgnoreCase("Sunbury"));
			update(display, clock, data(30, "Sunbury", "Via Town Hall", 4, 5), true, false, null, 18500);
			assertTrue(first(display, true, 18500).text.equalsIgnoreCase("Sunbury"));
			update(display, clock, trip, false, false, null, 18700);
			assertTrue(first(display, true, 23000).text.equalsIgnoreCase(stock == Stock.XTRAPOLIS_200 ? "Not In Service" : "Metro"));
			assertTrue(first(display, false, 23000).text.equalsIgnoreCase("Welcome to Metro"));
		}
	}

	@Test
	void noRollingForEmptyOrDuplicateSecondaryAndShortDestination() {
		for (final Stock stock : Stock.values()) {
			for (final String via : Arrays.asList("", "  ", "  Werribee ", "WERRIBEE")) {
				final MetroDisplay display = new MetroDisplay(stock);
				update(display, new CabDisplayState(), data(5, "Werribee", via, 3, 4), true, false, null, 0);
				final List<String> initial = slices(display, 0);
				assertEquals(1, initial.size());
				for (int t = 0; t < 30000; t += 70) {
					assertEquals(initial, slices(display, t));
				}
			}
		}
	}

	@Test
	void interiorUsesRoutePlatformsAndUpdatesOnDoorEventsWithoutResettingCab() {
		final SimplifiedRoute route = new SimplifiedRoute(new JsonReader(new JsonObject()));
		for (int i = 1; i < 16; i++) {
			route.getPlatforms().add(new SimplifiedRoutePlatform(i, i, "", "Stop " + i));
		}
		final VehicleExtraData trip = data(24, "Stop 15", "Via Town Hall", 3, 4);
		for (final Stock stock : Stock.values()) {
			final MetroDisplay display = new MetroDisplay(stock);
			final CabDisplayState clock = new CabDisplayState();
			update(display, clock, trip, true, false, route, 0);
			final Page next = first(display, false, 0);
			assertTrue(next.text.toLowerCase(java.util.Locale.ROOT).endsWith("stop 4"));
			if (stock != Stock.XTRAPOLIS) {
				final Page map = first(display, false, 8200);
				assertEquals(Layout.STOPS, map.layout);
				assertEquals(stock == Stock.SIEMENS ? 4 : 7, map.stops.size());
				assertEquals("Stop 4", map.stops.get(0));
				assertEquals("Stop 5", map.stops.get(1));
				assertEquals(Layout.TO, first(display, false, 15600).layout);
				checkTexture(map);
			}
			final List<String> before = slices(display, 8150);
			update(display, clock, trip, true, true, route, 8150);
			assertEquals(before, slices(display, 8150));
			final Page now = first(display, false, 8150);
			assertTrue(now.text.toLowerCase(java.util.Locale.ROOT).endsWith("stop 3"));
			checkTexture(next);
			checkTexture(now);
		}
	}

	@Test
	void physicalDwellWinsAcrossPathBoundariesAndRouteRefreshDoesNotResetTheStrip() {
		for (final Stock stock : Stock.values()) {
			final VehicleExtraData trip = data(7, "Frankston", "Via Loop", 3, 4);
			final MetroDisplay display = new MetroDisplay(stock);
			final SimplifiedRoute route = new SimplifiedRoute(new JsonReader(new JsonObject()));
			for (int i = 2; i < 10; ++i) {
				route.getPlatforms().add(new SimplifiedRoutePlatform(i, i, "", "Stop " + i));
			}
			display.update(trip, true, false, 4, route, 0, 0);
			assertTrue(first(display, false, 0).text.toLowerCase(java.util.Locale.ROOT).endsWith("stop 4"));
			if (stock != Stock.XTRAPOLIS) {
				assertEquals(Layout.NOW, first(display, false, 0).layout);
				final SimplifiedRoute refresh = new SimplifiedRoute(new JsonReader(new JsonObject()));
				refresh.getPlatforms().addAll(route.getPlatforms());
				display.update(data(7, "Frankston", "Via Loop", 4, 5), true, true, 4, refresh, 8200, 8200);
				final Page strip = first(display, false, 8200);
				assertEquals(Layout.STOPS, strip.layout);
				assertEquals("Stop 4", strip.stops.get(0));
				assertEquals("Stop 5", strip.stops.get(1));
				assertTrue(strip.atStation);
			}
			final JsonObject moved = new JsonObject();
			moved.addProperty("cabRouteId", 7);
			moved.addProperty("cabTerminus", "Frankston");
			moved.addProperty("cabSecondaryText", "Via Loop");
			moved.addProperty("previousPlatformId", 2);
			moved.addProperty("previousStationName", "Stop 2");
			moved.addProperty("nextRouteId", 12);
			trip.updateData(new JsonReader(moved));
			display.update(trip, true, true, 2, route, 9500, 9500);
			assertTrue(first(display, false, 9500).text.toLowerCase(java.util.Locale.ROOT).endsWith("stop 2"));
			// The following service should not leak into the current leg.
			display.update(trip, true, false, 0, route, 9700, 9700);
			assertTrue(first(display, false, 9700).text.toLowerCase(java.util.Locale.ROOT).startsWith("frankston"));
		}
	}

	@Test
	void repeatedPlatformsAndNoRouteMapData() {
		final SimplifiedRoute route = new SimplifiedRoute(new JsonReader(new JsonObject()));
		for (final long id : new long[]{1, 2, 3, 2, 4, 7}) {
			route.getPlatforms().add(new SimplifiedRoutePlatform(id, id, "", "S" + id));
		}
		assertEquals(Arrays.asList("S2", "S4", "S7"), MetroDisplay.stops(route, 2, 4, 3, "S2", "", 8));
		assertEquals(Arrays.asList("S2", "S3", "S2", "S4"), MetroDisplay.stops(route, 2, 0, 1, "S2", "", 4));
		assertEquals(Arrays.asList("S2", "S4"), MetroDisplay.stops(null, 2, 4, 3, "S2", "S4", 8));
		assertEquals(Collections.singletonList("S7"), MetroDisplay.stops(route, 7, 0, 4, "S7", "", 8));
	}

	@Test
	void longAndMultilingualSignsStayWithinTheTextureLimit() {
		for (final Stock stock : Stock.values()) {
			for (final String text : Arrays.asList("EAST PAKENHAM", "Via Altona", "Via A & B / 123", "Départ 東京", String.join("", Collections.nCopies(256, "M")))) {
				checkTexture(Page.sign(stock, true, text));
			}
		}
	}

	private static void checkTexture(Page page) {
		final BufferedImage image = MetroDisplayTexture.paint(page, FONT, FONT);
		assertTrue(image.getWidth() <= 2048 && image.getHeight() <= 2048);
		int bright = 0;
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				final int pixel = image.getRGB(x, y);
				assertEquals(255, pixel >>> 24);
				if ((pixel >> 8 & 255) > 120) {
					bright++;
				}
			}
		}
		assertTrue(bright > 30);
	}

	private static void update(MetroDisplay display, CabDisplayState clock, VehicleExtraData data, boolean onRoute, boolean doors, SimplifiedRoute route, long now) {
		display.update(data, onRoute, doors, 0, route, now, clock.elapsedMillis(data, onRoute, now));
	}

	private static Page first(MetroDisplay display, boolean exterior, long millis) {
		final List<Page> pages = new ArrayList<>();
		display.render(exterior, millis, (page, x, offset, width) -> pages.add(page));
		return pages.get(0);
	}

	private static List<String> slices(MetroDisplay display, long millis) {
		final List<String> list = new ArrayList<>();
		display.render(true, millis, (page, x, offset, width) -> list.add(page.key + "/" + x + "/" + offset + "/" + width));
		return list;
	}

	private static VehicleExtraData data(long id, String terminus, String via, int at, int next) {
		final JsonObject json = new JsonObject();
		json.addProperty("cabRouteId", id);
		json.addProperty("cabTerminus", terminus);
		json.addProperty("cabSecondaryText", via);
		json.addProperty("thisRouteId", id);
		json.addProperty("thisRouteDestination", "Override");
		json.addProperty("thisRouteColor", 0xF9DD51);
		json.addProperty("thisStationName", "Stop " + at);
		json.addProperty("thisPlatformId", at);
		json.addProperty("nextStationName", "Stop " + next);
		json.addProperty("nextPlatformId", next);
		return new VehicleExtraData(new JsonReader(json));
	}
}
