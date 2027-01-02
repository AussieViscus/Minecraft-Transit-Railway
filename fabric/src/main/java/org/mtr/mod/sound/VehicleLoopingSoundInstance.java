package org.mtr.mod.sound;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.MovingSoundInstanceExtension;
import org.mtr.mod.render.MainRenderer;

import javax.annotation.Nullable;

public class VehicleLoopingSoundInstance extends MovingSoundInstanceExtension implements AudibleSound {

	private final int distance;
	private final boolean expire;
	private int remaining;
	private float baseVolume;
	@Nullable private HornMix hornMix;

	public VehicleLoopingSoundInstance(SoundEvent event) {
		this(event, 0, false);
	}

	VehicleLoopingSoundInstance(SoundEvent event, int distance, boolean expire) {
		super(event, SoundCategory.getBlocksMapped());
		this.distance = distance;
		this.expire = expire;
		setIsRepeatableMapped(true);
		setRepeatDelay(0);
		setVolume(0);
		setPitch(1);
	}

	public void setData(float volume, float pitch, BlockPos blockPos) {
		setData(volume, pitch, blockPos, distance > 0 ? distanceSquared(blockPos) : 0);
	}

	static double distanceSquared(BlockPos pos) {
		return distanceSquared(pos, 0);
	}

	static double distanceSquared(BlockPos pos, double offset) {
		final Vector3d camera = MinecraftClient.getInstance().getGameRendererMapped().getCamera().getPos();
		final double x = camera.getXMapped() - pos.getX() - offset, y = camera.getYMapped() - pos.getY() - offset, z = camera.getZMapped() - pos.getZ() - offset;
		return x * x + y * y + z * z;
	}

	@Override
	public int audibleDistance() {
		return distance;
	}

	boolean active() {
		return remaining > 0;
	}

	void setData(float volume, float pitch, BlockPos blockPos, double distanceSquared) {
		setData(volume, pitch, blockPos, distanceSquared, null);
	}

	void setData(float volume, float pitch, BlockPos blockPos, double distanceSquared, @Nullable HornMix hornMix) {
		// Native linear attenuation already fades the source to zero at this
		// radius. Don't allocate a channel for an inaudible layer.
		if (distance > 0 && distanceSquared >= (double) distance * distance) {
			if (!active()) return;
			volume = 0;
		}
		remaining = volume > 0 ? 10 : 0;
		setPitch(pitch == 0 ? 1 : pitch);
		this.hornMix = hornMix;
		baseVolume = volume;
		if (hornMix == null || !active()) setVolume(volume);
		else applyMix(hornMix);
		setX(blockPos.getX());
		setY(blockPos.getY());
		setZ(blockPos.getZ());

		final SoundManager soundManager = MinecraftClient.getInstance().getSoundManager();
		if (soundManager.isPlaying(new SoundInstance(this))) {
			if (volume <= 0) {
				soundManager.stop(new SoundInstance(this));
			}
		} else {
			if (volume > 0) {
				setIsRepeatableMapped(true);
				soundManager.play(new SoundInstance(this));
			}
		}
	}

	public boolean applyMix(HornMix mix) {
		if (hornMix != mix || !active()) return false;
		setVolume(baseVolume * mix.motorGain(MainRenderer.getTimerMillis()));
		return true;
	}

	@Override
	public void tick2() {
		// A vehicle can leave the client's tracking area between updates.
		if (expire && remaining > 0 && --remaining == 0) {
			setVolume(0);
			MinecraftClient.getInstance().getSoundManager().stop(new SoundInstance(this));
		}
	}

	@Override
	public boolean shouldAlwaysPlay2() {
		return true;
	}

	@Override
	public boolean canPlay2() {
		return true;
	}

	public void dispose() {
		setDone2();
		final SoundManager soundManager = MinecraftClient.getInstance().getSoundManager();
		soundManager.stop(new SoundInstance(this));
	}
}
