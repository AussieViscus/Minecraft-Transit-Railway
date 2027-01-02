package org.mtr.mod.data;

import org.mtr.core.data.Vehicle;
import org.mtr.core.tool.Vector;
import org.mtr.mixin.signal.VehicleSchemaAccessor;
import org.mtr.mod.client.DriverSeat;

/** A distant listener needs just the emitting cab, even outside vehicle
 * tracking range. Speed is in blocks per millisecond, as in the simulator. */
public final class HornCab {
	public final String model;
	public final Vector position, velocity;

	public HornCab(String model, Vector position, Vector velocity) {
		this.model = model;
		this.position = position;
		this.velocity = velocity;
	}

	public static HornCab capture(Vehicle train, int car) {
		final var carriage = train.getVehicleCarsAndPositions().get(car);
		final String model = carriage.left().getVehicleId();
		final DriverSeat seat = DriverSeat.forCar(model);
		final var first = carriage.right().get(0);
		final Vector a = Vector.getAverage(first.left(), first.right());
		final Vector position;
		if (carriage.right().size() == 1) {
			position = a.add(0, 2, 0);
		} else {
			final var last = carriage.right().get(1);
			final Vector b = Vector.getAverage(last.left(), last.right());
			final double span = carriage.left().getBogie2Position() - carriage.left().getBogie1Position();
			final double fraction = span == 0 ? 0.5 : ((seat == null ? 0 : seat.hornPosition()) - carriage.left().getBogie1Position()) / span;
			position = a.add((b.x - a.x) * fraction, 2 + (b.y - a.y) * fraction, (b.z - a.z) * fraction);
		}
		// The bogie tangent points in model space, even after reversing.
		final double x = first.left().x - first.right().x, y = first.left().y - first.right().y, z = first.left().z - first.right().z;
		final double length = Math.sqrt(x * x + y * y + z * z);
		final double scale = length == 0 ? 0 : ((VehicleSchemaAccessor) train).mtr$getSpeed() * (train.getReversed() ? -1 : 1) / length;
		return new HornCab(model, position, new Vector(x * scale, y * scale, z * scale));
	}

	public boolean within(double x, double y, double z, int range) {
		final double dx = x - position.x, dy = y - position.y, dz = z - position.z;
		return dx * dx + dy * dy + dz * dz <= (double) range * range;
	}

	/** Hold refreshes supply a new snapshot. Bound extrapolation if one is lost. */
	public Vector at(long elapsedMillis) {
		final long t = Math.max(0, Math.min(1600, elapsedMillis));
		return position.add(velocity.x * t, velocity.y * t, velocity.z * t);
	}
}
