package org.mtr.mod.render;

import org.mtr.core.tool.Vector;

/** Rigid mating faces with a sliding shank behind each head. */
final class CouplingPose {

	// Distance from the mating plane back to the drawbar pivot in the car.
	static final double PIVOT = 0.83;
	final Vector origin;
	final double yaw;
	final double pitch;

	CouplingPose(Vector car, double yaw, double pitch, double face, Vector adjacent, double otherYaw, double otherPitch, double otherFace) {
		final double sign = Math.signum(face);
		final Vector a = pivot(car, yaw, pitch, face);
		final Vector b = pivot(adjacent, otherYaw, otherPitch, otherFace);
		// End 1 looks towards decreasing car numbers, end 2 towards
		// increasing numbers. Both halves must use the same frame.
		final double dx = sign * (b.x - a.x);
		final double dy = sign * (b.y - a.y);
		final double dz = sign * (b.z - a.z);
		this.yaw = Math.atan2(dx, dz);
		this.pitch = Math.atan2(dy, Math.hypot(dx, dz));
		origin = Vector.getAverage(a, b).add(new Vector(0, 0, -face).rotateX(this.pitch).rotateY(this.yaw));
	}

	private static Vector pivot(Vector car, double yaw, double pitch, double face) {
		return car.add(new Vector(0, 0, face - Math.copySign(PIVOT, face)).rotateX(pitch).rotateY(yaw));
	}
}
