package org.mtr.mod.client;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;

import javax.annotation.Nullable;
import java.util.function.IntFunction;

public final class RailNodeIndex {

	public static final int[] EMPTY = new int[0];
	private final int firstSectionY;
	private final int[][] sections;
	private final IntFunction<int[]> scanner;
	private Object revision;

	public RailNodeIndex(int firstSectionY, int sectionCount, IntFunction<int[]> scanner) {
		this.firstSectionY = firstSectionY;
		this.sections = new int[sectionCount][];
		this.scanner = scanner;
	}

	public int[] getOrBuild(int sectionY) {
		final int index = sectionY - firstSectionY;
		if (index < 0 || index >= sections.length) {
			return EMPTY;
		}
		if (sections[index] == null) {
			sections[index] = scanner.apply(sectionY);
		}
		return sections[index];
	}

	public void invalidate(int sectionY) {
		final int index = sectionY - firstSectionY;
		if (index >= 0 && index < sections.length) {
			sections[index] = null;
			revision = null;
		}
	}

	/** Identifies this chunk's current node membership without retaining the chunk. */
	public Object getRevision() {
		if (revision == null) {
			revision = new Object();
		}
		return revision;
	}

	/** Pack palette coordinates in YZX order, with X in the low four bits. */
	public static int[] scan(NodePredicate predicate) {
		final IntArrayList nodes = new IntArrayList();
		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					if (predicate.isNode(x, y, z)) {
						nodes.add(y << 8 | z << 4 | x);
					}
				}
			}
		}
		return nodes.isEmpty() ? EMPTY : nodes.toIntArray();
	}

	public static void forEachNearby(int centerX, int centerY, int centerZ, int radius, ChunkLookup chunks, NodeConsumer consumer) {
		final int minX = centerX - radius, maxX = centerX + radius;
		final int minY = centerY - radius, maxY = centerY + radius;
		final int minZ = centerZ - radius, maxZ = centerZ + radius;

		for (int chunkX = minX >> 4; chunkX <= maxX >> 4; chunkX++) {
			for (int chunkZ = minZ >> 4; chunkZ <= maxZ >> 4; chunkZ++) {
				final RailNodeChunk chunk = chunks.get(chunkX, chunkZ);
				if (chunk == null) {
					continue;
				}
				for (int sectionY = minY >> 4; sectionY <= maxY >> 4; sectionY++) {
					for (final int local : chunk.mtr$getRailNodes(sectionY)) {
						final int x = (chunkX << 4) + (local & 15);
						final int y = (sectionY << 4) + (local >> 8);
						final int z = (chunkZ << 4) + (local >> 4 & 15);
						if (x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ) {
							consumer.accept(x, y, z);
						}
					}
				}
			}
		}
	}

	@FunctionalInterface
	public interface NodePredicate {
		boolean isNode(int x, int y, int z);
	}

	@FunctionalInterface
	public interface ChunkLookup {
		@Nullable
		RailNodeChunk get(int chunkX, int chunkZ);
	}

	@FunctionalInterface
	public interface NodeConsumer {
		void accept(int x, int y, int z);
	}
}
