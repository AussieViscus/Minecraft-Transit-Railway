package org.mtr.mod.resource;

import org.mtr.core.data.Vehicle;
import org.mtr.mapping.mapper.GraphicsHolder;

public enum CabControl {
	NONE, POWER_BRAKE_LEVER, EMERGENCY_BRAKE_BUTTON, POWER_BRAKE_LEVER_REVERSED;

	void apply(GraphicsHolder graphicsHolder, int notch) {
		switch (this) {
			case POWER_BRAKE_LEVER:
			case POWER_BRAKE_LEVER_REVERSED:
				graphicsHolder.rotateXDegrees(getLeverAngleDegrees(notch));
				break;
			case EMERGENCY_BRAKE_BUTTON:
				if (notch < -Vehicle.MAX_POWER_LEVEL) {
					// The vehicle renderer uses a downward local Y axis.
					graphicsHolder.translate(0, 0.024, 0);
				}
				break;
		}
	}

	float getLeverAngleDegrees(int notch) {
		if (this != POWER_BRAKE_LEVER && this != POWER_BRAKE_LEVER_REVERSED) {
			return 0;
		}
		// P5/B5 is the HUD's 100% mark. Keep travel for P6/P7, B6/B7
		// and the emergency detent one notch beyond maximum service braking.
		final int detent = Math.max(-Vehicle.MAX_POWER_LEVEL - 1, Math.min(Vehicle.MAX_POWER_LEVEL, notch));
		// VLocity's master controller is pulled toward the driver for power.
		// The original direction remains available for existing HCMT resources.
		return (this == POWER_BRAKE_LEVER_REVERSED ? -25F : 25F) * detent / Vehicle.POWER_LEVEL_RATIO;
	}
}
