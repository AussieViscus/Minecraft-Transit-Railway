package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CabControlTest {

	@Test
	void vlocityPullsBackForPowerAndPushesForwardForBraking() {
		assertEquals(0, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(0), 1E-6);
		assertEquals(-25, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(5));
		assertEquals(-35, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(7));
		assertEquals(35, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(-7));
		assertEquals(40, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(-8));
		for (int notch = 1; notch <= 7; notch++) {
			// RenderVehicles inverts X/Y around the native X rotation. A grip
			// above the pivot therefore moves toward the driver (+physical Z)
			// for a negative native angle, including in the reversed cab frame.
			assertTrue(-Math.sin(Math.toRadians(CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(notch))) > 0);
			assertTrue(-Math.sin(Math.toRadians(CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(-notch))) < 0);
		}
	}

	@Test
	void existingHcmtDirectionAndEmergencyTravelArePreserved() {
		assertEquals(25, CabControl.POWER_BRAKE_LEVER.getLeverAngleDegrees(5));
		assertEquals(35, CabControl.POWER_BRAKE_LEVER.getLeverAngleDegrees(7));
		assertEquals(-40, CabControl.POWER_BRAKE_LEVER.getLeverAngleDegrees(-8));
		assertEquals(-35, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(Integer.MAX_VALUE));
		assertEquals(40, CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(Integer.MIN_VALUE));
		for (int notch = -8; notch <= 7; notch++) {
			assertEquals(-CabControl.POWER_BRAKE_LEVER.getLeverAngleDegrees(notch), CabControl.POWER_BRAKE_LEVER_REVERSED.getLeverAngleDegrees(notch));
		}
	}
}
