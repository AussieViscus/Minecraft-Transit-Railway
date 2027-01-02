package org.mtr.mod.resource;

import org.mtr.core.data.Vehicle;
import org.mtr.mapping.mapper.GraphicsHolder;

public enum CabControl {
	NONE, POWER_BRAKE_LEVER, EMERGENCY_BRAKE_BUTTON, POWER_BRAKE_LEVER_REVERSED,
	COMENG_POWER_HANDLE, COMENG_BRAKE_HANDLE, SPEEDOMETER_160, XT2_EMERGENCY_BUTTON;

	void apply(GraphicsHolder graphicsHolder, int notch, double speedKmh) {
		switch (this) {
			case POWER_BRAKE_LEVER:
			case POWER_BRAKE_LEVER_REVERSED:
				graphicsHolder.rotateXDegrees(getLeverAngleDegrees(notch));
				break;
			case COMENG_POWER_HANDLE:
			case COMENG_BRAKE_HANDLE:
				graphicsHolder.rotateYDegrees(getHandleAngleDegrees(notch));
				break;
			case SPEEDOMETER_160:
				// Seen from the seat, the local Z axis points through the windscreen.
				graphicsHolder.rotateZDegrees(-getSpeedAngleDegrees(speedKmh));
				break;
			case EMERGENCY_BRAKE_BUTTON:
				if (notch < -Vehicle.MAX_POWER_LEVEL) {
					// The vehicle renderer uses a downward local Y axis.
					graphicsHolder.translate(0, 0.024, 0);
				}
				break;
			case XT2_EMERGENCY_BUTTON:
				// On the XT2 the mushroom faces back from the inclined radio
				// wing. Move it along the spindle, in the rotated cab frame.
				if (notch < -Vehicle.MAX_POWER_LEVEL) {
					graphicsHolder.translate(-0.015, 0, -0.01875);
				}
				break;
		}
	}

	// The Comeng desk has independent horizontal controllers. Each returns to
	// its rest position when the other half of MTR's combined control is in use.
	float getHandleAngleDegrees(int notch) {
		if (this == COMENG_POWER_HANDLE) {
			return -47F * Math.min(Vehicle.MAX_POWER_LEVEL, Math.max(0, notch)) / Vehicle.MAX_POWER_LEVEL;
		} else if (this == COMENG_BRAKE_HANDLE) {
			return 57F * Math.max(-Vehicle.MAX_POWER_LEVEL - 1, Math.min(0, notch)) / (Vehicle.MAX_POWER_LEVEL + 1);
		}
		return 0;
	}

	static float getSpeedAngleDegrees(double speedKmh) {
		return (float) (Math.min(160, Math.abs(speedKmh)) * 260 / 160 - 130);
	}

	float getLeverAngleDegrees(int notch) {
		if (this != POWER_BRAKE_LEVER && this != POWER_BRAKE_LEVER_REVERSED) {
			return 0;
		}
		// P5/B5 is the HUD's 100% mark. Keep travel for P6/P7, B6/B7
		// and the emergency detent one notch beyond maximum service braking.
		final int detent = Math.max(-Vehicle.MAX_POWER_LEVEL - 1, Math.min(Vehicle.MAX_POWER_LEVEL, notch));
		// VLocity and X'Trapolis 2.0 pull towards the driver for power.
		// The original direction remains available for existing HCMT resources.
		return (this == POWER_BRAKE_LEVER_REVERSED ? -25F : 25F) * detent / Vehicle.POWER_LEVEL_RATIO;
	}
}
