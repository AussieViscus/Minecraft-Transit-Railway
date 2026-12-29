package org.mtr.mod.overhead;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;

/** Surveyed contact points between two real clamps. A turnout can follow a
 * curve with no mast in the swept area. The feeder remains on the through
 * road instead of crossing from one side of the junction to the other. */
public final class OverheadWire {
	public static final OverheadWire STRAIGHT = new OverheadWire(false, 0, new long[0]);
	static final int MAX_KNOTS = 64;
	private static final int SCALE = 4096;
	private static final int BITS = 21;
	private static final long MASK = (1L << BITS) - 1;
	private static final int LIMIT = OverheadSupport.MAX_LINK + 24;

	public final boolean branch;
	/** Half the contact separation on exceptionally short reverse curves. */
	public final double spread;
	// Fixed point also makes repeat surveys and NBT round trips comparable.
	private final long[] points;

	private OverheadWire(boolean branch, double spread, long[] points) {
		this.spread = Math.rint(spread * SCALE) / SCALE;
		this.branch = branch;
		this.points = points;
	}

	static OverheadWire between(List<Vector> interior, boolean branch, double spread) {
		if (interior.size() > MAX_KNOTS) throw new IllegalArgumentException("Span too complex");
		if (!branch && interior.isEmpty()) return STRAIGHT;
		final long[] values = new long[interior.size() * 3];
		int i = 0;
		for (Vector point : interior) {
			values[i++] = Math.round(point.x * SCALE);
			values[i++] = Math.round(point.y * SCALE);
			values[i++] = Math.round(point.z * SCALE);
		}
		return new OverheadWire(branch, spread, values);
	}

	public int size() {
		return points.length / 3;
	}

	public Vector knot(int index) {
		final int i = index * 3;
		return new Vector((double) points[i] / SCALE, (double) points[i + 1] / SCALE, (double) points[i + 2] / SCALE);
	}

	public OverheadWire reverse() {
		if (size() < 2) return this;
		final long[] values = new long[points.length];
		for (int i = 0; i < values.length; i += 3) System.arraycopy(points, i, values, values.length - 3 - i, 3);
		return new OverheadWire(branch, spread, values);
	}

	/** One long per bend plus the route flag. Relative to the foot, so a
	 * copied structure does not leave its wires at the old coordinates. */
	public long[] encode(Position foot) {
		final long[] data = new long[size() + 1];
		data[0] = (Math.round(spread * SCALE) << 1) | (branch ? 1 : 0);
		for (int i = 0; i < size(); i++) {
			final long x = points[3 * i] - foot.getX() * SCALE;
			final long y = points[3 * i + 1] - foot.getY() * SCALE;
			final long z = points[3 * i + 2] - foot.getZ() * SCALE;
			data[i + 1] = (x & MASK) | (y & MASK) << BITS | (z & MASK) << (2 * BITS);
		}
		return data;
	}

	@Nullable
	public static OverheadWire decode(Position foot, long[] data) {
		if (data.length < 1 || data.length > MAX_KNOTS + 1 || data[0] < 0 || data[0] > SCALE + 1) return null;
		final long[] values = new long[3 * (data.length - 1)];
		for (int i = 1; i < data.length; i++) {
			long packed = data[i];
			for (int axis = 0; axis < 3; axis++) {
				final long delta = packed << (64 - BITS) >> (64 - BITS);
				if (Math.abs(delta) > LIMIT * SCALE) return null;
				final long origin = axis == 0 ? foot.getX() : axis == 1 ? foot.getY() : foot.getZ();
				values[3 * (i - 1) + axis] = origin * SCALE + delta;
				packed >>>= BITS;
			}
		}
		return new OverheadWire((data[0] & 1) != 0, (double) (data[0] >> 1) / SCALE, values);
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof OverheadWire && ((OverheadWire) other).branch == branch && ((OverheadWire) other).spread == spread && Arrays.equals(points, ((OverheadWire) other).points);
	}

	@Override
	public int hashCode() {
		return 31 * Arrays.hashCode(points) + Boolean.hashCode(branch) + Double.hashCode(spread);
	}
}
