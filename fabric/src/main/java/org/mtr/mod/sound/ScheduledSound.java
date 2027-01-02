package org.mtr.mod.sound;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.AbstractSoundInstanceExtension;

import javax.annotation.Nullable;

public final class ScheduledSound {

	private BlockPos blockPos;
	private final SoundEvent soundEvent;
	private final float gain;
	private final float pitch;
	private final int distance;

	private static final Object2ObjectAVLTreeMap<String, ScheduledSound> SCHEDULED_SOUNDS = new Object2ObjectAVLTreeMap<>();

	private ScheduledSound(BlockPos blockPos, SoundEvent soundEvent, float gain, float pitch, int distance) {
		this.blockPos = blockPos;
		this.soundEvent = soundEvent;
		this.gain = Math.min(1, gain);
		this.pitch = pitch;
		this.distance = distance;
	}

	private void play() {
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld != null) {
			// playScheduledSounds already iterates over the distinct events.
			// A second loop made two simultaneous events play four times.
			if (distance > 0) {
				if (VehicleLoopingSoundInstance.distanceSquared(blockPos, 0.5) < (double) distance * distance) {
					MinecraftClient.getInstance().getSoundManager().play(new SoundInstance(new Positioned(this)));
				}
			} else {
				clientWorld.playSoundAtBlockCenter(blockPos, soundEvent, SoundCategory.getBlocksMapped(), gain, pitch, false);
			}
		}
	}

	public static void schedule(BlockPos blockPos, @Nullable SoundEvent soundEvent, float gain, float pitch) {
		schedule(blockPos, soundEvent, gain, pitch, 0);
	}

	static void schedule(BlockPos blockPos, @Nullable SoundEvent soundEvent, float gain, float pitch, int distance) {
		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (soundEvent != null && clientPlayerEntity != null) {
			final String currentKey = String.format("%s_%s_%s_%s", soundEvent.getId().data.toString(), gain, pitch, distance);
			final ScheduledSound scheduledSound = SCHEDULED_SOUNDS.computeIfAbsent(currentKey, key -> new ScheduledSound(blockPos, soundEvent, gain, pitch, distance));
			if (scheduledSound.blockPos == blockPos) return;
			if (distance > 0) {
				if (VehicleLoopingSoundInstance.distanceSquared(blockPos, 0.5) < VehicleLoopingSoundInstance.distanceSquared(scheduledSound.blockPos, 0.5)) scheduledSound.blockPos = blockPos;
			} else {
				final Vector3i clientPos = new Vector3i(clientPlayerEntity.getBlockPos().data);
				if (blockPos.getManhattanDistance(clientPos) >= scheduledSound.blockPos.getManhattanDistance(clientPos)) return;
				scheduledSound.blockPos = blockPos;
			}
		}
	}

	public static void playScheduledSounds() {
		SCHEDULED_SOUNDS.values().forEach(ScheduledSound::play);
		SCHEDULED_SOUNDS.clear();
	}

	private static final class Positioned extends AbstractSoundInstanceExtension implements AudibleSound {
		private final int distance;

		private Positioned(ScheduledSound cue) {
			super(cue.soundEvent, SoundCategory.getBlocksMapped());
			distance = cue.distance;
			setVolumeMapped(cue.gain);
			setPitchMapped(cue.pitch);
			setXMapped(cue.blockPos.getX() + 0.5);
			setYMapped(cue.blockPos.getY() + 0.5);
			setZMapped(cue.blockPos.getZ() + 0.5);
		}

		@Override
		public int audibleDistance() {
			return distance;
		}
	}
}
