package org.mtr.mod.sound;

/** Per-car, frame-rate independent mix of the three BVE running states.
 * Speeds are km/h, time constants and elapsed time are in seconds. */
final class TractionMix {

	enum Cue { NONE, START, APPLY, STOP }

	private final float time;
	private boolean first = true, moving, braking;
	private float unchanged;
	float power, coast, brake;

	TractionMix(float time) {
		this.time = Math.max(0.025F, Math.min(time, 0.8F));
	}

	Cue update(float speed, float delta, float seconds, boolean onRoute) {
		final float dt = Math.max(0, Math.min(seconds, 0.25F));
		final boolean accelerating = delta > 1E-10F && speed > 0.02F;
		final boolean slowing = delta < -1E-10F && speed > 0.02F;
		final boolean active = onRoute || speed > 0.02F;
		// Route simulation can deliver unchanged frames between two speed
		// updates. Hold a notch briefly instead of pulsing at the tick rate.
		unchanged = accelerating || slowing ? 0 : unchanged + dt;
		final boolean hold = speed > 0.02F && !first && unchanged < 0.085F && !accelerating && !slowing;
		if (!hold) {
			final float rate = first ? 1 : (float) -Math.expm1(-dt / time);
			power += ((accelerating ? 1 : 0) - power) * rate;
			coast += ((active && !accelerating && !slowing ? 1 : 0) - coast) * rate;
			brake += ((slowing ? 1 : 0) - brake) * rate;
		}
		final boolean nowMoving = speed >= (moving ? 0.05F : 0.32F);
		final boolean nowBraking = nowMoving && (slowing || braking && !accelerating && unchanged < 0.42F);
		final Cue cue;
		if (first || !onRoute) cue = Cue.NONE;
		else if (moving && !nowMoving) cue = Cue.STOP;
		else if (!moving && nowMoving && accelerating && speed < 4) cue = Cue.START;
		else if (moving && nowBraking && !braking && speed > 3) cue = Cue.APPLY;
		else cue = Cue.NONE;
		first = false;
		moving = nowMoving;
		braking = nowBraking;
		return cue;
	}

	/** Use the gain of each layer when mixing pitch. A silent curve must
	 * never drag a sounding inverter or diesel into the wrong register. */
	static float pitch(float power, float coast, float brake, float powerPitch, float coastPitch, float brakePitch) {
		final float gain = power + coast + brake;
		final float value = (power * powerPitch + coast * coastPitch + brake * brakePitch) / gain;
		return gain > 0 && Float.isFinite(value) ? Math.max(0.5F, Math.min(2, value)) : 1;
	}
}
