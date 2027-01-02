package org.mtr.core.data;

import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.WriterBase;

/** Immutable performance for one departure. The existing siding rates apply
 * at rest. Three optional rows use km/h and m/s² in saves and in the editor.
 * All simulation methods take metres and milliseconds. */
public final class TrainPerformance {

	public static final int ROWS = 3;
	private static final String KEY = "speedCurve";
	private final double acceleration, brake;
	private final double[] speed, traction, braking, distance;

	public TrainPerformance(double acceleration, double brake, double... points) {
		this.acceleration = acceleration;
		this.brake = brake;
		if (!valid(points)) throw new IllegalArgumentException("Invalid speed curve");
		if (points == null || points.length == 0) {
			speed = traction = braking = distance = null;
			return;
		}
		speed = new double[ROWS + 1];
		traction = new double[ROWS + 1];
		braking = new double[ROWS + 1];
		distance = new double[ROWS + 1];
		traction[0] = 1 / acceleration;
		braking[0] = 1 / brake;
		for (int i = 1; i <= ROWS; i++) {
			speed[i] = points[3 * i - 3] / 3600;
			traction[i] = 1E6 / points[3 * i - 2];
			braking[i] = 1E6 / points[3 * i - 1];
			distance[i] = integral(i - 1, speed[i]);
		}
	}

	public static boolean valid(double[] points) {
		if (points == null || points.length == 0) return true;
		if (points.length != ROWS * 3) return false;
		for (int i = 0; i < points.length; i += 3) {
			if (!(points[i] > (i == 0 ? 0 : points[i - 3]) && points[i] <= 1000 && points[i] == Math.rint(points[i]))) return false;
			for (int j = i + 1; j <= i + 2; j++) {
				if (!(points[j] >= 0.01 && points[j] <= 20)) return false;
			}
		}
		return true;
	}

	static double[] read(ReaderBase reader, double[] previous) {
		final double[] values = new double[ROWS * 3];
		final int[] count = {-1};
		reader.iterateDoubleArray(KEY, () -> count[0] = 0, value -> {
			if (count[0] < values.length) values[count[0]] = value;
			count[0]++;
		});
		if (count[0] == -1) return previous;
		return count[0] == values.length && valid(values) ? values : new double[0];
	}

	static void write(WriterBase writer, double[] points) {
		final WriterBase.Array array = writer.writeArray(KEY);
		for (double value : points) array.writeDouble(value);
	}

	public boolean scaled() {
		return speed != null;
	}

	public double acceleration(double v) {
		return scaled() ? rate(traction, v) : acceleration;
	}

	public double deceleration(double v) {
		return scaled() ? rate(braking, v) : brake;
	}

	private int interval(double v) {
		int i = 0;
		while (i < ROWS && v >= speed[i + 1]) i++;
		return i;
	}

	// Smoothstep on reciprocal rates gives continuous values and slopes at
	// every join, with no overshoot, and an exact integral for brake planning.
	private double rate(double[] inverse, double v) {
		if (v <= 0) return 1 / inverse[0];
		final int i = interval(v);
		if (i == ROWS) return 1 / inverse[i];
		final double t = (v - speed[i]) / (speed[i + 1] - speed[i]);
		return 1 / (inverse[i] + (inverse[i + 1] - inverse[i]) * t * t * (3 - 2 * t));
	}

	// Integral of v / b(v) from zero to v. Cache all completed intervals.
	private double integral(int i, double v) {
		final double start = speed[i];
		final double constant = distance[i] + 0.5 * (v * v - start * start) * braking[i];
		if (i == ROWS) return constant;
		final double width = speed[i + 1] - start;
		final double t = (v - start) / width;
		return constant + (braking[i + 1] - braking[i]) * width * t * t * t *
				(start * (1 - 0.5 * t) + width * t * (0.75 - 0.4 * t));
	}

	public double stoppingDistance(double v) {
		return scaled() ? integral(interval(v), v) : 0.5 * v * v / brake;
	}

	public double brakingDistance(double from, double to) {
		return scaled() ? stoppingDistance(from) - stoppingDistance(to) : 0.5 * (from * from - to * to) / brake;
	}

	// Midpoint integration accounts for the change in effort during a tick.
	double brakeForStop(double v, long millis, double factor) {
		final double step = millis * factor;
		final double mid = Math.max(0, v - 0.5 * step * deceleration(v));
		return Math.max(0, v - step * deceleration(mid));
	}

	public double brakingSpeed(double remaining) {
		if (remaining <= 0) return 0;
		if (!scaled()) return Math.sqrt(2 * brake * remaining);
		if (remaining >= distance[ROWS]) return Math.sqrt(speed[ROWS] * speed[ROWS] + 2 * (remaining - distance[ROWS]) / braking[ROWS]);
		double low = 0, high = speed[ROWS];
		for (int i = 0; i < 32; i++) {
			final double mid = (low + high) / 2;
			if (stoppingDistance(mid) < remaining) low = mid;
			else high = mid;
		}
		return low;
	}
}
