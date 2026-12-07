package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SignalJunctionsTest {

	private static final BlockPos FORK = new BlockPos(0, 0, 0);
	private static final Position TOP = new Position(-16, -23, 0);
	private static final Position BOTTOM = new Position(16, 1, 12);
	private static final BlockPos TOP_NODE = new BlockPos(-16, -23, 0);
	private static final Position ORIGIN = new Position(0, 0, 0);
	private static final int PINK = SignalProfiles.DYE_COLORS[6];
	private static final int RED = SignalProfiles.DYE_COLORS[14];

	@Test
	void directedExitEditsSurviveReloadAndDoNotChangeAnInFlightSample() {
		final SignalJunctions store = new SignalJunctions();
		store.setExit(FORK, TOP, PINK);
		store.setExit(FORK, BOTTOM, RED);
		store.setExit(TOP_NODE, ORIGIN, RED);
		final Map<Position, Integer> first = store.getExits(FORK);
		assertThrows(UnsupportedOperationException.class, () -> first.remove(TOP));
		store.setExit(FORK, TOP, RED);
		store.setExit(FORK, BOTTOM, SignalProfiles.DEFAULT_ROUTE);
		assertEquals(PINK, first.get(TOP).intValue());
		assertEquals(RED, first.get(BOTTOM).intValue());
		final SignalJunctions loaded = new SignalJunctions();
		loaded.readNbt(store.writeNbt2(new CompoundTag()));
		assertEquals(store.getExits(FORK), loaded.getExits(FORK));
		assertEquals(RED, loaded.getExits(TOP_NODE).get(ORIGIN).intValue());
		loaded.setExit(FORK, TOP, SignalProfiles.DEFAULT_ROUTE);
		assertTrue(loaded.getExits(FORK).isEmpty());
		assertEquals(1, loaded.getExits(TOP_NODE).size());
	}

	@Test
	void persistedRowsIgnoreInvalidDyesSelfLoopsAndIncompleteEntries() {
		final CompoundTag tag = new CompoundTag();
		final long end = TOP_NODE.asLong();
		tag.putLongArray("exits", new long[]{0, 0, RED, 0, end, (1L << 32) | RED, 0, end, -1, 0, end, 123, 0, end, PINK, 42, 52});
		final SignalJunctions store = new SignalJunctions();
		store.readNbt(tag);
		store.setExit(FORK, ORIGIN, RED);
		store.setExit(FORK, BOTTOM, 123);
		assertArrayEquals(new long[]{0, end, PINK}, store.writeNbt2(new CompoundTag()).getLongArray("exits"));
		store.readNbt(new CompoundTag());
		assertTrue(store.getExits(FORK).isEmpty());
	}
}
