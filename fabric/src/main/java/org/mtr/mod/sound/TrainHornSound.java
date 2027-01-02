package org.mtr.mod.sound;

import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.MovingSoundInstanceExtension;
import org.mtr.mapping.mapper.SoundHelper;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.HornCab;
import org.mtr.mod.data.HornCommand;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.render.MainRenderer;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** A single blast follows its cab even as network updates replace the train. */
public final class TrainHornSound extends MovingSoundInstanceExtension implements AudibleSound {

	private static final Pattern EVENT = Pattern.compile("[a-z0-9_.-]+:[a-z0-9/._-]+");
	private static final Map<Long, TrainHornSound> ACTIVE = new HashMap<>();
	private final long sidingId, vehicleId;
	private final int car;
	private final String model;
	private final HornCommand command;
	@Nullable private final HornLoop loop;
	@Nullable private HornCab remote;
	@Nullable private HornMix hornMix;
	private final long started = MainRenderer.getTimerMillis();
	private long received, expires;

	private TrainHornSound(SoundEvent event, long sidingId, long vehicleId, HornCommand command, String model, @Nullable HornLoop loop) {
		super(event, SoundCategory.getBlocksMapped());
		this.sidingId = sidingId;
		this.vehicleId = vehicleId;
		car = command.car;
		this.command = command;
		this.model = model;
		this.loop = loop;
		setIsRepeatableMapped(false);
		setVolume(1);
		setPitch(1);
	}

	@Override
	public int audibleDistance() {
		return command.audibleDistance();
	}

	@Nullable
	private static VehicleExtension find(long sidingId, long vehicleId, int car) {
		for (VehicleExtension train : MinecraftClientData.getInstance().vehicles) {
			if (train.getId() == vehicleId && train.getTransportMode() == TransportMode.TRAIN && train.vehicleExtraData.getSidingId() == sidingId &&
					car >= 0 && car < train.vehicleExtraData.immutableVehicleCars.size()) return train;
		}
		return null;
	}

	@Nullable
	public HornLoop getLoop() {
		return loop;
	}

	@Nullable
	public HornMix startMix() {
		if (hornMix != null) hornMix.sounding(MainRenderer.getTimerMillis());
		return hornMix;
	}

	public static boolean play(long sidingId, long vehicleId, HornCommand command) {
		return play(sidingId, vehicleId, command, null);
	}

	public static boolean play(long sidingId, long vehicleId, HornCommand command, @Nullable HornCab remote) {
		final TrainHornSound playing = ACTIVE.get(command.id);
		if (playing != null) {
			if (playing.vehicleId != vehicleId || playing.sidingId != sidingId || !command.matches(playing.command)) return false;
			if (remote != null && !playing.model.equals(remote.model)) return false;
			if (command.action == HornCommand.RELEASE) ACTIVE.remove(command.id);
			playing.update(command.action, remote);
			return true;
		}
		if (command.action == HornCommand.RELEASE) return false;
		final VehicleExtension train = find(sidingId, vehicleId, command.car);
		if (train == null && remote == null) return false;
		final String model = train == null ? remote.model : train.vehicleExtraData.immutableVehicleCars.get(command.car).getVehicleId();
		if (remote != null && !model.equals(remote.model)) return false;
		final String[] event = {"", ""};
		CustomResourceLoader.getVehicleById(TransportMode.TRAIN, model, resource -> {
			event[0] = resource.left().getHornSound(command.high);
			event[1] = resource.left().getHornLoop(command.high);
		});
		if (!EVENT.matcher(event[0]).matches()) return false;
		final HornLoop loop = HornLoop.parse(event[1]);
		if (command.action == HornCommand.HOLD && loop == null) return false;
		final SoundEvent sound = SoundHelper.createSoundEvent(new Identifier(event[0]));
		final TrainHornSound instance = new TrainHornSound(sound, sidingId, vehicleId, command, model, loop);
		instance.update(command.action, remote);
		instance.move(train);
		if (command.id != 0 && loop != null) {
			ACTIVE.put(command.id, instance);
		}
		MinecraftClient.getInstance().getSoundManager().play(new SoundInstance(instance));
		return true;
	}

	private void update(int action, @Nullable HornCab remote) {
		this.remote = remote;
		received = InitClient.getGameMillis();
		expires = received + 1600;
		if (loop != null) loop.setHeld(action == HornCommand.HOLD);
	}

	/** A lost connection or missing key-up must never leave a horn sounding.
	 * Also expire entries the sound manager skipped (e.g. muted blocks). */
	public static void expire(long now) {
		ACTIVE.values().removeIf(sound -> {
			if (now < sound.expires) return false;
			if (sound.loop != null) sound.loop.setHeld(false);
			return true;
		});
	}

	@Override
	public void tick2() {
		final VehicleExtension train = find(sidingId, vehicleId, car);
		if (train == null ? remote == null : !train.vehicleExtraData.immutableVehicleCars.get(car).getVehicleId().equals(model)) {
			ACTIVE.remove(command.id, this);
			setDone2();
		} else {
			move(train);
			final long now = MainRenderer.getTimerMillis();
			if (hornMix != null && (loop == null || loop.sounding(now - started))) hornMix.sounding(now);
		}
	}

	private void move(@Nullable VehicleExtension train) {
		final Vector position;
		if (train != null) {
			position = HornCab.capture(train, car).position;
			hornMix = train.persistentVehicleData.hornMix;
		} else if (remote != null) {
			hornMix = null;
			position = remote.at(InitClient.getGameMillis() - received);
		} else return;
		setX(position.x);
		setY(position.y);
		setZ(position.z);
	}
}
