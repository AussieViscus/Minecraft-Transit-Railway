package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.Box;
import org.mtr.mapping.holder.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DoorwayCacheTest {

	@Test
	void aMissedFrameCanCrossAnOpenThresholdButCannotPullAnExitingPassengerBack() {
		for (int side : new int[]{-1, 1}) {
			final DoorwayCache cache = new DoorwayCache();
			final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(0.78, 3.07, 62, 67, 0, 3);
			cache.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> 1,
					(x, y, z) -> y == 65 ? DoorwayCache.VR_EDGE : DoorwayCache.OTHER);
			final Box door = new Box(side * 1.3125, 1.41, -0.7, side * 1.9375, 1.43, 0.7);
			final Vector3d platform = new Vector3d(side * 2.1, 1.43, 0);
			final Vector3d inside = new Vector3d(side * 1.1, 1.35, 0);
			assertNull(cache.crossedDoor(0, door, platform, true, 100));
			final Vector3d step = cache.crossedDoor(0, door, inside, true, 300);
			assertNotNull(step);
			assertEquals(side * 1.625, step.getXMapped());
			assertEquals(1.43, step.getYMapped());
			assertNull(cache.crossedDoor(0, door, inside, true, 320));
			assertNull(cache.crossedDoor(0, door, platform, true, 400));
			assertNull(cache.crossedDoor(0, door, inside, false, 600));
			assertNull(cache.crossedDoor(0, door, inside, true, 620));
			assertNull(cache.crossedDoor(0, door, platform, true, 700));
			assertNull(cache.crossedDoor(0, door, new Vector3d(side, 1.43, 0.9), true, 760));
			assertNull(cache.crossedDoor(0, door, new Vector3d(side * 2.1, 0, 0), true, 800));
			assertNull(cache.crossedDoor(0, door, inside, true, 860));
			assertNull(cache.crossedDoor(0, door, platform, true, 900));
			assertNull(cache.crossedDoor(0, door, inside, true, 2000));
		}
	}

	@Test
	void anEmptyRowSeparatesTheDoorFromInfillEvenAfterMovingWithinTheSameCells() {
		final DoorwayCache cache = new DoorwayCache();
		for (double centre : new double[]{1.8, 1.6, 1.9}) {
			final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(centre - 1.2, centre + 1.2, 62, 67, 0, 3);
			cache.prepare(this, 1, centre, 0, 0, 0, 0, i -> bounds, (x, z) -> 1,
					(x, y, z) -> x == 2 && z == 1 && y == 65 ? DoorwayCache.VR_PAVING : DoorwayCache.OTHER);
			assertEquals(centre >= 1.7, cache.apply(0, 1, (x, y, z, value) -> fail()));
			assertEquals(centre >= 1.7 ? 65 : Integer.MIN_VALUE, cache.deckY(0));
		}
	}

	@Test
	void victorianEdgesAndAdjacentPavingRetainTheirDeckHeightButRespectScreens() {
		for (byte type : new byte[]{DoorwayCache.VR_EDGE, DoorwayCache.VR_PAVING}) {
			final DoorwayCache cache = new DoorwayCache();
			final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(0.78, 3.07, 62, 67, 0, 3);
			cache.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> 1,
					(x, y, z) -> x == 2 && z == 1 && y == 65 ? type : DoorwayCache.OTHER);
			assertTrue(cache.apply(0, 1, (x, y, z, value) -> fail()));
			assertEquals(65, cache.deckY(0));
			cache.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> 2,
					(x, y, z) -> x == 2 && z == 1 && y == 65 ? type : y == 66 ? DoorwayCache.METRO_SCREEN : DoorwayCache.OTHER);
			assertFalse(cache.apply(0, 1, (x, y, z, value) -> fail()));
			assertTrue(cache.hasMetroScreen(0));
		}
	}

	@Test
	void aScreenAboveAnEdgeSuppressesTheOrdinaryOpenSignalUntilRemoved() {
		final DoorwayCache cache = new DoorwayCache();
		final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(1, 1, 64, 67, 2, 2);
		for (int revision = 1; revision <= 3; revision++) {
			final int token = revision;
			cache.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> token, (x, y, z) ->
					y < 66 ? DoorwayCache.PLATFORM : token == 2 ? DoorwayCache.METRO_SCREEN : DoorwayCache.OTHER);
			assertEquals(revision == 2, cache.hasMetroScreen(0));
			assertEquals(revision != 2, cache.apply(0, 1, (x, y, z, value) -> fail()));
		}
	}

	@Test
	void scratchCellsNeverLeakBetweenCarsOrAfterAFailedScan() {
		final DoorwayCache first = new DoorwayCache();
		final DoorwayCache second = new DoorwayCache();
		final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(0, 1, 64, 64, 0, 0);
		assertThrows(IllegalStateException.class, () -> first.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> 1, (x, y, z) -> {
			if (x == 1) throw new IllegalStateException();
			return DoorwayCache.GATE;
		}));
		first.prepare(this, 1, 0, 0, 0, 0, 0, i -> bounds, (x, z) -> 1, (x, y, z) -> {
			if (x == 1) {
				second.prepare(this, 1, 0, 0, 0, 0, 0, j -> bounds, (cx, cz) -> 1, (bx, by, bz) -> bx == 0 ? DoorwayCache.PLATFORM : DoorwayCache.OTHER);
			}
			return DoorwayCache.OTHER;
		});
		assertFalse(first.apply(0, 0, (x, y, z, opening) -> fail()));
		assertTrue(second.apply(0, 0, (x, y, z, opening) -> fail()));
	}

	@Test
	void overlappingDoorwaysShareDiscoveryAndKeepEveryLiveGateWriteInOrder() {
		final DoorwayCache cache = new DoorwayCache();
		final DoorwayCache.Bounds[] doorways = {
				new DoorwayCache.Bounds(-1, 1, 0, 0, 0, 1),
				new DoorwayCache.Bounds(0, 2, 0, 0, 0, 1)
		};
		final AtomicInteger reads = new AtomicInteger();
		final AtomicInteger transforms = new AtomicInteger();
		final AtomicInteger chunkChecks = new AtomicInteger();
		final List<String> writes = new ArrayList<>();
		for (int frame = 0; frame < 2; frame++) {
			cache.prepare(doorways, 2, 0, 0, 0, 0, 0, index -> {
				transforms.incrementAndGet();
				return doorways[index];
			}, (cx, cz) -> {
				chunkChecks.incrementAndGet();
				return cx + 10L;
			}, (x, y, z) -> {
				reads.incrementAndGet();
				return x == 0 ? DoorwayCache.GATE : DoorwayCache.OTHER;
			});
			for (int door = 0; door < 2; door++) {
				assertTrue(cache.apply(door, (frame * 2 + door) / 4D, (x, y, z, opening) -> writes.add(x + "," + z + "=" + opening)));
			}
		}
		assertEquals(8, reads.get());
		assertEquals(2, transforms.get());
		assertEquals(4, chunkChecks.get());
		assertEquals(Arrays.asList("0,0=0.0", "0,1=0.0", "0,0=0.25", "0,1=0.25", "0,0=0.5", "0,1=0.5", "0,0=0.75", "0,1=0.75"), writes);
	}

	@Test
	void movedPoseReusesOnlyIdenticalSampledCells() {
		final DoorwayCache cache = new DoorwayCache();
		final Object model = new Object();
		final List<Integer> sampled = new ArrayList<>();
		final DoorwayCache.BlockLookup lookup = (x, y, z) -> {
			sampled.add(x);
			return DoorwayCache.OTHER;
		};
		// Both minima floor to -1. Adding 1 to -Double.MIN_VALUE rounds to exactly 1.
		final double[] starts = {-0.25, -0.2, -Double.MIN_VALUE};
		for (int i = 0; i < starts.length; i++) {
			final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(starts[i], 2, -64, -64, -17, -17);
			cache.prepare(model, 1, i, 0, 0, 0, 0, index -> bounds, (cx, cz) -> 1, lookup);
		}
		assertEquals(Arrays.asList(-1, 0, 1, -1, 1, 2), sampled);
	}

	@Test
	void editsLoadsUnloadsAndModelReplacementInvalidatePositiveAndNegativeMatches() {
		final DoorwayCache cache = new DoorwayCache();
		final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(15, 16, 4, 4, 0, 0);
		final Object firstModel = new Object();
		final long[] rightChunk = {0};
		final byte[] cell = {DoorwayCache.OTHER};
		final AtomicInteger reads = new AtomicInteger();
		final DoorwayCache.ChunkRevision revisions = (cx, cz) -> cx == 0 ? 1 : rightChunk[0];
		final DoorwayCache.BlockLookup blocks = (x, y, z) -> {
			reads.incrementAndGet();
			return x == 16 ? cell[0] : DoorwayCache.OTHER;
		};
		final List<Double> gateUpdates = new ArrayList<>();
		final DoorwayCache.GateUpdater update = (x, y, z, value) -> gateUpdates.add(value);
		for (final byte state : new byte[]{DoorwayCache.OTHER, DoorwayCache.PLATFORM, DoorwayCache.GATE, DoorwayCache.OTHER}) {
			cell[0] = state;
			rightChunk[0] = state == DoorwayCache.OTHER ? 0 : state;
			cache.prepare(firstModel, 1, 0, 0, 0, 0, 0, i -> bounds, revisions, blocks);
			assertEquals(state != DoorwayCache.OTHER, cache.apply(0, 0.7, update));
		}
		assertEquals(Arrays.asList(0.7), gateUpdates);
		assertEquals(8, reads.get());
		// A new pack can replace a same-sized doorway list at the same pose.
		cache.prepare(new Object(), 1, 0, 0, 0, 0, 0, i -> new DoorwayCache.Bounds(0, 0, 0, 0, 0, 0), revisions, (x, y, z) -> DoorwayCache.PLATFORM);
		assertTrue(cache.apply(0, 1, update));
	}

	@Test
	void outOfRangePositionsDoNotAliasPackedBlockKeys() {
		final DoorwayCache cache = new DoorwayCache();
		final DoorwayCache.Bounds[] doorways = {new DoorwayCache.Bounds(0, 0, 0, 0, 0, 0), new DoorwayCache.Bounds(0, 0, 4096, 4096, 0, 0)};
		cache.prepare(doorways, 2, 0, 0, 0, 0, 0, i -> doorways[i], (cx, cz) -> 1, (x, y, z) -> y == 0 ? DoorwayCache.PLATFORM : DoorwayCache.OTHER);
		assertTrue(cache.apply(0, 0, (x, y, z, value) -> fail()));
		assertFalse(cache.apply(1, 0, (x, y, z, value) -> fail()));
	}

	@Test
	void aLargeCustomVolumeStillFindsGatesBeyondTheOverlapTable() {
		final DoorwayCache cache = new DoorwayCache();
		final DoorwayCache.Bounds bounds = new DoorwayCache.Bounds(0, 4100, 0, 0, 0, 0);
		final AtomicInteger reads = new AtomicInteger();
		cache.prepare(bounds, 2, 0, 0, 0, 0, 0, i -> bounds, (cx, cz) -> 1, (x, y, z) -> {
			reads.incrementAndGet();
			return x == 4100 ? DoorwayCache.GATE : DoorwayCache.OTHER;
		});
		final List<Double> gateValues = new ArrayList<>();
		final DoorwayCache.GateUpdater update = (x, y, z, value) -> {
			assertEquals(4100, x);
			gateValues.add(value);
		};
		assertTrue(cache.apply(0, 0.2, update));
		assertTrue(cache.apply(1, 0.8, update));
		assertEquals(Arrays.asList(0.2, 0.8), gateValues);
		assertEquals(4101 + 5, reads.get());
	}
}
