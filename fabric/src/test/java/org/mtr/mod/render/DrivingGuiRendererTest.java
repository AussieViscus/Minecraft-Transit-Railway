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
		for (final boolean manualAllowed : new boolean[]{true, false}) {
			for (final int railLimit : new int[]{120, 50}) {
				final VehicleExtraData train = trainSnapshot(115, railLimit, manualAllowed);
				assertEquals(115, DrivingGuiRenderer.getSpeedometerMaximum(train, true));
				if (manualAllowed) {
					train.setIsCurrentlyManual(true);
					assertEquals(115, DrivingGuiRenderer.getSpeedometerMaximum(train, true));
				}
			}
		}
	}

	@Test
	void trainDialDistinguishesUnsetOneAndFractionalSidingLimits() {
		assertEquals(300, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(0, 50, true), true));
		assertEquals(1, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(1, 50, true), true));
		assertEquals(113.5, DrivingGuiRenderer.getSpeedometerMaximum(trainSnapshot(113.5, 120, false), true), 1E-10);
	}

	private static VehicleExtraData trainSnapshot(double sidingLimit, int railLimit, boolean manualAllowed) {
		final JsonObject rail = new JsonObject();
		rail.addProperty("endDistance", 1000);
		rail.addProperty("speedLimit", railLimit);
		final JsonArray path = new JsonArray();
		path.add(rail);
		final JsonObject snapshot = new JsonObject();
		snapshot.add("path", path);
		snapshot.addProperty("isManualAllowed", manualAllowed);
		snapshot.addProperty("maxManualSpeed", Utilities.kilometersPerHourToMetersPerMillisecond(sidingLimit));
		return new VehicleExtraData(new JsonReader(snapshot));
	}
}
