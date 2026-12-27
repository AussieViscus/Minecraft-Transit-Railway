package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;

import java.util.Map;
import java.util.Collections;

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
	void namesFollowDirectedEndpointsAcrossRepaintsAndRoundTripIndependentlyOfManualLabels() {
		final SignalJunctions state = new SignalJunctions();
		final CompoundTag old = new CompoundTag();
		old.putLongArray("exits", new long[]{FORK.asLong(), TOP_NODE.asLong(), PINK});
		state.readNbt(old);
		assertEquals("", state.name(FORK, TOP));
		assertTrue(state.rename(FORK, null, "", " Junction West ", true));
		assertTrue(state.rename(FORK, TOP, "", "Main ↑", true));
		assertTrue(state.rename(TOP_NODE, ORIGIN, "", "Inbound", true));
		assertTrue(state.rename(FORK, BOTTOM, "", "Passing loop", true));
		final SignalPathNames snapshot = SignalPathNames.snapshot(state, FORK, Collections.singleton(TOP), FORK);
		assertEquals("Junction West", snapshot.junction);
		assertEquals(snapshot.junction, snapshot.brush);
		assertFalse(snapshot.exits.containsKey(BOTTOM));
		assertTrue(state.rename(FORK, TOP, "Main ↑", "Express", true));
		assertFalse(state.rename(FORK, TOP, "Main ↑", "Late reply", true));
		assertEquals("Main ↑", snapshot.exits.get(TOP));
		assertEquals(PINK, state.getExits(FORK).get(TOP).intValue());
		state.setExit(FORK, TOP, RED);
		final SignalJunctions reloaded = new SignalJunctions();
		reloaded.readNbt(state.writeNbt2(new CompoundTag()));
		assertEquals("Express", reloaded.name(FORK, TOP));
		assertEquals("Inbound", reloaded.name(TOP_NODE, ORIGIN));
		assertEquals("Passing loop", reloaded.name(FORK, BOTTOM));
		assertEquals(RED, reloaded.getExits(FORK).get(TOP).intValue());
		assertTrue(reloaded.rename(FORK, null, "Junction West", "", true));
		assertEquals("", reloaded.name(FORK, null));
		assertEquals("Junction West", state.name(FORK, null));
	}

	@Test
	void retiredExitsCanOnlyBeClearedAndNamesHaveBoundedPlainText() {
		final SignalJunctions state = new SignalJunctions();
		final String longName = String.join("", Collections.nCopies(SignalJunctions.NAME_LENGTH, "線"));
		assertFalse(state.rename(FORK, TOP, "", longName + "x", true));
		assertFalse(state.rename(FORK, TOP, "", "a\nb", true));
		assertFalse(state.rename(FORK, TOP, "", "§cRed", true));
		assertFalse(state.rename(FORK, ORIGIN, "", "Self", true));
		assertTrue(state.rename(FORK, TOP, "", longName, true));
		final CompoundTag tag = state.writeNbt2(new CompoundTag());
		state.readNbt(tag);
		assertEquals(longName, state.name(FORK, TOP));
		assertFalse(state.rename(FORK, TOP, longName, "New", false));
		assertTrue(SignalPathNames.snapshot(state, FORK, Collections.emptySet(), null).exits.isEmpty());
		assertEquals(longName, SignalPathNames.snapshot(state, FORK, null, null).exits.get(TOP));
		assertTrue(state.rename(FORK, TOP, longName, " ", false));
		state.readNbt(state.writeNbt2(tag));
		assertTrue(state.getNames(FORK).isEmpty());
		assertFalse(tag.contains("names0"));
	}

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
