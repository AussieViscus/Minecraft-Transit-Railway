package org.mtr.mod.screen;

final class TrainSpeedSlider {

	static final int MAX_VALUE = 500;

	private final double originalSpeed;
	private final int initialValue;

	TrainSpeedSlider(double metersPerMillisecond) {
		originalSpeed = Double.isFinite(metersPerMillisecond) && metersPerMillisecond > 0 ? metersPerMillisecond : 0;
		initialValue = originalSpeed == 0 ? 0 : (int) Math.min(MAX_VALUE, Math.max(1, Math.round(originalSpeed * 3600)));
	}

	int getInitialValue() {
		return initialValue;
	}

	double getSpeed(int value) {
		final int selectedValue = Math.max(0, Math.min(MAX_VALUE, value));
		// Opening an existing siding must not round a custom limit or cap it at the slider's maximum.
		return selectedValue == initialValue ? originalSpeed : selectedValue / 3600D;
	}

	double getKilometersPerHour(int value) {
		return getSpeed(value) * 3600;
	}
}
