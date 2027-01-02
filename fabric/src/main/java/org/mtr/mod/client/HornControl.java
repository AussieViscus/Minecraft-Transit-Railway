package org.mtr.mod.client;

import org.mtr.mod.data.HornCommand;

import javax.annotation.Nullable;
import java.util.concurrent.ThreadLocalRandom;

/** Measured in milliseconds since riding updates run once per render frame. */
final class HornControl {

	private static final long HOLD_MS = 200;
	private static final long REFRESH_MS = 500;
	private HornCommand active;
	private long nextHold, nextPress;
	private boolean wasLow, wasHigh;
	private int queuedCar = -1;
	private boolean queuedHigh;

	@Nullable
	HornCommand tick(long now, boolean enabled, int car, boolean lowDown, boolean highDown, boolean lowTap, boolean highTap) {
		final boolean queued = queuedCar >= 0 && queuedCar == car;
		final boolean low = queued && !queuedHigh || !wasLow && (lowDown || lowTap);
		final boolean high = queued && queuedHigh || !wasHigh && (highDown || highTap);
		queuedCar = -1;
		wasLow = lowDown;
		wasHigh = highDown;

		if (active != null && (!enabled || active.car != car || !(active.high ? highDown : lowDown))) {
			final HornCommand release = release();
			if (release != null) {
				// A rider update carries one command. When changing tones in
				// one frame, finish this blast, then send the other on the next.
				if (enabled && release.car == car && (low || high) && now >= nextPress) {
					queuedCar = car;
					queuedHigh = high;
				}
				return release;
			}
		}
		if (active == null && enabled && (low || high) && now >= nextPress) {
			active = new HornCommand(ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE), car, high, HornCommand.PRESS);
			nextHold = now + HOLD_MS;
			nextPress = now + 250;
			return active;
		}
		if (active != null && now >= nextHold) {
			active = active.withAction(HornCommand.HOLD);
			nextHold = now + REFRESH_MS;
			return active;
		}
		return null;
	}

	@Nullable
	HornCommand release() {
		final HornCommand previous = active;
		active = null;
		queuedCar = -1;
		// A tap is already playing the full ATO sound. Never truncate it.
		return previous != null && previous.action == HornCommand.HOLD ? previous.withAction(HornCommand.RELEASE) : null;
	}
}
