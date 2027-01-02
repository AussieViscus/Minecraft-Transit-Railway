package org.mtr.mod.sound;

import org.mtr.core.data.Siding;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.SoundHelper;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.resource.ResourceProvider;

import javax.annotation.Nullable;
import java.util.Random;

public class LegacyVehicleSound extends VehicleSoundBase {

	private final String legacySpeedSoundBaseResource;
	private final int legacySpeedSoundCount;
	private final boolean legacyUseAccelerationSoundsWhenCoasting;
	private final boolean legacyConstantPlaybackSpeed;
	private final String legacyDoorSoundBaseResource;
	private final double legacyDoorCloseSoundTime;
	private final SoundDistances motors, doors;

	private final char[] SOUND_GROUP_LETTERS = {'a', 'b', 'c'};
	private final int SOUND_GROUP_SIZE = SOUND_GROUP_LETTERS.length;

	private static final String SOUND_ACCELERATION = "_acceleration_";
	private static final String SOUND_DECELERATION = "_deceleration_";
	private static final String SOUND_DOOR_OPEN = "_door_open";
	private static final String SOUND_DOOR_CLOSE = "_door_close";

	public LegacyVehicleSound(@Nullable String legacySpeedSoundBaseResource, int legacySpeedSoundCount, boolean legacyUseAccelerationSoundsWhenCoasting, boolean legacyConstantPlaybackSpeed, String legacyDoorSoundBaseResource, double legacyDoorCloseSoundTime) {
		this(legacySpeedSoundBaseResource, legacySpeedSoundCount, legacyUseAccelerationSoundsWhenCoasting, legacyConstantPlaybackSpeed, legacyDoorSoundBaseResource, legacyDoorCloseSoundTime, BveVehicleSoundConfig::readResource);
	}

	public LegacyVehicleSound(@Nullable String legacySpeedSoundBaseResource, int legacySpeedSoundCount, boolean legacyUseAccelerationSoundsWhenCoasting, boolean legacyConstantPlaybackSpeed, String legacyDoorSoundBaseResource, double legacyDoorCloseSoundTime, ResourceProvider resources) {
		this.legacySpeedSoundBaseResource = legacySpeedSoundBaseResource;
		this.legacySpeedSoundCount = legacySpeedSoundCount;
		this.legacyUseAccelerationSoundsWhenCoasting = legacyUseAccelerationSoundsWhenCoasting;
		this.legacyConstantPlaybackSpeed = legacyConstantPlaybackSpeed;
		this.legacyDoorSoundBaseResource = legacyDoorSoundBaseResource;
		this.legacyDoorCloseSoundTime = legacyDoorCloseSoundTime;
		motors = distances(resources, legacySpeedSoundBaseResource, legacySpeedSoundCount);
		doors = legacyDoorSoundBaseResource.equals(legacySpeedSoundBaseResource) ? motors : distances(resources, legacyDoorSoundBaseResource, 0);
	}

	// Legacy packs have no BVE tables. They can opt in with just this section
	// in their speed or door sound directory. Missing files keep native ranges.
	private static SoundDistances distances(ResourceProvider resources, @Nullable String base, int count) {
		final String cfg = base == null || !base.matches("[a-z0-9_./-]+") ? "" : resources.get(new Identifier(Init.MOD_ID, "sounds/" + base + "/sound.cfg"));
		return SoundDistances.read(cfg.split("[\\r\\n]+"), count);
	}

	public int getMaxAudibleDistance() {
		return Math.max(motors.maximum(), doors.maximum());
	}

	@Override
	public void playMotorSound(BlockPos blockPos, float speed, float speedChange, float acceleration, boolean isOnRoute) {
		playMotorSound(blockPos, speed, speedChange, acceleration, isOnRoute, null, null);
	}

	@Override
	public void playMotorSound(BlockPos blockPos, float speed, float speedChange, float acceleration, boolean isOnRoute, @Nullable HcmtSpeedHold hold, @Nullable HornMix hornMix) {
		if (!InitClient.canPlaySound()) {
			return;
		}

		if (legacySpeedSoundCount > 0 && legacySpeedSoundBaseResource != null) {
			final double referenceAcceleration = legacyConstantPlaybackSpeed ? acceleration : Siding.ACCELERATION_DEFAULT;
			final int floorSpeed = (int) Math.floor(speed / referenceAcceleration / InitClient.MILLIS_PER_SPEED_SOUND);
			if (floorSpeed > 0) {
				final Random random = new Random();

				final int index = Math.min(floorSpeed, legacySpeedSoundCount) - 1;
				final boolean isAccelerating = speedChange == 0 ? legacyUseAccelerationSoundsWhenCoasting || random.nextBoolean() : speedChange > 0;
				final String suffix = (isAccelerating ? SOUND_ACCELERATION : SOUND_DECELERATION) + index / SOUND_GROUP_SIZE + SOUND_GROUP_LETTERS[index % SOUND_GROUP_SIZE];
				final int distance = motors.motor(index, motors.file(suffix.substring(1)));
				final float motorGain = hornMix == null ? 1 : hornMix.motorGain(MainRenderer.getTimerMillis());
				ScheduledSound.schedule(blockPos, SoundHelper.createSoundEvent(new Identifier(Init.MOD_ID, legacySpeedSoundBaseResource + suffix)), motorGain, 1, distance);
			}
		}
	}

	@Override
	public void dispose() {
	}

	@Override
	protected boolean hasDoorRange(boolean open) {
		return doors.file((open ? SOUND_DOOR_OPEN : SOUND_DOOR_CLOSE).substring(1)) > 0;
	}

	@Override
	protected void playDoorSound(BlockPos blockPos, boolean isOpen) {
		final String suffix = isOpen ? SOUND_DOOR_OPEN : SOUND_DOOR_CLOSE;
		ScheduledSound.schedule(blockPos, SoundHelper.createSoundEvent(new Identifier(Init.MOD_ID, legacyDoorSoundBaseResource + suffix)), 2, 1, doors.file(suffix.substring(1)));
	}

	@Override
	protected double getDoorCloseSoundTime() {
		return legacyDoorCloseSoundTime;
	}
}
