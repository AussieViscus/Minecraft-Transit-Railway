package org.mtr.mod.block;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.block.SignalMount.Kind;
import org.mtr.mod.structure.StructureSpan.Frame;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SignalMountTest {
	@Test
	void facesFollowTheBeamWhilePostsAndWallsUseTheSelectedDirection() {
		for (double degrees = -180; degrees < 180; degrees += 0.375) {
			final double angle = Math.toRadians(degrees);
			final Frame frame = new Frame(0, new Vector(0, 0, 0), Math.cos(angle), Math.sin(angle), 0, 0);
			for (Kind kind : Kind.values()) {
				assertEquals(0, Math.IEEEremainder(kind.yaw(frame, (float) degrees + 7) - degrees, 360), 0.0001);
				final double expected = kind == Kind.GANTRY_FACE ? degrees : degrees + 180;
				assertEquals(0, Math.IEEEremainder(kind.yaw(frame, (float) degrees - 167) - expected, 360), 0.0001);
			}
		}
	}
}
