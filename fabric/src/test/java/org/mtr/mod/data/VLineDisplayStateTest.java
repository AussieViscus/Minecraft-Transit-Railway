package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VLineDisplayStateTest {

	@Test
	void arrivalAndDepartureKeepTheStationStaticThroughDoorClosing() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		state.update(data, true, 0.02, 95);
		assertScrolling(state, "The next station is Geelong");
		state.update(data, true, 0, 100);
		assertStatic(state, "Geelong");
		setDoors(data, true);
		state.update(data, true, 0, 100);
		assertStatic(state, "Geelong");
		setDoors(data, false);
		arrivedAtGeelong(data);
		state.update(data, true, 0, 100);
		assertStatic(state, "Geelong");
		state.update(data, true, 0.0001, 100.01);
		assertScrolling(state, "The next station is South Geelong");
	}

	@Test
	void signalStopsDoNotUseTheCurrentOrApproachingStationName() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		state.update(data, true, 0, 60);
		assertScrolling(state, "The next station is Geelong");
		// A stationary train partway along a platform with closed doors is not
		// automatically a passenger stop either.
		state.update(data, true, 0, 90);
		assertScrolling(state, "The next station is Geelong");
		setDoors(data, true);
		state.update(data, true, 0, 60);
		assertScrolling(state, "The next station is Geelong");
	}

	@Test
	void aManualStopLatchesWhenDoorsOpenAndReleasesWhenMoving() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		setDoors(data, true);
		state.update(data, true, 0, 90);
		assertStatic(state, "Geelong");
		setDoors(data, false);
		state.update(data, true, 0, 90);
		assertStatic(state, "Geelong");
		state.update(data, true, 0.001, 90.1);
		assertScrolling(state, "The next station is Geelong");
		state.update(data, true, 0, 91);
		assertScrolling(state, "The next station is Geelong");
	}

	@Test
	void depotTurnbackAndUnscheduledRailsDoNotBecomeStationStops() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		setDoors(data, true);
		state.update(data, true, 0, 20); // Named, but this is the siding.
		assertScrolling(state, "The next station is Geelong");
		state.update(data, true, 0, 150); // Turnback rail has no named platform.
		assertScrolling(state, "The next station is Geelong");
		state.update(data, true, 0, 180); // Named platform, but not a scheduled stop.
		assertScrolling(state, "The next station is Geelong");
	}

	@Test
	void duplicatePlatformIdsOnLoopRoutesUseTheOccupiedOccurrence() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		state.update(data, true, 0, 300);
		assertStatic(state, "Geelong");
		state.update(data, true, 0, 250);
		assertScrolling(state, "The next station is Geelong");
	}

	@Test
	void reversingAndRouteChangesReplaceTheStationContext() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		state.update(data, true, 0, 100);
		assertStatic(state, "Geelong");
		final JsonObject reverse = new JsonObject();
		reverse.addProperty("previousPlatformId", 2);
		reverse.addProperty("previousStationName", "Geelong");
		reverse.addProperty("thisPlatformId", 3);
		reverse.addProperty("thisStationName", "South Geelong");
		reverse.addProperty("nextPlatformId", 1);
		reverse.addProperty("nextStationName", "Southern Cross");
		data.updateData(new JsonReader(reverse));
		state.update(data, true, 0, 100); // Snapshot fields advanced before departure.
		assertStatic(state, "Geelong");
		state.update(data, true, 0.001, 100.1);
		assertScrolling(state, "The next station is Southern Cross");
		state.update(data, false, 0, 100);
		assertStatic(state, "Not in service");
	}

	@Test
	void missingAndLongNamesNeverProduceAnEmptyAnnouncement() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		final JsonObject names = new JsonObject();
		names.addProperty("nextStationName", "");
		data.updateData(new JsonReader(names));
		state.update(data, true, 0.01, 60);
		assertStatic(state, "Not in service");
		assertEquals("V/Line", state.getText("V/Line"));
		state.update(data, true, 0, 100);
		assertStatic(state, "Not in service");
		final String longName = "A very long station name which must be fitted completely";
		names.addProperty("nextStationName", longName);
		data.updateData(new JsonReader(names));
		state.update(data, true, 0, 100);
		assertStatic(state, longName);
	}

	@Test
	void multipleBoardsReadTheSameStateWithoutAdvancingIt() {
		final VLineDisplayState state = new VLineDisplayState();
		final VehicleExtraData data = journey();
		state.update(data, true, 0.01, 60);
		for (int car = 0; car < 15; car++) {
			for (int screen = 0; screen < 4; screen++) {
				assertScrolling(state, "The next station is Geelong");
			}
		}
		state.update(data, true, 0, 100);
		for (int screen = 0; screen < 60; screen++) {
			assertStatic(state, "Geelong");
		}
	}

	private static VehicleExtraData journey() {
		final JsonArray path = new JsonArray();
		path.add(section(0, 20, 1, 10000));
		path.add(section(20, 80, 0, 0));
		path.add(section(80, 100, 2, 10000));
		path.add(section(100, 150, 99, 10000));
		path.add(section(150, 180, 2, 0));
		path.add(section(180, 280, 0, 0));
		path.add(section(280, 300, 2, 10000));
		final JsonObject json = new JsonObject();
		json.add("path", path);
		json.addProperty("sidingId", 1);
		json.addProperty("thisPlatformId", 1);
		json.addProperty("thisStationName", "Southern Cross");
		json.addProperty("nextPlatformId", 2);
		json.addProperty("nextStationName", "Geelong");
		json.addProperty("totalVehicleLength", 75);
		return new VehicleExtraData(new JsonReader(json));
	}

	private static JsonObject section(double start, double end, long platform, long dwell) {
		final JsonObject json = new JsonObject();
		json.addProperty("startDistance", start);
		json.addProperty("endDistance", end);
		json.addProperty("savedRailBaseId", platform);
		json.addProperty("dwellTime", dwell);
		return json;
	}

	private static void setDoors(VehicleExtraData data, boolean open) {
		final JsonObject json = new JsonObject();
		json.addProperty("doorTarget", open);
		data.updateData(new JsonReader(json));
	}

	private static void arrivedAtGeelong(VehicleExtraData data) {
		final JsonObject json = new JsonObject();
		json.addProperty("thisPlatformId", 2);
		json.addProperty("thisStationName", "Geelong");
		json.addProperty("nextPlatformId", 3);
		json.addProperty("nextStationName", "South Geelong");
		data.updateData(new JsonReader(json));
	}

	private static void assertStatic(VLineDisplayState state, String text) {
		assertFalse(state.shouldScroll());
		assertEquals(text, state.getText(""));
	}

	private static void assertScrolling(VLineDisplayState state, String text) {
		assertTrue(state.shouldScroll());
		assertEquals(text, state.getText(""));
	}
}
