package org.mtr.mod.sound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HcmtSpeedHoldTest {
	private static final double LIMIT = 80 / 3600D;

	private static void coast(HcmtSpeedHold hold, int millis) {
		hold.update(millis, true, false, 0, LIMIT, LIMIT, LIMIT);
	}

	private static HcmtSpeedHold sounding() {
		final HcmtSpeedHold hold = new HcmtSpeedHold();
		for (int i = 0; i < 85; i++) coast(hold, 50);
		assertEquals(1, hold.amount());
		return hold;
	}

	@Test
	void cruiseWindowsAreIndependentOfFrameRateAndNumberOfCars() {
		for (int dt : new int[]{7, 16, 50, 100}) {
			final HcmtSpeedHold hold = new HcmtSpeedHold();
			boolean audible = false;
			int last = 0, changes = 0;
			for (int t = 0; t <= 68000; t += dt) {
				coast(hold, dt);
				final float gain = hold.amount();
				for (int i = 0; i < 7; i++) assertEquals(gain, hold.amount());
				assertTrue(gain >= 0 && gain <= 1 && Math.abs(hold.pitch() - 1) < 0.012);
				if ((gain > 0) != audible) {
					if (audible) assertTrue(t - last >= 2000 && t - last <= 3000);
					else assertTrue(t - last >= 3000 && t - last <= 4000);
					last = t;
					changes++;
					audible = !audible;
				}
			}
			assertTrue(changes >= 20);
		}
	}

	@Test
	void everyInterruptionSilencesAndRestartsFromTheBeginning() {
		for (int i = 0; i < 10; i++) {
			final HcmtSpeedHold hold = sounding();
			hold.update(i == 9 ? 2400 : 50, i != 0, i == 1, i == 2 ? 1 : i == 3 ? -1 : 0,
					i == 4 ? LIMIT + 0.001 : i == 5 ? -1 : i == 6 ? 0 : LIMIT,
					i == 6 ? 0 : i == 7 ? LIMIT - 0.0000001 : LIMIT, i == 8 ? LIMIT + 0.0000001 : LIMIT);
			assertEquals(0, hold.amount(), "case " + i);
			assertEquals(1, hold.pitch());
			for (int t = 0; t < 3400; t += 50) {
				coast(hold, 50);
				assertEquals(0, hold.amount());
			}
			for (int t = 0; t < 450; t += 50) coast(hold, 50);
			assertEquals(1, hold.amount());
		}
	}

	@Test
	void neverCyclesInManualEvenWhenMatchingTheTargetOrWhenStopped() {
		final HcmtSpeedHold hold = sounding();
		for (int i = 0; i < 3000; i++) {
			final double value = i < 1500 ? LIMIT : 0;
			hold.update(50, true, i < 1500, 0, value, value, value);
			assertEquals(0, hold.amount());
		}
	}

	@Test
	void packetJumpToANewMatchingTargetStillCancels() {
		final HcmtSpeedHold hold = sounding();
		final double slower = 65 / 3600D;
		hold.update(50, true, false, 0, slower, slower, slower);
		assertEquals(0, hold.amount());
		for (int i = 0; i < 80; i++) hold.update(50, true, false, 0, slower, slower, slower);
		assertEquals(1, hold.amount());
	}
}
