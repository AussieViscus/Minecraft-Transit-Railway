package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.Direction;
import org.mtr.mod.data.XTrapolis200;
import org.mtr.mod.structure.PlatformSettings.Screens;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;

/** A level rectangle, inclusive of both marker blocks. Only the simulator
 * thread reads the rails. The resulting plan contains no live rail data. */
public final class PlatformPlan {
	public enum Failure { LEVEL, CORNERS, SIZE, NO_RAIL, AMBIGUOUS, CROSSING, NO_DOORS }

	public static final int MAX_TILES = 16384;
	public static final int MAX_LENGTH = 2048;
	private static final int OFFSET = 2;

	public final int minX, minZ, maxX, maxZ, y;
	public final PlatformSettings settings;
	private final int firstX, firstZ;
	private boolean alongX;
	private final Map<Direction, Map<Integer, Integer>> doors = new EnumMap<>(Direction.class);
	@Nullable public final Failure failure;

	public PlatformPlan(Position first, Position second, PlatformSettings settings, Iterable<Rail> rails) {
		this.settings = settings;
		firstX = (int) first.getX();
		firstZ = (int) first.getZ();
		minX = Math.min(firstX, (int) second.getX());
		maxX = Math.max(firstX, (int) second.getX());
		minZ = Math.min(firstZ, (int) second.getZ());
		maxZ = Math.max(firstZ, (int) second.getZ());
		y = (int) first.getY();
		if (first.getY() != second.getY()) {
			failure = Failure.LEVEL;
		} else if (minX == maxX || minZ == maxZ) {
			failure = Failure.CORNERS;
		} else if (maxX - minX >= MAX_LENGTH || maxZ - minZ >= MAX_LENGTH || (long) (maxX - minX + 1) * (maxZ - minZ + 1) > MAX_TILES) {
			failure = Failure.SIZE;
		} else {
			failure = survey(rails);
		}
	}

	@Nullable
	private Failure survey(Iterable<Rail> rails) {
		final Map<Direction, Rail> tracks = new EnumMap<>(Direction.class);
		for (final Rail rail : rails) {
			final RailMath math = rail.railMath;
			if (math.maxX < minX - OFFSET || math.minX > maxX + OFFSET || math.maxZ < minZ - OFFSET || math.minZ > maxZ + OFFSET ||
					math.maxY < y || math.minY > y + 1 || rail.getTransportMode() != TransportMode.TRAIN || !rail.isValid()) continue;
			// Between nodes the track has no Minecraft blocks to detect.
			if (math.maxX >= minX - 1 && math.minX <= maxX + 1 && math.maxZ >= minZ - 1 && math.minZ <= maxZ + 1 && crosses(math)) return Failure.CROSSING;
			final Position a = rail.getPosition1(), b = rail.getPosition2();
			if (a.getY() != y || b.getY() != y) continue;
			final Direction facing;
			if (a.getX() == b.getX() && (a.getX() == minX - OFFSET || a.getX() == maxX + OFFSET) && alongside(math, a.getZ(), b.getZ(), minZ, maxZ)) {
				facing = a.getX() < minX ? Direction.WEST : Direction.EAST;
			} else if (a.getZ() == b.getZ() && (a.getZ() == minZ - OFFSET || a.getZ() == maxZ + OFFSET) && alongside(math, a.getX(), b.getX(), minX, maxX)) {
				facing = a.getZ() < minZ ? Direction.NORTH : Direction.SOUTH;
			} else continue;
			final Rail previous = tracks.get(facing);
			if (previous == null || rail.isPlatform()) {
				if (settings.screens != Screens.NONE && previous != null && previous.isPlatform()) return Failure.AMBIGUOUS;
				tracks.put(facing, rail);
			}
		}
		if (tracks.isEmpty()) return Failure.NO_RAIL;
		alongX = tracks.containsKey(Direction.NORTH) || tracks.containsKey(Direction.SOUTH);
		if (alongX && (tracks.containsKey(Direction.WEST) || tracks.containsKey(Direction.EAST))) return Failure.AMBIGUOUS;
		if (settings.screens != Screens.NONE) {
			final Direction first = edgeFacing(firstX, firstZ);
			if (first == null || !addDoors(first, tracks.get(first))) return Failure.NO_DOORS;
			if (!settings.singleSided && !addDoors(first.getOpposite(), tracks.get(first.getOpposite()))) return Failure.NO_DOORS;
		}
		return null;
	}

	// MTR stops the head at the exit node of a platform rail. Where only
	// ordinary track has been laid, use the selected end of the deck.
	private boolean addDoors(Direction facing, @Nullable Rail rail) {
		final int min = alongX ? minX : minZ, max = alongX ? maxX : maxZ;
		final int right = facing == Direction.NORTH || facing == Direction.EAST ? 1 : -1;
		final int travel = settings.screens.towardsRight() ? right : -right;
		int stop = travel > 0 ? max : min;
		if (rail != null && rail.isPlatform()) {
			final Position a = rail.getPosition1(), b = rail.getPosition2();
			final Position end = travel > 0 ? Position.getMax(a, b) : Position.getMin(a, b);
			stop = (int) (alongX ? end.getX() : end.getZ());
		}
		final Map<Integer, Integer> row = new HashMap<>();
		final boolean xt2 = settings.screens.isXTrapolis200();
		// Fit the second six-car unit only on a full double-length deck.
		final int usable = (travel > 0 ? stop - min : max - stop) + 1;
		final int count = xt2 ? XTrapolis200.DOORS * (usable >= 2 * XTrapolis200.LENGTH ? 2 : 1) : HcmtDoors.COUNT;
		for (int i = 0; i < count; i++) {
			final double centre = stop - travel * (xt2 ? XTrapolis200.doorDistance(i) : HcmtDoors.distance(i));
			final int column = (int) Math.round(centre);
			// Leave room for the two jambs. Store the fractional offset in
			// sixteenths relative to the passenger's right.
			if (column > min && column < max) row.put(column, (int) Math.round((centre - column) * right * 16));
		}
		doors.put(facing, row);
		return !row.isEmpty();
	}

	@Nullable
	public Integer doorShift(Direction facing, int x, int z) {
		final Map<Integer, Integer> row = doors.get(facing);
		return row == null ? null : row.get(alongX ? x : z);
	}

	public int doorCount() {
		int count = 0;
		for (final Map<Integer, Integer> row : doors.values()) count += row.size();
		return count;
	}

	// A rail may span several platforms, or a platform may span several
	// rail segments. Equal arc and chord lengths exclude curved sections.
	private static boolean alongside(RailMath math, long a, long b, int min, int max) {
		return Math.abs(math.getLength() - Math.abs(a - b)) < 1E-5 && Math.max(a, b) > min && Math.min(a, b) < max;
	}

	private boolean crosses(RailMath math) {
		final double length = math.getLength();
		for (double d = 0; ; d = Math.min(length, d + 0.5)) {
			final Vector point = math.getPosition(d, false);
			final double distance = Math.max(Math.max(minX - point.x, point.x - (maxX + 1)), Math.max(minZ - point.z, point.z - (maxZ + 1)));
			if (distance < 1 && point.y >= y - 0.5 && point.y < y + 1.5) return true;
			if (d >= length) return false;
			d += Math.max(0, distance - 2);
		}
	}

	public int length() {
		return alongX ? maxX - minX + 1 : maxZ - minZ + 1;
	}

	public int width() {
		return alongX ? maxZ - minZ + 1 : maxX - minX + 1;
	}

	/** Null denotes infill. Each coping faces away from the deck. */
	@Nullable
	public Direction edgeFacing(int x, int z) {
		if (alongX) {
			if (settings.singleSided && z != firstZ) return null;
			if (z == minZ) return Direction.NORTH;
			if (z == maxZ) return Direction.SOUTH;
		} else {
			if (settings.singleSided && x != firstX) return null;
			if (x == minX) return Direction.WEST;
			if (x == maxX) return Direction.EAST;
		}
		return null;
	}
}
