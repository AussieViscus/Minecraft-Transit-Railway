package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CouplingPoseTest {

	private static final double HALF = 24.935 / 2;

	@Test
	void straightTrackKeepsBodyAlignmentAndEndPadding() {
		final Vector a = new Vector(6, 0, 4);
		final Vector b = new Vector(6, 0, 4 + HALF + 11.25);
		final CouplingPose first = new CouplingPose(a, 0, 0, HALF, b, 0, 0, -11.25);
		final CouplingPose second = new CouplingPose(b, 0, 0, -11.25, a, 0, 0, HALF);
		samePoint(a, first.origin);
		samePoint(b, second.origin);
		assertEquals(0, first.yaw, 1E-9);
		assertEquals(0, second.pitch, 1E-9);
	}

	@Test
	void facesStayTogetherOnCurvesAndVerticalTransitions() {
		final Vector a = new Vector(-128.5, 82.4, -433.6);
		final Vector b = a.add(0.03, 0.09, 24.79);
		for (double bend : new double[]{-0.31, -0.16, 0, 0.16, 0.31}) {
			for (double grade : new double[]{-0.03, 0, 0.04}) {
				final CouplingPose front = new CouplingPose(a, -bend, 0, HALF, b, bend, grade, -HALF);
				final CouplingPose rear = new CouplingPose(b, bend, grade, -HALF, a, -bend, 0, HALF);
				for (double x : new double[]{-0.26, 0, 0.26}) {
					for (double height : new double[]{0.89, 1.04, 1.2}) {
						samePoint(front.origin.add(new Vector(x, height, HALF).rotateX(front.pitch).rotateY(front.yaw)),
								rear.origin.add(new Vector(x, height, -HALF).rotateX(rear.pitch).rotateY(rear.yaw)));
					}
				}
			}
		}
	}

	private static void samePoint(Vector a, Vector b) {
		assertEquals(a.x, b.x, 1E-9);
		assertEquals(a.y, b.y, 1E-9);
		assertEquals(a.z, b.z, 1E-9);
	}
}
