package org.mtr.mod.sound;

import org.mtr.core.data.PathData;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.tool.Utilities;

/**
 * A small reapplication of traction heard under automatic speed regulation.
 * This is one sound envelope per train, advanced by simulated milliseconds,
 * independent of the number of cars that happen to be in view.
 */
public final class HcmtSpeedHold {
	// Both intervals are measured from a single train clock. Use the
	// remainder so a frame crossing a boundary cannot lengthen the cycle.
	private static final int INTERVAL = 2000;
	private static final double EPSILON = 1E-10;
	private int elapsed;
	private double lastTarget, lastSpeed;
	private float amount;
	private float pitch = 1;

	public void update(long millis, VehicleExtraData data, boolean onRoute, double progress, double speed, double oldSpeed) {
		final int index = Utilities.getIndexFromConditionalList(data.immutablePath, progress);
		final PathData head = index < 0 || index >= data.immutablePath.size() ? null : data.immutablePath.get(index);
		final boolean cbtc = head != null && progress >= head.getStartDistance() && progress < head.getEndDistance() && head.isCbtcEnabled();
		update(millis, onRoute && cbtc && data.isCbtcActive(), data.getIsCurrentlyManual(), data.getPowerLevel(), data.getSpeedTarget(), speed, oldSpeed);
	}

	public void update(long millis, boolean onCbtcRoute, boolean manual, int powerLevel, double target, double speed, double oldSpeed) {
		final boolean steady = onCbtcRoute && !manual && powerLevel == 0 && Double.isFinite(target) && target > 0
				&& Math.abs(speed - target) <= EPSILON && Math.abs(speed - oldSpeed) <= EPSILON
				&& Math.abs(speed - lastSpeed) <= EPSILON && Math.abs(target - lastTarget) <= EPSILON;
		lastSpeed = speed;
		lastTarget = target;
		amount = 0;
		pitch = 1;
		if (!steady || millis < 0 || millis > 1000) {
			elapsed = 0;
			return;
		}
		elapsed = (elapsed + (int) millis) % (2 * INTERVAL);
		final int powered = elapsed - INTERVAL;
		if (powered > 0) {
			amount = ease(powered / 100F) * ease((INTERVAL - powered) / 130F);
			// Brief inverter slip on pickup. Both ramps are inside the two seconds.
			final float phase = (float) powered / INTERVAL;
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
