package org.mtr.mod.packet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Lift;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.operation.VehicleLiftResponse;
import org.mtr.core.operation.VehicleUpdate;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.RenderVehicles;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class PacketUpdateVehiclesLiftsTest {

	private MinecraftClientData data;
	private final UUID rider = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		MinecraftClientData.reset();
		data = MinecraftClientData.getInstance();
	}

	@AfterEach
	void tearDown() {
		MinecraftClientData.reset();
	}

	@Test
	void replacementsKeepSmoothingAndLeaveOtherPathsAlone() {
		receive(packet -> {
			packet.addVehicleToUpdate(vehicle(1, false, 0));
			packet.addVehicleToUpdate(vehicle(2, false, 0));
		});
		final VehicleExtension oldVehicle = findVehicle(1);
		final PathData keptPath = findVehicle(2).vehicleExtraData.immutablePath.get(0);
		final Rail keptRail = keptPath.getRail();
		assertEquals(61, keptPath.getSpeedLimitKilometersPerHour());

		receive(packet -> {
			packet.addVehicleToKeep(1);
			packet.addVehicleToKeep(2);
			packet.addVehicleToUpdate(vehicle(1, false, 3));
		});
		final VehicleExtension replacement = findVehicle(1);
		assertNotSame(oldVehicle, replacement);
		assertSame(oldVehicle.persistentVehicleData, replacement.persistentVehicleData);
		assertEquals(0, replacement.persistentVehicleData.getSmoothedRailProgress(3, 0));
		assertSame(keptRail, findVehicle(2).vehicleExtraData.immutablePath.get(0).getRail());
		receive(packet -> packet.addVehicleToKeep(2));
		assertFalse(data.vehicleIdToPersistentVehicleData.containsKey(1));
	}

	@Test
	void transferringBetweenOverlappingUpdatesKeepsRiderInterpolationUntilDismount() {
		receive(packet -> packet.addVehicleToUpdate(vehicle(1, true, 0)));
		final RenderVehicles.RidingPlayerInterpolation interpolation = new RenderVehicles.RidingPlayerInterpolation(rider);
		RenderVehicles.RIDING_PLAYER_INTERPOLATIONS.add(interpolation);
		receive(packet -> {
			packet.addVehicleToKeep(1);
			packet.addVehicleToUpdate(vehicle(2, true, 0));
		});
		receive(packet -> packet.addVehicleToKeep(2));
		assertTrue(EntityHelper.HIDDEN_PLAYERS.contains(rider));
		assertSame(interpolation, RenderVehicles.RIDING_PLAYER_INTERPOLATIONS.get(0));
		receive(packet -> packet.addVehicleToUpdate(vehicle(2, false, 3)));
		assertFalse(EntityHelper.HIDDEN_PLAYERS.contains(rider));
		assertTrue(RenderVehicles.RIDING_PLAYER_INTERPOLATIONS.isEmpty());
	}

	@Test
	void liftOnlyChangesPreserveRailIndexesAndWrapperVisibility() {
		final PathData path = vehicle(1, false, 0).getVehicleExtraData().immutablePath.get(0);
		data.rails.add(path.getRail());
		data.sync();
		final Map<Position, Rail> connections = data.positionsToRail.get(path.getOrderedPosition1());
		assertNotNull(connections);
		receive(packet -> packet.addLiftToUpdate(lift("First")));
		final MinecraftClientData.LiftWrapper wrapper = data.liftWrapperList.get(5);
		wrapper.shouldRender = true;
		receive(packet -> packet.addLiftToUpdate(lift("Updated")));
		assertSame(wrapper, data.liftWrapperList.get(5));
		assertTrue(wrapper.shouldRender);
		assertEquals("Updated", wrapper.getLift().getName());
		assertSame(wrapper.getLift(), data.liftIdMap.get(5));
		receive(packet -> {});
		assertTrue(data.lifts.isEmpty());
		assertFalse(data.liftIdMap.containsKey(5));
		assertFalse(data.liftWrapperList.containsKey(5));
		assertSame(connections, data.positionsToRail.get(path.getOrderedPosition1()));
	}

	private VehicleExtension findVehicle(long id) {
		return data.vehicles.stream().filter(vehicle -> vehicle.getId() == id).findFirst().get();
	}

	private void receive(Consumer<VehicleLiftResponse> fill) {
		final VehicleLiftResponse packet = new VehicleLiftResponse(UUID.randomUUID(), data);
		fill.accept(packet);
		new PacketUpdateVehiclesLifts(packet).runClient();
	}

	private Lift lift(String name) {
		final Lift lift = new Lift(new JsonReader(Utilities.parseJson("{\"id\":5}")), data);
		lift.setName(name);
		return lift;
	}

	private VehicleUpdate vehicle(long id, boolean hasRider, int railProgress) {
		final JsonObject update = Utilities.parseJson("{\"vehicle\":{},\"data\":{\"totalVehicleLength\":20,\"path\":[{" +
				"\"startPosition\":{\"x\":0},\"endPosition\":{\"x\":20},\"startAngle\":\"E\",\"endAngle\":\"W\",\"endDistance\":20,\"speedLimit\":61}]}}");
		update.getAsJsonObject("vehicle").addProperty("id", id);
		update.getAsJsonObject("vehicle").addProperty("railProgress", railProgress);
		if (hasRider) {
			final JsonArray riders = new JsonArray();
			final JsonObject riderJson = new JsonObject();
			riderJson.addProperty("clientId", rider.toString());
			riders.add(riderJson);
			update.getAsJsonObject("data").add("ridingEntities", riders);
		}
		return new VehicleUpdate(new JsonReader(update));
	}
}
