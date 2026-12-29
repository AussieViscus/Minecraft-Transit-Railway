package org.mtr.mod.sound;

/**
 * A small reapplication of traction heard under automatic speed regulation.
 * This is one sound envelope per train, advanced by simulated milliseconds,
 * independent of the number of cars that happen to be in view.
 */
public final class HcmtSpeedHold {
	// Short variations keep the sound from locking to the wheel noise loop.
	// Each pair is an unpowered coast followed by a short powered correction.
	private static final int[] OFF = {3500, 3780, 3190, 3660, 3350};
	private static final int[] ON = {2460, 2750, 2280, 2570, 2800};
	private static final double EPSILON = 1E-10;
	private int index, elapsed;
	private double lastTarget, lastSpeed;
	private float amount;
	private float pitch = 1;

	public void update(long millis, boolean onRoute, boolean manual, int powerLevel, double target, double speed, double oldSpeed) {
		final boolean steady = onRoute && !manual && powerLevel == 0 && Double.isFinite(target) && target > 0
				&& Math.abs(speed - target) <= EPSILON && Math.abs(speed - oldSpeed) <= EPSILON
				&& Math.abs(speed - lastSpeed) <= EPSILON && Math.abs(target - lastTarget) <= EPSILON;
		lastSpeed = speed;
		lastTarget = target;
		amount = 0;
		pitch = 1;
		if (!steady || millis < 0 || millis > 1000) {
			elapsed = index = 0;
			return;
		}
		elapsed += (int) millis;
		if (elapsed >= OFF[index] + ON[index]) {
			elapsed -= OFF[index] + ON[index];
			index = (index + 1) % ON.length;
		}
		final int powered = elapsed - OFF[index];
		if (powered > 0) {
			amount = ease(powered / 155F) * ease((ON[index] - powered) / 235F);
			// Modest slip as the inverter picks up load, not a change in
			// vehicle speed. Both edges finish inside the powered interval.
			final float phase = (float) powered / ON[index];
			pitch = 1.008F - 0.018F * ease(phase * 1.25F) + 0.005F * ease((phase - 0.8F) * 5);
		}
	}

	public float amount() {
		return amount;
	}

	public float pitch() {
		return pitch;
	}

	private static float ease(float value) {
		final float t = Math.min(1, Math.max(0, value));
		return t * t * (3 - 2 * t);
	}
}
