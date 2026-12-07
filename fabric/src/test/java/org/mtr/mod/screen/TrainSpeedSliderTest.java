package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TrainSpeedSliderTest {

	@Test
	void defaultAndExplicitOneKmhRemainDistinct() {
		final TrainSpeedSlider unset = new TrainSpeedSlider(0);
		final TrainSpeedSlider walkingSpeed = new TrainSpeedSlider(1 / 3600D);
		assertEquals(0, unset.getInitialValue());
		assertEquals(0, unset.getSpeed(unset.getInitialValue()));
		assertEquals(1, walkingSpeed.getInitialValue());
		assertEquals(1 / 3600D, walkingSpeed.getSpeed(walkingSpeed.getInitialValue()));
		assertEquals(1 / 3600D, unset.getSpeed(1));
		assertEquals(0, walkingSpeed.getSpeed(0));
	}

	@Test
	void openingAndClosingPreservesCustomLimitsExactly() {
		for (final double kmh : new double[]{0.5, 115, 115.25, 499.75, 900}) {
			final double original = kmh / 3600D;
			final TrainSpeedSlider slider = new TrainSpeedSlider(original);
			final double saved = slider.getSpeed(slider.getInitialValue());
			assertEquals(original, saved);
			assertEquals(kmh, slider.getKilometersPerHour(slider.getInitialValue()), 1E-10);
			final TrainSpeedSlider reopened = new TrainSpeedSlider(saved);
			assertEquals(original, reopened.getSpeed(reopened.getInitialValue()));
		}
	}

	@Test
	void customFractionalLimitCanBeChangedAndRestored() {
		final TrainSpeedSlider slider = new TrainSpeedSlider(115.25 / 3600D);
		assertEquals(115, slider.getInitialValue());
		assertEquals(120 / 3600D, slider.getSpeed(120));
		assertEquals(120, slider.getKilometersPerHour(120));
		assertEquals(115.25 / 3600D, slider.getSpeed(slider.getInitialValue()));
		assertEquals(0, slider.getSpeed(0));
	}

	@Test
	void limitAboveSliderRangeSurvivesUntilAnotherValueIsSelected() {
		final TrainSpeedSlider slider = new TrainSpeedSlider(900 / 3600D);
		assertEquals(TrainSpeedSlider.MAX_VALUE, slider.getInitialValue());
		assertEquals(900, slider.getKilometersPerHour(slider.getInitialValue()));
		assertEquals(300 / 3600D, slider.getSpeed(300));
	}

	@Test
	void invalidStoredLimitsFallBackToDefault() {
		for (final double invalid : new double[]{-1, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
			final TrainSpeedSlider slider = new TrainSpeedSlider(invalid);
			assertEquals(0, slider.getInitialValue());
			assertEquals(0, slider.getSpeed(slider.getInitialValue()));
		}
	}
}
