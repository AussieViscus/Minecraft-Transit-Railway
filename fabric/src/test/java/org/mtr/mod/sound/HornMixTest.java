package org.mtr.mod.sound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HornMixTest {
	@Test
	void onlyTheEmittingTrainsMotorsFadeAndASecondBlastRestoresTheMix() {
		final HornMix mix = new HornMix(), otherTrain = new HornMix();
		assertEquals(1, mix.motorGain(0));
		mix.sounding(100);
		final float held = mix.motorGain(150);
		assertEquals(held, mix.motorGain(100));
		assertTrue(held > 0 && held < 0.3F);
		for (int t = 150; t <= 90000; t += 50) {
			mix.sounding(t);
			assertEquals(held, mix.motorGain(t), 1E-6);
			assertEquals(1, otherTrain.motorGain(t));
		}
		final float recovering = mix.motorGain(90300);
		assertTrue(recovering > held && recovering < 1);
		mix.sounding(90300);
		assertEquals(held, mix.motorGain(90300));
		assertEquals(held, mix.motorGain(90400), 1E-6);
		assertEquals(1, mix.motorGain(90800));
	}
}
