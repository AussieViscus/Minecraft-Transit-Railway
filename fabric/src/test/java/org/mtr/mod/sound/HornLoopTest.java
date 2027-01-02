package org.mtr.mod.sound;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class HornLoopTest {

	@Test
	void invalidLoopPointsFallBackToTheNormalBlast() {
		for (String points : new String[]{"", " ", "1.3", "-1:10", "0:9", "20:19", "23:23", "500:9999999999", "1:2:3"}) {
			assertNull(HornLoop.parse(points), points);
		}
	}

	@Test
	void earlyReleaseSeeksToTheSamePhaseInTheLastCycle() {
		final HornLoop loop = HornLoop.parse("38393:40978");
		assertNotNull(loop);
		for (int offset = 9600; offset < 40978; offset++) {
			final int release = loop.releaseOffset(offset);
			assertTrue(release >= 38393 && release < 40978);
			assertEquals(0, (release - offset) % 2585);
		}
		assertEquals(45831, loop.releaseOffset(45831));
	}

	@Test
	void refreshesNeverRestartPlayback() {
		final HornLoop loop = HornLoop.parse("18000:21000");
		assertNotNull(loop);
		final AtomicInteger calls = new AtomicInteger();
		loop.bind(calls::incrementAndGet);
		loop.setHeld(false);
		assertEquals(0, calls.get());
		for (int i = 0; i < 100; i++) loop.setHeld(true);
		assertEquals(1, calls.get());
		loop.setHeld(false);
		assertEquals(2, calls.get());
	}
}
