package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DrivingGuiRendererTest {

	@Test
	void trainDialUsesTheSidingMaximumAcrossTracksAndDrivingModes() {
		for (final int railLimit : new int[]{120, 50}) {
			assertEquals(115, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(115, railLimit, true, true), true));
			assertEquals(115, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(115, railLimit, true, false), true));
			assertEquals(115, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(115, railLimit, false, false), true));
		}
	}

	@Test
	void trainDialDistinguishesUnsetOneAndFractionalSidingLimits() {
		assertEquals(300, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(0, 50, true, false), true));
		assertEquals(1, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(1, 50, true, false), true));
		assertEquals(113.5, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(113.5, 120, false, false), true), 1E-10);
	}

	private static VehicleExtraData trainSnapshot(double sidingLimit, int railLimit, boolean manualAllowed, boolean currentlyManual) {
		final JsonObject rail = new JsonObject();
		rail.addProperty("endDistance", 1000);
		rail.addProperty("speedLimit", railLimit);
		final JsonArray path = new JsonArray();
		path.add(rail);
		final JsonObject snapshot = new JsonObject();
		snapshot.add("path", path);
		snapshot.addProperty("isManualAllowed", manualAllowed);
		snapshot.addProperty("isCurrentlyManual", currentlyManual);
		snapshot.addProperty("maxManualSpeed", Utilities.kilometersPerHourToMetersPerMillisecond(sidingLimit));
		return new VehicleExtraData(new JsonReader(snapshot));
	}
}
