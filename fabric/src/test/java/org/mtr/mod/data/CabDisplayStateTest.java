package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mod.resource.DisplayType;

import static org.junit.jupiter.api.Assertions.*;

class CabDisplayStateTest {

	private final CabDisplayState clock = new CabDisplayState();
	private final VehicleExtraData outward = snapshot(12, "East Pakenham", "Via Metro Tunnel");

	@Test
	void bothCabsKeepOnePhaseAcrossSnapshotReplacement() {
		frame(0, "East Pakenham", 255);
		frame(4900, "East Pakenham", 255);
		frame(5425, "East Pakenham", 128);
		frame(6100, "", 0);
		frame(7575, "Via Metro Tunnel", 128);
		frame(8000, "Via Metro Tunnel", 255);
		final CabDisplayState.Frame rear = clock.sample(snapshot(12, "East Pakenham", "Via Metro Tunnel"), true, "", 8000);
		assertEquals("Via Metro Tunnel", rear.text);
		assertEquals(255, rear.alpha);
		frame(13425, "Via Metro Tunnel", 128);
		frame(14100, "", 0);
		frame(15575, "East Pakenham", 128);
		frame(16000, "East Pakenham", 255);
		frame(1600000, "East Pakenham", 255);
	}

	@Test
	void fadingDimsOpaqueLedPixelsWithoutSeeingThroughTheCab() {
		final int amber = 0xFFDE85;
		final int full = clock.sample(outward, true, "", 0).ledColor(amber);
		assertEquals(0xFFFFDE85, full);
		int previous = full;
		for (int millis = 5000; millis <= 5850; millis++) {
			final int current = clock.sample(outward, true, "", millis).ledColor(amber);
			assertEquals(255, current >>> 24);
			for (int shift = 0; shift < 24; shift += 8) {
				assertTrue(((current >> shift) & 255) <= ((previous >> shift) & 255));
			}
			assertEquals(current, clock.sample(outward, true, "", 13000 - millis).ledColor(amber));
			previous = current;
		}
		assertEquals(0xFF171B22, previous);
	}

	@Test
	void sidesOnlyUseTheCurrentTerminusEvenWhenTheCabIsDarkOrShowingVia() {
		frame(0, "East Pakenham", 255);
		frame(6000, "", 0);
		assertEquals("East Pakenham", CabDisplayState.steadyDestination(outward, true, ""));
		frame(9050, "Via Metro Tunnel", 255);
		assertEquals("East Pakenham", CabDisplayState.steadyDestination(outward, true, ""));
		final VehicleExtraData next = snapshot(13, "Sunbury", "Via Town Hall");
		assertEquals("Sunbury", CabDisplayState.steadyDestination(next, true, ""));
		assertEquals("Sunbury", clock.sample(next, true, "", 9100).text);
		assertEquals("Welcome to Metro", CabDisplayState.steadyDestination(next, false, "Welcome to Metro"));
		assertEquals("Not in service", CabDisplayState.steadyDestination(snapshot(0, "Stale", ""), true, ""));
	}

	@Test
	void theClockRunsWhenNeitherEndIsInViewAndResetsOnALiveEdit() {
		clock.update(outward, true, 0);
		clock.update(outward, true, 7100);
		frame(8400, "Via Metro Tunnel", 255);
		clock.update(snapshot(12, "East Pakenham", "Via Town Hall"), true, 8500);
		assertEquals("East Pakenham", clock.sample(snapshot(12, "East Pakenham", "Via Town Hall"), true, "", 8800).text);
		clock.update(outward, false, 9200);
		frame(9300, "East Pakenham", 255);
	}

	@Test
	void changeOfServiceAlwaysStartsAtTheNewTerminus() {
		frame(0, "East Pakenham", 255);
		frame(9100, "Via Metro Tunnel", 255);
		assertEquals("Sunbury", clock.sample(snapshot(13, "Sunbury", "Via Town Hall"), true, "", 9101).text);
		assertEquals("Via Town Hall", clock.sample(snapshot(13, "Sunbury", "Via Town Hall"), true, "", 18100).text);
		assertEquals("Sunbury", clock.sample(snapshot(14, "Sunbury", "Via Town Hall"), true, "", 18110).text);
		assertEquals("Not in service", clock.sample(outward, false, "", 18800).text);
		frame(18801, "East Pakenham", 255);
	}

	@Test
	void absentOrDuplicateMessagesNeverMakeTheDisplayBlink() {
		for (String message : new String[]{"", "   ", "East Pakenham"}) {
			final VehicleExtraData data = snapshot(5, "East Pakenham", message);
			for (int time = 0; time < 19000; time += 25) {
				final CabDisplayState.Frame page = clock.sample(data, true, "", time);
				assertEquals("East Pakenham", page.text);
				assertEquals(255, page.alpha);
			}
		}
	}

	@Test
	void missingLegOrStationCannotShowAnAdjacentRouteOrOrphanedVia() {
		for (VehicleExtraData snapshot : new VehicleExtraData[]{snapshot(0, "Stale", "Via Town Hall"), snapshot(1, "  ", "Via Town Hall")}) {
			assertEquals("Out of service", clock.sample(snapshot, true, "Out of service", 0).text);
			assertEquals("Not in service", clock.sample(snapshot, true, "", 9800).text);
		}
	}

	@Test
	void olderServersStayStaticAndNonOptedInDisplaysRetainOverrides() {
		final JsonObject old = new JsonObject();
		old.addProperty("thisRouteId", 99);
		old.addProperty("thisRouteDestination", "Warrnambool");
		final VehicleExtraData legacy = new VehicleExtraData(new JsonReader(old));
		assertEquals("Warrnambool", clock.sample(legacy, true, "", 0).text);
		assertEquals("Warrnambool", clock.sample(legacy, true, "", 9200).text);
		assertEquals("Custom destination", DisplayType.getCurrentRouteDestination(outward, true, ""));
	}

	private void frame(long millis, String text, int alpha) {
		final CabDisplayState.Frame page = clock.sample(outward, true, "", millis);
		assertEquals(text, page.text);
		assertEquals(alpha, page.alpha);
	}

	private static VehicleExtraData snapshot(long id, String terminus, String message) {
		final JsonObject json = new JsonObject();
		json.addProperty("cabRouteId", id);
		json.addProperty("cabTerminus", terminus);
		json.addProperty("cabSecondaryText", message);
		json.addProperty("thisRouteId", 99);
		json.addProperty("thisRouteDestination", "Custom destination");
		json.addProperty("previousRouteDestination", "Watergardens");
		json.addProperty("nextRouteDestination", "Cranbourne");
		return new VehicleExtraData(new JsonReader(json));
	}
}
