package org.mtr.mod.sound;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.render.MainRenderer;

import javax.annotation.Nullable;

/** Opt-in BVE5 pack. The speed tables include auxiliaries and rail noise
 * alongside the motors. Existing two-table and legacy packs keep their
 * original sound players. */
public final class BlendedVehicleSound extends VehicleSoundBase {
	private static final double DEFAULT_RANGE = 56;
	private final double rangeSquared;
	private final BveConfigFile config;
	private final BveMotorData5 curves;
	private final TractionMix mix;
	private final VehicleLoopingSoundInstance[] layers;
	private long lastFrame = -1;

	public static boolean supports(BveVehicleSoundConfig data) {
		return data.config.motorBlendTime > 0 && data.motorData instanceof BveMotorData5 && ((BveMotorData5) data.motorData).hasCoast();
	}

	public BlendedVehicleSound(BveVehicleSoundConfig data) {
		config = data.config;
		curves = (BveMotorData5) data.motorData;
		mix = new TractionMix(config.motorBlendTime);
		final double range = Math.max(DEFAULT_RANGE, config.getMaxAudibleDistance());
		rangeSquared = range * range;
		layers = new VehicleLoopingSoundInstance[Math.min(config.motor.length, curves.getSoundCount())];
		for (int i = 0; i < layers.length; i++) {
			if (config.motor[i] != null) layers[i] = new VehicleLoopingSoundInstance(config.motor[i], config.motorDistance(i), true);
		}
	}

	@Override
	public void playMotorSound(BlockPos pos, float speed, float speedChange, float acceleration, boolean onRoute) {
		playMotorSound(pos, speed, speedChange, acceleration, onRoute, null, null);
	}

	@Override
	public void playMotorSound(BlockPos pos, float speed, float speedChange, float acceleration, boolean onRoute, @Nullable HcmtSpeedHold hold, @Nullable HornMix hornMix) {
		final long now = MainRenderer.getTimerMillis();
		if (now == lastFrame) return;
		final float elapsed = lastFrame < 0 ? 0 : (now - lastFrame) / 1000F;
		lastFrame = now;
		final float kmh = Math.abs(speed) * 3600;
		final TractionMix.Cue cue = mix.update(kmh, speedChange, elapsed, onRoute);
		final double distanceSquared = VehicleLoopingSoundInstance.distanceSquared(pos);
		if (distanceSquared > rangeSquared) return;
		switch (cue) {
			case START:
				config.schedule(pos, config.airHigh, 1);
				break;
			case STOP:
				config.schedule(pos, config.airZero, 1);
				break;
			case APPLY:
				config.schedule(pos, config.brakeHandleApply, 1);
				break;
		}
		// A little additional drive under the narrow correction tone.
		// Track, wind and auxiliaries use the same curves in either state.
		final float correction = hold != null && config.hcmtCruiseMotor >= 0 && onRoute && Math.abs(speedChange) <= 1E-10F ? hold.amount() * mix.coast : 0;
		final float pickup = 0.46F * correction;
		final float drive = mix.power + pickup;
		final float coastGain = mix.coast - pickup;
		for (int i = 0; i < layers.length; i++) {
			final VehicleLoopingSoundInstance layer = layers[i];
			if (layer == null || layer.audibleDistance() == 0 && distanceSquared > DEFAULT_RANGE * DEFAULT_RANGE) continue;
			if (i == config.hcmtCruiseMotor) {
				final float volume = correction * curves.getVolume(i, kmh, 1) * config.motorVolumeMultiply;
				if (hold != null && volume > 0.002F) layer.setData(Math.min(1, volume), Math.min(2, curves.getPitch(i, kmh, 1) * hold.pitch()), pos, distanceSquared, hornMix);
				else if (layer.active()) layer.setData(0, 1, pos, distanceSquared);
				continue;
			}
			final float power = drive < 0.001F ? 0 : curves.getVolume(i, kmh, 1) * drive;
			final float coast = coastGain < 0.001F ? 0 : curves.getCoastVolume(i, kmh) * coastGain;
			final float brake = mix.brake < 0.001F ? 0 : curves.getVolume(i, kmh, -1) * mix.brake;
			final float gain = (power + coast + brake) * config.motorVolumeMultiply;
			if (gain > 0.002F) {
				final float pitch = TractionMix.pitch(power, coast, brake, power > 0 ? curves.getPitch(i, kmh, 1) : 1,
						coast > 0 ? curves.getCoastPitch(i, kmh) : 1, brake > 0 ? curves.getPitch(i, kmh, -1) : 1);
				layer.setData(Math.min(1, gain), pitch, pos, distanceSquared, hornMix);
			} else if (layer.active()) {
				layer.setData(0, 1, pos, distanceSquared);
			}
		}
	}

	@Override
	protected boolean hasDoorRange(boolean open) {
		return config.distance(open ? config.doorOpen : config.doorClose) > 0;
	}

	@Override
	protected void playDoorSound(BlockPos pos, boolean open) {
		config.schedule(pos, open ? config.doorOpen : config.doorClose, 1);
	}

	@Override
	protected double getDoorCloseSoundTime() {
		return config.doorCloseSoundLength;
	}

	@Override
	public void dispose() {
		for (VehicleLoopingSoundInstance layer : layers) if (layer != null) layer.dispose();
	}
}
