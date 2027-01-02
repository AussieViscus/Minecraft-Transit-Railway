package org.mtr.mod.packet;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.operation.DataRequest;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehicleSoundRangeTest {
	@Test
	void theVehicleRangeSurvivesBothPacketsWithoutChangingMapQueries() {
		final DataRequest request = new DataRequest(UUID.randomUUID(), new Position(0, 64, 0), 64);
		final JsonObject original = Utilities.getJsonObjectFromData(request);
		assertEquals(original, Utilities.getJsonObjectFromData(new PacketRequestData.Request(request, 0)));
		final JsonObject outgoing = Utilities.getJsonObjectFromData(new PacketRequestData.Request(request, 120));
		final PacketRequestData packet = new PacketRequestData(request, 120);
		final JsonObject queued = Utilities.getJsonObjectFromData(packet.getDataInstance(new JsonReader(outgoing)));
		assertEquals(120, queued.remove(PacketRequestData.VEHICLE_SOUND_DISTANCE).getAsInt());
		assertEquals(original, queued);
	}

	@Test
	void trackingCoversTheLongestMotorWithoutShrinkingExistingViews() {
		assertEquals(32, PacketRequestData.trackingRadius(32, 0));
		assertEquals(80, PacketRequestData.trackingRadius(80, -1));
		assertEquals(112, PacketRequestData.trackingRadius(32, 80));
		assertEquals(152, PacketRequestData.trackingRadius(80, 120));
		assertEquals(256, PacketRequestData.trackingRadius(256, 120));
		assertEquals(512, PacketRequestData.trackingRadius(32, Long.MAX_VALUE));
		assertEquals(640, PacketRequestData.trackingRadius(640, 2000));
	}
}
