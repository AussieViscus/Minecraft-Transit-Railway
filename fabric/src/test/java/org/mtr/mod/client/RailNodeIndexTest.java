package org.mtr.mod.client;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.*;

class RailNodeIndexTest {

	@Test
	void signalRevisionsTrackEditsAndReplacementBeforeAnyPaletteScan() {
		final IntFunction<int[]> scanner = sectionY -> fail("A revision lookup scanned a section");
		final RailNodeIndex index = new RailNodeIndex(-1, 2, scanner);
		final Object initial = index.getRevision();
		assertSame(initial, index.getRevision());
		index.invalidate(0);
		final Object edited = index.getRevision();
		assertNotSame(initial, edited);
		assertSame(edited, index.getRevision());
		assertNotSame(edited, new RailNodeIndex(-1, 2, scanner).getRevision());
	}

	@Test
	void emptyAndPopulatedSectionsAreScannedOnceUntilEdited() {
		final AtomicInteger scans = new AtomicInteger();
		final boolean[] hasNode = {false};
		final IntFunction<int[]> scanner = sectionY -> {
			scans.incrementAndGet();
			return RailNodeIndex.scan((x, y, z) -> hasNode[0] && x == 2 && y == 15 && z == 7);
		};

		final RailNodeIndex index = new RailNodeIndex(-1, 2, scanner);
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(-2));
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(1));
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(-1));
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(0));
		for (int frame = 0; frame < 60; frame++) {
			assertSame(RailNodeIndex.EMPTY, index.getOrBuild(-1));
		}
		assertEquals(2, scans.get());

		hasNode[0] = true;
		index.invalidate(-1);
		final int[] populated = index.getOrBuild(-1);
		assertArrayEquals(new int[]{0xF72}, populated);
		assertSame(populated, index.getOrBuild(-1));
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(0));
		assertEquals(3, scans.get());

		hasNode[0] = false;
		index.invalidate(-1);
		assertSame(RailNodeIndex.EMPTY, index.getOrBuild(-1));
		assertEquals(4, scans.get());
	}

	@Test
	void nearbyNodesMatchTheInclusiveCubeAcrossChunkAndSectionEdges() {
		final Set<String> expected = new HashSet<>();
		final int centerX = -1, centerY = -16, centerZ = 17;
		final int radius = 16;
		for (int x = centerX - radius; x <= centerX + radius; x++) {
			for (int y = centerY - radius; y <= centerY + radius; y++) {
				for (int z = centerZ - radius; z <= centerZ + radius; z++) {
					if (loaded(x >> 4, z >> 4) && hasNode(x, y, z)) {
						expected.add(key(x, y, z));
					}
				}
			}
		}
		final Map<String, RailNodeIndex> indexes = new HashMap<>();
		final AtomicInteger scans = new AtomicInteger();
		final RailNodeIndex.ChunkLookup chunks = (chunkX, chunkZ) -> {
			if (!loaded(chunkX, chunkZ)) {
				return null;
			}
			final RailNodeIndex index = indexes.computeIfAbsent(chunkX + "," + chunkZ, ignored -> new RailNodeIndex(-4, 24, sectionY -> {
				scans.incrementAndGet();
				return RailNodeIndex.scan((x, y, z) -> hasNode(chunkX * 16 + x, sectionY * 16 + y, chunkZ * 16 + z));
			}));
			return () -> index;
		};

		for (int frame = 0; frame < 2; frame++) {
			final Set<String> actual = new HashSet<>();
			RailNodeIndex.forEachNearby(centerX, centerY, centerZ, radius, chunks, (x, y, z) -> assertTrue(actual.add(key(x, y, z))));
			assertEquals(expected, actual);
			assertTrue(actual.contains(key(-17, -32, 1)));
			assertTrue(actual.contains(key(15, 0, 33)));
			assertEquals(24, scans.get()); // Eight loaded chunks, three sections each.
		}
	}

	private static boolean loaded(int chunkX, int chunkZ) {
		return chunkX != -1 || chunkZ != 1;
	}

	private static boolean hasNode(int x, int y, int z) {
		return (x + y + z) % 11 == 0 || y % 16 == 0 && (x & 15) == 15 && (z & 15) == 1;
	}

	private static String key(int x, int y, int z) {
		return x + "," + y + "," + z;
	}
}
