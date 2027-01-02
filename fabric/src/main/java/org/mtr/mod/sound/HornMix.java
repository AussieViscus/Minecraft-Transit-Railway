package org.mtr.mod.sound;

/** Per train. Several powered cars can otherwise mask a single cab horn
 * between them. Ramp the running sounds down and back up, keeping the
 * horn at its normal gain and the rest of the world untouched. */
public final class HornMix {
	private static final int HOLD = 135, RECOVERY = 350;
	private static final float FLOOR = 0.22F;
	private long last = -1;

	public void sounding(long now) {
		last = now;
	}

	public float motorGain(long now) {
		if (last < 0 || now - last >= HOLD + RECOVERY) return 1;
		// OpenAL interpolates the initial gain change over its mix buffer.
		return FLOOR + (1 - FLOOR) * smooth(now - last - HOLD, RECOVERY);
	}

	private static float smooth(long elapsed, int duration) {
		final float t = Math.min(1, Math.max(0, (float) elapsed / duration));
		return t * t * (3 - 2 * t);
	}
}
