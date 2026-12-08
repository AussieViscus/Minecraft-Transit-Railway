package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.serializer.JsonReader;
import org.mtr.libraries.com.google.gson.JsonObject;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CurrentRouteDestinationTest {

	@Test
	void currentDestinationDoesNotBecomeTheNextStationOrAnotherRoute() {
		final VehicleExtraData data = journey();
		assertEquals("Warrnambool", text(data, true));
		final JsonObject atStation = new JsonObject();
		atStation.addProperty("thisStationName", "Geelong");
		atStation.addProperty("nextStationName", "South Geelong");
		atStation.addProperty("doorTarget", true);
		data.updateData(new JsonReader(atStation));
		assertEquals("Warrnambool", text(data, true));
	}

	@Test
	void leavingServiceDoesNotShowStaleRouteDestinations() {
		final VehicleExtraData data = journey();
		assertEquals("Not in service", text(data, false));
		final JsonObject betweenRoutes = new JsonObject();
		betweenRoutes.addProperty("thisRouteId", 0);
		data.updateData(new JsonReader(betweenRoutes));
		assertEquals("Not in service", text(data, true));
		assertEquals("Not in service", text(data, false));
	}

	@Test
	void aNewCurrentRouteReplacesTheTerminusImmediately() {
		final VehicleExtraData data = journey();
		final JsonObject returnTrip = new JsonObject();
		returnTrip.addProperty("thisRouteId", 303);
		returnTrip.addProperty("thisRouteDestination", "Southern Cross");
		data.updateData(new JsonReader(returnTrip));
		assertEquals("Southern Cross", text(data, true));
		assertEquals("Not in service", text(data, false));
	}

	@Test
	void missingDestinationUsesFallbackWithoutBorrowingAdjacentRouteNames() {
		final VehicleExtraData data = journey();
		for (String missing : new String[]{"", "   "}) {
			final JsonObject update = new JsonObject();
			update.addProperty("thisRouteDestination", missing);
			data.updateData(new JsonReader(update));
			assertEquals("Not in service", text(data, true));
			assertEquals("Not in service", DisplayType.getCurrentRouteDestination(data, true, ""));
			assertEquals("Out of service", DisplayType.getCurrentRouteDestination(data, true, "Out of service"));
		}
	}

	private static String text(VehicleExtraData data, boolean onRoute) {
		return DisplayType.getCurrentRouteDestination(data, onRoute, "Not in service");
	}

	private static VehicleExtraData journey() {
		final JsonObject json = new JsonObject();
		json.addProperty("thisRouteId", 202);
		json.addProperty("thisRouteDestination", "Warrnambool");
		json.addProperty("thisRouteName", "V/Line regional service");
		json.addProperty("thisRouteNumber", "VL");
		json.addProperty("nextStationName", "Geelong");
		json.addProperty("previousRouteId", 101);
		json.addProperty("previousRouteDestination", "Southern Cross");
		json.addProperty("nextRouteId", 303);
		json.addProperty("nextRouteDestination", "Geelong");
		return new VehicleExtraData(new JsonReader(json));
	}
}
