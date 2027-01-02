package org.mtr.mod.client;

import org.junit.jupiter.api.Test;
import org.mtr.mod.data.HornCommand;

import static org.junit.jupiter.api.Assertions.*;

class HornControlTest {

	private final HornControl horn = new HornControl();

	private HornCommand low(long ms, boolean pressed) {
		return horn.tick(ms, true, 1, pressed, false, false, false);
	}

	@Test
	void aTapPlaysTheWholeBlastEvenBetweenFrames() {
		final HornCommand press = horn.tick(0, true, 1, false, false, false, true);
		assertEquals(HornCommand.PRESS, press.action);
		assertTrue(press.high);
		assertNull(low(3, false));
		assertNull(low(200, false));
		assertFalse(low(300, true).high);
		assertNull(low(499, false));
		assertNull(low(500, false));
		assertNull(horn.release());
	}

	@Test
	void aHoldSendsOneAttackThenOnlyRefreshesAndOneRelease() {
		final HornCommand press = low(0, true);
		assertEquals(HornCommand.PRESS, press.action);
		assertTrue(press.id > 0);
		for (int ms = 1; ms < 10000; ms++) {
			final HornCommand command = low(ms, true);
			if (ms % 500 == 200) {
				assertEquals(HornCommand.HOLD, command.action);
				assertTrue(press.matches(command));
			} else assertNull(command);
		}
		final HornCommand end = low(10000, false);
		assertTrue(press.matches(end));
		assertEquals(HornCommand.RELEASE, end.action);
		assertNull(low(10001, false));
		assertNull(horn.release());
		assertNotEquals(press.id, low(10100, true).id);
	}

	@Test
	void releasingOneAndTappingTheOtherInOneFramePlaysBothInOrder() {
		final HornCommand press = low(0, true);
		assertEquals(HornCommand.HOLD, low(250, true).action);
		final HornCommand end = horn.tick(400, true, 1, false, false, false, true);
		assertTrue(press.matches(end));
		assertEquals(HornCommand.RELEASE, end.action);
		final HornCommand high = low(405, false);
		assertEquals(HornCommand.PRESS, high.action);
		assertTrue(high.high);
		assertNotEquals(press.id, high.id);
		assertNull(low(410, false));
		assertNull(low(700, false));
	}

	@Test
	void keyRepeatCannotTriggerAndLosingTheCabReleasesEvenWithTheKeyDown() {
		for (int reason = 0; reason < 3; reason++) {
			final HornControl control = new HornControl();
			final HornCommand press = control.tick(0, true, 3, false, true, false, true);
			assertTrue(press.high);
			assertNull(control.tick(120, true, 3, false, true, false, true));
			assertEquals(HornCommand.HOLD, control.tick(208, true, 3, false, true, false, true).action);
			final HornCommand end = reason == 0 ? control.release() : control.tick(320, reason != 1, reason == 2 ? 4 : 3, false, true, false, true);
			assertTrue(press.matches(end));
			assertEquals(HornCommand.RELEASE, end.action);
			assertNull(control.tick(580, true, 3, false, true, false, true));
		}
	}
}
