package org.mtr.mod.render;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectIterator;
import org.mtr.mapping.holder.Box;
import org.mtr.mapping.holder.Vector3d;

import javax.annotation.Nullable;
import java.util.function.IntFunction;

/** One car's platform and gate matches. Gate entities and their animation values are always live. */
public final class DoorwayCache {

	static final byte OTHER = 1, PLATFORM = 2, GATE = 3, METRO_SCREEN = 4, VR_EDGE = 5, VR_PAVING = 6;
	private static final int[] NO_GATES = new int[0];
	private static final Match[] NO_MATCHES = new Match[0];
	// A large custom doorway must still be searched in full. Limit only the temporary overlap table.
	private static final int MAX_SHARED_CELLS = 4096;
	private static final ThreadLocal<Long2ByteOpenHashMap> SHARED_CELLS = new ThreadLocal<>();
	private final Long2LongOpenHashMap chunkRevisions = new Long2LongOpenHashMap(4);
	private Object model;
	private double x, y, z, yaw, pitch;
	private Match[] matches = NO_MATCHES;

	/** Allocate the bounded scratch table while loading a fleet, before the first platform scan. */
	static void prepareScratch() {
		if (SHARED_CELLS.get() == null) {
			SHARED_CELLS.set(new Long2ByteOpenHashMap(512));
		}
	}

	void prepare(Object model, int count, double x, double y, double z, double yaw, double pitch,
			IntFunction<Bounds> boundsAt, ChunkRevision revisions, BlockLookup blocks) {
		final boolean sameModel = this.model == model && matches.length == count;
		final boolean samePose = sameModel && this.x == x && this.y == y && this.z == z && this.yaw == yaw && this.pitch == pitch;
		final boolean valid = sameModel && currentRevisionsMatch(revisions);
		if (samePose && valid) {
			return;
		}

		if (!sameModel) {
			matches = new Match[count];
		}
		// Publish the model identity only after a complete pass. A failed read can be retried.
		this.model = null;
		this.x = x;
		this.y = y;
		this.z = z;
		this.yaw = yaw;
		this.pitch = pitch;
		chunkRevisions.clear();
		// Minecraft packs block positions into longs. Retain classifications only during this discovery pass.
		prepareScratch();
		final Long2ByteOpenHashMap sharedCells = SHARED_CELLS.get();
		SHARED_CELLS.set(null); // A nested scan must have its own table.
		try {
			for (int i = 0; i < count; i++) {
				final Match previous = matches[i];
				final Bounds bounds = samePose ? previous.bounds : boundsAt.apply(i);
				bounds.recordChunks(chunkRevisions, revisions);
				if (!valid || !bounds.sameCells(previous.bounds) || previous.paving && !bounds.samePaving(previous.bounds)) {
					matches[i] = bounds.findMatches(blocks, sharedCells);
				}
			}
			this.model = model;
		} finally {
			sharedCells.clear();
			SHARED_CELLS.set(sharedCells);
		}
	}

	boolean apply(int index, double opening, GateUpdater updater) {
		final Match match = matches[index];
		if (match.screen) return false;
		for (int i = 0; i < match.gates.length; i += 3) {
			updater.update(match.gates[i], match.gates[i + 1], match.gates[i + 2], opening);
		}
		return match.canOpen;
	}

	boolean hasMetroScreen(int index) {
		return matches[index].screen;
	}

	int deckY(int index) {
		return matches[index].deckY;
	}

	/** Several movement ticks can run between rendered frames. A passenger
	 * can cross the entire narrow threshold in that time. Remember only a
	 * recent approach from the platform, while this exact door is open. */
	@Nullable
	Vector3d crossedDoor(int index, Box door, Vector3d player, boolean open, long now) {
		final Match match = matches[index];
		final Vector3d from = match.approach;
		match.approach = null;
		if (!open || match.deckY == Integer.MIN_VALUE || player.getZMapped() < door.getMinZMapped() || player.getZMapped() > door.getMaxZMapped()) return null;

		// Reflect the left side so X always increases towards the platform.
		final int side = door.getMinXMapped() < 0 ? -1 : 1;
		final double inner = side > 0 ? door.getMinXMapped() : -door.getMaxXMapped();
		final double outer = side > 0 ? door.getMaxXMapped() : -door.getMinXMapped();
		final double x = side * player.getXMapped();
		if (x >= outer && x <= outer + 1 && Math.abs(player.getYMapped() - door.getMaxYMapped()) < 0.25) {
			match.approach = player;
			match.approachTime = now;
		}
		if (from == null || x >= inner || now - match.approachTime > 600 || side * from.getXMapped() - x > 2.5) return null;
		return new Vector3d(side * (inner + outer) / 2, door.getMaxYMapped(), player.getZMapped());
	}

	private boolean currentRevisionsMatch(ChunkRevision revisions) {
		final ObjectIterator<Long2LongMap.Entry> iterator = chunkRevisions.long2LongEntrySet().fastIterator();
		while (iterator.hasNext()) {
			final Long2LongMap.Entry entry = iterator.next();
			final long key = entry.getLongKey();
			if (revisions.get((int) (key >> 32), (int) key) != entry.getLongValue()) {
				return false;
			}
		}
		return true;
	}

	static final class Bounds {
		final double minX, maxX, minY, maxY, minZ, maxZ;

		Bounds(double minX, double maxX, double minY, double maxY, double minZ, double maxZ) {
			this.minX = minX;
			this.maxX = maxX;
			this.minY = minY;
			this.maxY = maxY;
			this.minZ = minZ;
			this.maxZ = maxZ;
		}

		boolean sameCells(Bounds old) {
			return sameAxis(minX, maxX, old.minX, old.maxX) && sameAxis(minY, maxY, old.minY, old.maxY) && sameAxis(minZ, maxZ, old.minZ, old.maxZ);
		}

		// Moving a fraction of a block can change which paving is adjacent even
		// when the larger platform search still samples exactly the same cells.
		private boolean samePaving(Bounds old) {
			return samePavingAxis((minX + maxX) / 2, (old.minX + old.maxX) / 2) &&
					samePavingAxis((minZ + maxZ) / 2, (old.minZ + old.maxZ) / 2);
		}

		private static boolean samePavingAxis(double centre, double previous) {
			return Math.ceil(centre - 1.3) == Math.ceil(previous - 1.3) && floor(centre + 0.3) == floor(previous + 0.3);
		}

		private static boolean adjacent(int block, double centre) {
			// The block centre must be within 0.8 m of the doorway centre.
			return block >= centre - 1.3 && block <= centre + 0.3;
		}

		// The original volume increments doubles before flooring. Near zero this can skip a cell,
		// and a fractional upper endpoint need not be sampled. Compare the actual sequences.
		private static boolean sameAxis(double min, double max, double oldMin, double oldMax) {
			if (min == oldMin && max == oldMax) {
				return true;
			}
			double current = min, previous = oldMin;
			while (current <= max && previous <= oldMax) {
				if (floor(current) != floor(previous)) {
					return false;
				}
				current++;
				previous++;
			}
			return !(current <= max) && !(previous <= oldMax);
		}

		private void recordChunks(Long2LongOpenHashMap captured, ChunkRevision revisions) {
			if (!(minX <= maxX && minY <= maxY && minZ <= maxZ)) {
				return;
			}
			for (int cx = floor(minX) >> 4; cx <= floor(maxX) >> 4; cx++) {
				for (int cz = floor(minZ) >> 4; cz <= floor(maxZ) >> 4; cz++) {
					final long key = (long) cx << 32 | cz & 0xFFFFFFFFL;
					if (!captured.containsKey(key)) {
						captured.put(key, revisions.get(cx, cz));
					}
				}
			}
		}

		private Match findMatches(BlockLookup blocks, Long2ByteOpenHashMap sharedCells) {
			boolean canOpen = false;
			boolean screen = false;
			boolean paving = false;
			int deckY = Integer.MIN_VALUE;
			IntArrayList gates = null;
			for (double checkX = minX; checkX <= maxX; checkX++) {
				final int x = floor(checkX);
				for (double checkY = minY; checkY <= maxY; checkY++) {
					final int y = floor(checkY);
					for (double checkZ = minZ; checkZ <= maxZ; checkZ++) {
						final int z = floor(checkZ);
						final long key = ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | y & 0xFFFL;
						// Unusual custom models can reach outside the range of a packed BlockPos.
						final boolean packable = x >= -33554432 && x < 33554432 && z >= -33554432 && z < 33554432 && y >= -2048 && y < 2048;
						byte type = packable ? sharedCells.get(key) : 0;
						if (type == 0) {
							type = blocks.get(x, y, z);
							if (packable && sharedCells.size() < MAX_SHARED_CELLS) {
								sharedCells.put(key, type);
							}
						}
						if (type == GATE) {
							if (gates == null) {
								gates = new IntArrayList();
							}
							gates.add(x);
							gates.add(y);
							gates.add(z);
						}
						// Only use paving directly beside the doorway. Infill behind
						// an empty edge row must not open doors across the gap.
						paving |= type == VR_PAVING;
						if (type == VR_EDGE || type == VR_PAVING && adjacent(x, (minX + maxX) / 2) && adjacent(z, (minZ + maxZ) / 2)) {
							deckY = y;
							canOpen = true;
						}
						canOpen |= type == GATE || type == PLATFORM;
						screen |= type == METRO_SCREEN;
					}
				}
			}
			return new Match(this, canOpen, screen, paving, deckY, gates == null ? NO_GATES : gates.toIntArray());
		}

		private static int floor(double value) {
			final int truncated = (int) value;
			return value < truncated ? truncated - 1 : truncated;
		}
	}

	private static final class Match {
		final Bounds bounds;
		final boolean canOpen, screen, paving;
		final int deckY;
		final int[] gates;
		@Nullable private Vector3d approach;
		private long approachTime;

		Match(Bounds bounds, boolean canOpen, boolean screen, boolean paving, int deckY, int[] gates) {
			this.bounds = bounds;
			this.canOpen = canOpen;
			this.screen = screen;
			this.paving = paving;
			this.deckY = deckY;
			this.gates = gates;
		}
	}

	@FunctionalInterface
	interface ChunkRevision { long get(int chunkX, int chunkZ); }

	@FunctionalInterface
	interface BlockLookup { byte get(int x, int y, int z); }

	@FunctionalInterface
	interface GateUpdater { void update(int x, int y, int z, double opening); }
}
