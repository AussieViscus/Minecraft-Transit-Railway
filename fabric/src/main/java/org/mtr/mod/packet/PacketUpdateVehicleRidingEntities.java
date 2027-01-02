package org.mtr.mod.packet;

import org.mtr.core.data.VehicleRidingEntity;
import org.mtr.core.operation.UpdateVehicleRidingEntities;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.mapping.holder.ClientPlayerEntity;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.HornCommand;

public final class PacketUpdateVehicleRidingEntities extends PacketHandler {

	private final JsonObject content;
	private final boolean dismount;

	public static PacketUpdateVehicleRidingEntities create(long sidingId, long vehicleId, int ridingCar, double x, double y, double z, boolean isOnGangway, boolean isDriver, boolean manualAccelerate, boolean manualBrake, boolean manualToggleDoors, boolean manualToggleAto, boolean doorOverride) {
		return create(sidingId, vehicleId, ridingCar, x, y, z, isOnGangway, isDriver, manualAccelerate, manualBrake, manualToggleDoors, manualToggleAto, doorOverride, false);
	}

	public static PacketUpdateVehicleRidingEntities create(long sidingId, long vehicleId, int ridingCar, double x, double y, double z, boolean isOnGangway, boolean isDriver, boolean manualAccelerate, boolean manualBrake, boolean manualToggleDoors, boolean manualToggleAto, boolean doorOverride, boolean seated) {
		final UpdateVehicleRidingEntities updateVehicleRidingEntities = new UpdateVehicleRidingEntities(sidingId, vehicleId);
		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (clientPlayerEntity != null) {
			updateVehicleRidingEntities.add(new VehicleRidingEntity(clientPlayerEntity.getUuid(), ridingCar, x, y, z, isOnGangway, isDriver, manualAccelerate, manualBrake, manualToggleDoors, manualToggleAto, doorOverride).setSeated(seated));
		}
		return new PacketUpdateVehicleRidingEntities(Utilities.getJsonObjectFromData(updateVehicleRidingEntities), ridingCar < 0);
	}

	public PacketUpdateVehicleRidingEntities(PacketBufferReceiver packetBufferReceiver) {
		this(Utilities.parseJson(packetBufferReceiver.readString()), packetBufferReceiver.readBoolean());
	}

	PacketUpdateVehicleRidingEntities(JsonObject content, boolean dismount) {
		this.content = content;
		this.dismount = dismount;
	}

	// Optional JSON fields keep the existing rider packet framing intact.
	public void soundHorn(HornCommand command) {
		content.addProperty("hornCar", command.car);
		content.addProperty("hornHigh", command.high);
		content.addProperty("hornId", command.id);
		content.addProperty("hornAction", command.action);
	}

	@Override
	public void write(PacketBufferSender packetBufferSender) {
		packetBufferSender.writeString(content.toString());
		packetBufferSender.writeBoolean(dismount);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final JsonReader reader = new JsonReader(content);
		final UpdateVehicleRidingEntities update = new UpdateVehicleRidingEntities(reader);
		final int car = reader.getInt("hornCar", -1);
		boolean queued = false;
		if (car >= 0) {
			final HornCommand command = new HornCommand(reader.getLong("hornId", 0), car, reader.getBoolean("hornHigh", false), reader.getInt("hornAction", 0));
			if (!dismount || command.action == HornCommand.RELEASE) {
				final PacketTrainHorn horn = new PacketTrainHorn(reader.getLong("sidingId", 0), reader.getLong("vehicleId", 0), command);
				queued = horn.request(server, player, update);
			}
		}
		if (!queued) {
			Init.sendMessageC2S(OperationProcessor.UPDATE_RIDING_ENTITIES, server, world, update, null, null);
		}
		Init.updateRidingEntity(player, dismount);
	}
}
