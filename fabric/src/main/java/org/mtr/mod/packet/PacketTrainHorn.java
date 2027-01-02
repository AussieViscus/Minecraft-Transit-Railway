package org.mtr.mod.packet;

import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleRidingEntity;
import org.mtr.core.operation.UpdateVehicleRidingEntities;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.MinecraftServerHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.client.DriverSeat;
import org.mtr.mod.data.HornCab;
import org.mtr.mod.data.HornCommand;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.item.ItemDepotDriverKey;
import org.mtr.mod.item.ItemDriverKey;
import org.mtr.mod.sound.TrainHornSound;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

/** The server supplies the cab snapshot, even for a manually requested blast.
 * Listeners resolve the horn from their own installed model. */
public final class PacketTrainHorn extends PacketHandler {

	private static final Map<Object, ManualInput> INPUTS = new WeakHashMap<>();
	private final long sidingId, vehicleId;
	private final HornCommand command;
	@Nullable private final HornCab cab;

	public PacketTrainHorn(long sidingId, long vehicleId, int car, boolean high) {
		this(sidingId, vehicleId, new HornCommand(0, car, high, HornCommand.PRESS));
	}

	PacketTrainHorn(long sidingId, long vehicleId, HornCommand command) {
		this(sidingId, vehicleId, command, null);
	}

	private PacketTrainHorn(long sidingId, long vehicleId, HornCommand command, @Nullable HornCab cab) {
		this.sidingId = sidingId;
		this.vehicleId = vehicleId;
		this.command = command;
		this.cab = cab;
	}

	public PacketTrainHorn(PacketBufferReceiver buffer) {
		this(buffer.readLong(), buffer.readLong(), new HornCommand(buffer.readLong(), buffer.readInt(), buffer.readBoolean(), buffer.readInt()),
				new HornCab(buffer.readString(), new Vector(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
						new Vector(buffer.readFloat(), buffer.readFloat(), buffer.readFloat())));
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (cab == null) throw new IllegalStateException("Missing server horn source");
		buffer.writeLong(sidingId);
		buffer.writeLong(vehicleId);
		buffer.writeLong(command.id);
		buffer.writeInt(command.car);
		buffer.writeBoolean(command.high);
		buffer.writeInt(command.action);
		buffer.writeString(cab.model);
		buffer.writeDouble(cab.position.x);
		buffer.writeDouble(cab.position.y);
		buffer.writeDouble(cab.position.z);
		buffer.writeFloat((float) cab.velocity.x);
		buffer.writeFloat((float) cab.velocity.y);
		buffer.writeFloat((float) cab.velocity.z);
	}

	/** Rate limit new notes separately from the first hold and key-up. Only the
	 * same player's matching press can be extended or released. */
	static final class ManualInput {
		private static long sequence;
		private PacketTrainHorn active;
		private long nextPress, nextRefresh, relayId;

		boolean accept(PacketTrainHorn packet, long tick) {
			final HornCommand command = packet.command;
			if (command.id <= 0) return false;
			if (command.action == HornCommand.PRESS) {
				if (tick < nextPress) return false;
				nextPress = tick + 4;
				nextRefresh = tick;
				active = packet;
				// Allocate on the server thread. Negative IDs cannot collide with
				// a listener's own press or a value chosen by another driver.
				relayId = --sequence;
				return true;
			}
			if (active == null || active.vehicleId != packet.vehicleId || active.sidingId != packet.sidingId || !command.matches(active.command)) return false;
			if (command.action == HornCommand.RELEASE) {
				active = null;
				return true;
			}
			if (command.action != HornCommand.HOLD || tick < nextRefresh) return false;
			nextRefresh = tick + 5;
			return true;
		}

		HornCommand relay(HornCommand input) {
			return new HornCommand(relayId, input.car, input.high, input.action);
		}
	}

	boolean request(MinecraftServer server, ServerPlayerEntity player, UpdateVehicleRidingEntities update) {
		final World world = player.getEntityWorld();
		final int car = command.car;
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (network == null || car < 0 || !player.isAlive() || player.isSpectator()) return false;
		final ManualInput input = INPUTS.computeIfAbsent(player.data, key -> new ManualInput());
		if (!input.accept(this, world.getTime())) return false;
		final PacketTrainHorn relay = new PacketTrainHorn(sidingId, vehicleId, input.relay(command));
		final UUID uuid = player.getUuid();
		network.updateBeforeHorn(update, () -> {
			final Vehicle train = network.train(sidingId, vehicleId);
			if (train == null || car >= train.vehicleExtraData.immutableVehicleCars.size()) return;
			final long depot = train.vehicleExtraData.getDepotId();
			final DriverSeat seat = DriverSeat.forCar(train.vehicleExtraData.immutableVehicleCars.get(car).getVehicleId());
			if (command.action == HornCommand.RELEASE) {
				// Matching releases remain valid after leaving the cab or putting the key away.
				final HornCab source = HornCab.capture(train, car);
				server.execute(() -> relay.broadcast(ServerWorld.cast(world), source, player, () -> true));
				return;
			}
			train.vehicleExtraData.iterateRidingEntities(rider -> {
				if (!driving(rider, uuid, car, seat)) return;
				final HornCab source = HornCab.capture(train, car);
				server.execute(() -> {
					final ServerPlayerEntity current = server.getPlayerManager().getPlayer(uuid);
					if (current == null || current.getEntityWorld().data != world.data || !current.isAlive() || current.isSpectator() ||
							!validKey(current.getMainHandStack(), depot) && !validKey(current.getOffHandStack(), depot) ||
							!nearby(current, source, 24)) return;
					relay.broadcast(current.getServerWorld(), source, current, () -> true);
				});
			});
		});
		return true;
	}

	/** Evaluate the world check once, and only if someone could hear it. */
	public boolean broadcast(ServerWorld world, HornCab source, @Nullable ServerPlayerEntity localDriver, BooleanSupplier shouldPlay) {
		final Boolean[] enabled = {null};
		final PacketTrainHorn packet = new PacketTrainHorn(sidingId, vehicleId, command, source);
		MinecraftServerHelper.iteratePlayers(world, listener -> {
			// Only manual key presses have already played for the driver.
			if (localDriver != null && listener.data == localDriver.data || !nearby(listener, source, command.audibleDistance())) return;
			if (enabled[0] == null) enabled[0] = shouldPlay.getAsBoolean();
			if (enabled[0]) Init.REGISTRY.sendPacketToClient(listener, packet);
		});
		return Boolean.TRUE.equals(enabled[0]);
	}

	static boolean driving(VehicleRidingEntity rider, UUID uuid, int car, @Nullable DriverSeat seat) {
		return rider.uuid.equals(uuid) && rider.isDriver() && rider.getRidingCar() == car && !rider.getIsOnGangway() &&
				(seat == null || seat.inCab(rider.getZ()));
	}

	private static boolean validKey(ItemStack stack, long depot) {
		return stack.getItem().data instanceof ItemDriverKey && ((ItemDriverKey) stack.getItem().data).canDrive &&
				ItemDepotDriverKey.isCreativeDriverKeyOrMatchesDepot(stack, depot);
	}

	private static boolean nearby(ServerPlayerEntity player, HornCab source, int range) {
		return source.within(player.getX(), player.getY(), player.getZ(), range);
	}

	@Override
	public void runClient() {
		TrainHornSound.play(sidingId, vehicleId, command, cab);
	}
}
