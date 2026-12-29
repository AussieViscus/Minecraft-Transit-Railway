package org.mtr.mod.sound;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.sound.TractionMix.Cue.*;

class TractionMixTest {
	private static final float DT = 0.05F;

	@Test
	void threeWayBlendKeepsTheRailBedLevelAcrossNotches() {
		final TractionMix mix = new TractionMix(0.12F);
		for (int i = 0; i < 300; i++) {
			mix.update(48, i < 100 ? 1 : i < 200 ? 0 : -1, DT, true);
			assertEquals(1, mix.power + mix.coast + mix.brake, 0.00001);
			if (i == 99) assertEquals(1, mix.power, 0.00001);
			if (i == 199) assertEquals(1, mix.coast, 0.00001);
		}
		assertEquals(1, mix.brake, 0.00001);
	}

	@Test
	void gapsBetweenSpeedSamplesDoNotPulseTheMixer() {
		final TractionMix mix = new TractionMix(0.12F);
		for (int i = 0; i < 500; i++) {
			mix.update(20 + i * 0.01F, i % 5 == 0 ? 0.00001F : 0, 0.015F, true);
			assertEquals(1, mix.power, 0.0001);
		}
	}

	@Test
	void timeConstantIndependentOfFrameRate() {
		for (int n : new int[]{5, 20, 60, 144, 240}) {
			final TractionMix mix = new TractionMix(0.22F);
			mix.update(44, 0, 0, true);
			for (int i = 0; i < n; i++) mix.update(44, 1, 1F / n, true);
			assertEquals(Math.exp(-1 / 0.22), mix.coast, 0.00001);
		}
	}

	@Test
	void cuesAreEdgeTriggeredWithHysteresisAndNoSpawnThump() {
		final TractionMix mix = new TractionMix(0.12F);
		assertEquals(NONE, mix.update(0, 0, DT, true));
		assertEquals(NONE, mix.update(0.2F, 0.1F, DT, true));
		assertEquals(START, mix.update(0.4F, 0.1F, DT, true));
		assertEquals(NONE, mix.update(10, 0.1F, DT, true));
		assertEquals(APPLY, mix.update(9, -0.1F, DT, true));
		for (int i = 0; i < 5; i++) assertEquals(NONE, mix.update(9, 0, DT, true));
		assertEquals(NONE, mix.update(8, -0.1F, DT, true));
		assertEquals(STOP, mix.update(0.04F, -0.1F, DT, true));
		assertEquals(NONE, mix.update(0, 0, DT, true));
		assertEquals(NONE, mix.update(55, 0.1F, DT, true));
		assertEquals(NONE, mix.update(0, 0, DT, false));
		assertEquals(NONE, new TractionMix(0.15F).update(49, -0.1F, DT, true));
	}

	@Test
	void silentCurvesDoNotPullAnAudiblePitchToIdle() {
		assertEquals(1.57F, TractionMix.pitch(0.9F, 0, 0, 1.57F, 0.5F, 0.5F), 1E-5);
		assertEquals(1.25F, TractionMix.pitch(0.1F, 0.3F, 0, 2, 1, 0.5F), 1E-5);
		assertEquals(1, TractionMix.pitch(0, 0, 0, 0, 0, 0));
		assertEquals(0.5F, TractionMix.pitch(1, 0, 0, 0, 0, 0));
		assertEquals(2, TractionMix.pitch(1, 0, 0, 3, 0, 0));
	}

	@Test
	void ordinaryBve5TablesStillUseSparseLinearInterpolation() {
		final BveMotorData5.FloatSplines curves = new BveMotorData5.FloatSplines("BVEts Motor Noise Table 0.01\n# ignore\n0,0,2\n20,1,\n40,0,0\n");
		assertEquals(0.5F, curves.getValue(0, 10));
		assertEquals(1, curves.getValue(1, 20));
		assertEquals(2, curves.getValue(1, -5));
		assertEquals(0, curves.getValue(1, 100));
		assertEquals(0, curves.getValue(2, 10));
	}
}
