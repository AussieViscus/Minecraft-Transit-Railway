package org.mtr.mod.sound;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.SoundEvent;
import org.mtr.mapping.holder.SoundInstance;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mod.render.MainRenderer;

import javax.annotation.Nullable;

/** Opt-in BVE5 pack. The speed tables include auxiliaries and rail noise
 * alongside the motors. Existing two-table and legacy packs keep their
 * original sound players. */
public final class BlendedVehicleSound extends VehicleSoundBase {
	private static final double RANGE = 56;
	private final BveConfigFile config;
	private final BveMotorData5 curves;
	private final TractionMix mix;
	private final Layer[] layers;
	private long lastFrame = -1;

	public static boolean supports(BveVehicleSoundConfig data) {
		return data.config.motorBlendTime > 0 && data.motorData instanceof BveMotorData5 && ((BveMotorData5) data.motorData).hasCoast();
	}

	public BlendedVehicleSound(BveVehicleSoundConfig data) {
		config = data.config;
		curves = (BveMotorData5) data.motorData;
		mix = new TractionMix(config.motorBlendTime);
		layers = new Layer[Math.min(config.motor.length, curves.getSoundCount())];
		for (int i = 0; i < layers.length; i++) {
			if (config.motor[i] != null) layers[i] = new Layer(config.motor[i]);
		}
	}

	@Override
	public void playMotorSound(BlockPos pos, float speed, float speedChange, float acceleration, boolean onRoute) {
		playMotorSound(pos, speed, speedChange, onRoute, null);
	}

	public void playMotorSound(BlockPos pos, float speed, float speedChange, boolean onRoute, @Nullable HcmtSpeedHold hold) {
		final long now = MainRenderer.getTimerMillis();
		if (now == lastFrame) return;
		final float elapsed = lastFrame < 0 ? 0 : (now - lastFrame) / 1000F;
		lastFrame = now;
		final float kmh = Math.abs(speed) * 3600;
		final TractionMix.Cue cue = mix.update(kmh, speedChange, elapsed, onRoute);
		final Vector3d camera = MinecraftClient.getInstance().getGameRendererMapped().getCamera().getPos();
		final double x = camera.getXMapped() - pos.getX(), y = camera.getYMapped() - pos.getY(), z = camera.getZMapped() - pos.getZ();
		if (x * x + y * y + z * z > RANGE * RANGE) return;
		switch (cue) {
			case START:
				ScheduledSound.schedule(pos, config.airHigh, 1, 1);
				break;
			case STOP:
				ScheduledSound.schedule(pos, config.airZero, 1, 1);
				break;
			case APPLY:
				ScheduledSound.schedule(pos, config.brakeHandleApply, 1, 1);
				break;
		}
		// A little additional drive under the narrow correction tone.
		// Track, wind and auxiliaries use the same curves in either state.
		final float correction = hold != null && config.hcmtCruiseMotor >= 0 && onRoute && Math.abs(speedChange) <= 1E-10F ? hold.amount() * mix.coast : 0;
		final float pickup = 0.46F * correction;
		final float drive = mix.power + pickup;
		final float coastGain = mix.coast - pickup;
		for (int i = 0; i < layers.length; i++) {
			final Layer layer = layers[i];
			if (layer == null) continue;
			if (i == config.hcmtCruiseMotor) {
				final float volume = correction * curves.getVolume(i, kmh, 1) * config.motorVolumeMultiply;
				if (hold != null && volume > 0.002F) layer.update(pos, volume, Math.min(2, curves.getPitch(i, kmh, 1) * hold.pitch()));
				else if (layer.remaining > 0) layer.update(pos, 0, 1);
				continue;
			}
			final float power = drive < 0.001F ? 0 : curves.getVolume(i, kmh, 1) * drive;
			final float coast = coastGain < 0.001F ? 0 : curves.getCoastVolume(i, kmh) * coastGain;
			final float brake = mix.brake < 0.001F ? 0 : curves.getVolume(i, kmh, -1) * mix.brake;
			final float gain = (power + coast + brake) * config.motorVolumeMultiply;
			if (gain > 0.002F) {
				final float pitch = TractionMix.pitch(power, coast, brake, power > 0 ? curves.getPitch(i, kmh, 1) : 1,
						coast > 0 ? curves.getCoastPitch(i, kmh) : 1, brake > 0 ? curves.getPitch(i, kmh, -1) : 1);
				layer.update(pos, gain, pitch);
			} else if (layer.remaining > 0) {
				layer.update(pos, 0, 1);
			}
		}
	}

	@Override
	protected void playDoorSound(BlockPos pos, boolean open) {
		ScheduledSound.schedule(pos, open ? config.doorOpen : config.doorClose, 1, 1);
	}

	@Override
	protected double getDoorCloseSoundTime() {
		return config.doorCloseSoundLength;
	}

	@Override
	public void dispose() {
		for (Layer layer : layers) if (layer != null) layer.dispose();
	}

	// The renderer stops sending positions when a car becomes occluded.
	// Expire its last audible loop instead of leaving it at the old location.
	private static final class Layer extends VehicleLoopingSoundInstance {
		private int remaining;

		Layer(SoundEvent event) {
			super(event);
		}

		void update(BlockPos pos, float volume, float pitch) {
			remaining = volume > 0 ? 10 : 0;
			setData(Math.min(1, volume), pitch, pos);
		}

		@Override
		public void tick2() {
			if (remaining > 0 && --remaining == 0) {
				setVolume(0);
				MinecraftClient.getInstance().getSoundManager().stop(new SoundInstance(this));
			}
		}
	}
}
