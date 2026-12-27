package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalPresets.Library;
import org.mtr.mod.data.SignalPresets.Operation;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalAppearance.*;
import static org.mtr.mod.data.SignalAppearance.Layout.*;
import static org.mtr.mod.data.SignalPresets.Operation.*;
import static org.mtr.mod.data.SignalProfiles.DEFAULT_ROUTE;

class SignalPresetsTest {

	private static final UUID ALICE = UUID.randomUUID(), BOB = UUID.randomUUID();
	private static final int PINK_PATH = SignalProfiles.DYE_COLORS[6], BLUE_PATH = SignalProfiles.DYE_COLORS[11], RED_PATH = SignalProfiles.DYE_COLORS[14];
	private static final SignalLampPreset A = palette(TWO, 0x123456), B = palette(TWO, 0x00ABCD);
	private final SignalPresets store = new SignalPresets();

	private static SignalLampPreset palette(Layout layout, int color) {
		final int[] rows = SignalLampPreset.capture(layout.defaults).encode();
		for (int i = 0; i < rows.length; i++) rows[i] = i % 2 == 1 ? UNLIT : color + i;
		return SignalLampPreset.decode(layout, rows);
	}

	private Library edit(Operation operation, String name, String newName, SignalLampPreset lamps) {
		assertTrue(store.edit(ALICE, TWO, store.getLibrary(ALICE, TWO).revision, operation, name, newName, lamps));
		return store.getLibrary(ALICE, TWO);
	}

	@Test
	void onlyTheFrontDefaultChangesAndHiddenOverridesSurviveReload() {
		final SignalProfiles front = new SignalProfiles(TWO.defaults);
		final SignalProfiles back = new SignalProfiles(B.apply(TWO.defaults));
		final SignalAppearance red = palette(TWO, 0x993333).apply(TWO.defaults);
		final SignalAppearance disconnectedBlue = palette(TWO, 0x335599).apply(TWO.defaults);
		front.set(RED_PATH, red);
		front.set(BLUE_PATH, disconnectedBlue);
		final Library library = edit(SAVE, "A", "", A);
		final SignalAppearance previous = front.get(DEFAULT_ROUTE);
		final SignalAppearance preview = library.find("A").apply(previous);
		assertTrue(A.matches(preview));
		assertSame(previous, front.get(PINK_PATH), "Preview and cancel do not edit any profile");
		front.set(DEFAULT_ROUTE, library.apply("A", library.revision, SignalLampPreset.capture(previous), previous));
		assertTrue(A.matches(front.get(PINK_PATH)));
		assertFalse(front.hasOverride(PINK_PATH));
		assertSame(red, front.get(RED_PATH));
		assertSame(disconnectedBlue, front.get(BLUE_PATH));
		assertTrue(B.matches(back.get(DEFAULT_ROUTE)));
		final CompoundTag tag = new CompoundTag();
		front.write(tag, false);
		back.write(tag, true);
		final SignalProfiles restored = SignalProfiles.read(tag, TWO, false);
		assertArrayEquals(red.encode(), restored.get(RED_PATH).encode());
		assertArrayEquals(disconnectedBlue.encode(), restored.get(BLUE_PATH).encode());
		assertTrue(A.matches(restored.get(PINK_PATH)));
		assertTrue(B.matches(SignalProfiles.read(tag, TWO, true).get(PINK_PATH)));
	}

	@Test
	void placementAndSavedNamesAreIndependentOfTheOpenFace() {
		final Library initial = edit(SAVE, "A", "", A);
		assertEquals("", initial.placement);
		final SignalAppearance face = initial.find("A").apply(TWO.defaults);
		edit(SAVE, "B", "", B);
		final Library useB = edit(SELECT_NEW, "B", "", null);
		final SignalAppearance firstFront = useB.forPlacement(TWO.defaults, false, null);
		final SignalAppearance firstBack = useB.forPlacement(TWO.defaults, true, null);
		assertNotSame(firstFront, firstBack);
		assertEquals("B", edit(SAVE, "A copy", "", A).placement);
		assertEquals("Branch", edit(RENAME, "B", "Branch", null).placement);
		final Library useDefault = edit(SELECT_NEW, "", "", null);
		assertSame(TWO.defaults, useDefault.forPlacement(TWO.defaults, false, null));
		assertSame(TWO.defaults, useDefault.forPlacement(TWO.defaults, true, null));
		edit(SELECT_NEW, "Branch", "", null);
		final Library updated = edit(UPDATE, "Branch", "", A);
		assertTrue(A.matches(updated.forPlacement(TWO.defaults, false, null)));
		final Library deleted = edit(DELETE, "Branch", "", null);
		assertEquals("", deleted.placement);
		assertSame(TWO.defaults, deleted.forPlacement(TWO.defaults, false, null));
		assertTrue(B.matches(firstFront));
		assertTrue(B.matches(firstBack));
		assertTrue(A.matches(face));
	}

	@Test
	void preferencesRoundTripByPlayerAndLayout() {
		edit(SAVE, "Metro", "", A);
		edit(SELECT_NEW, "Metro", "", null);
		assertTrue(store.edit(BOB, TWO, 0, SAVE, "Metro", "", B));
		assertTrue(store.edit(BOB, TWO, 1, SELECT_NEW, "Metro", "", null));
		final SignalLampPreset vr = palette(VR_INDICATOR, 0x557799);
		assertTrue(store.edit(ALICE, VR_INDICATOR, 0, SAVE, "Metro", "", vr));
		assertTrue(store.edit(ALICE, VR_INDICATOR, 1, SELECT_NEW, "Metro", "", null));
		final SignalPresets loaded = new SignalPresets();
		loaded.readNbt(store.writeNbt2(new CompoundTag()));
		assertTrue(A.matches(loaded.getLibrary(ALICE, TWO).forPlacement(TWO.defaults, false, null)));
		assertTrue(B.matches(loaded.getLibrary(BOB, TWO).forPlacement(TWO.defaults, false, null)));
		assertTrue(vr.matches(loaded.getLibrary(ALICE, VR_INDICATOR).forPlacement(VR_INDICATOR.defaults, false, null)));
		assertEquals("", loaded.getLibrary(BOB, VR_INDICATOR).placement);
		assertEquals("", loaded.getLibrary(ALICE, FOUR).placement);
		assertEquals(2, loaded.getLibrary(ALICE, TWO).revision);
	}

	@Test
	void capturesOnlyVisibleRowsAndRetainsAllIndicatorsAndCooldowns() {
		for (Layout layout : Layout.values()) {
			final int[] colors = layout.defaults.toArray();
			for (int i = 0; i < colors.length; i++) colors[i] = 0x332200 + i;
			SignalAppearance destination = layout.defaults.withColors(colors);
			SignalAppearance source = palette(layout, 0x7700AA).apply(layout.defaults);
			if (layout == VR_INDICATOR) {
				for (State state : State.values()) {
					destination = destination.withDisplays(state, "\u2190", "007");
					source = source.withDisplays(state, "\u2192", "90");
				}
			}
			final SignalLampPreset captured = SignalLampPreset.capture(source);
			assertEquals(4 * layout.lampCount, captured.encode().length);
			final SignalAppearance merged = captured.apply(destination);
			final SignalAppearance reset = SignalLampPreset.capture(layout.defaults).apply(merged);
			assertTrue(captured.matches(merged));
			for (State state : State.values()) {
				final boolean cooldown = state == State.COOLDOWN_1 || state == State.COOLDOWN_2 || state == State.COOLDOWN_3;
				for (int lamp = 0; lamp < layout.lampCount; lamp++) {
					assertEquals((cooldown ? destination : source).getColor(state, lamp), merged.getColor(state, lamp));
					assertEquals((cooldown ? destination : layout.defaults).getColor(state, lamp), reset.getColor(state, lamp));
				}
				assertEquals(destination.getLeftDisplay(state), merged.getLeftDisplay(state));
				assertEquals(destination.getRightDisplay(state), merged.getRightDisplay(state));
				assertEquals(destination.getLeftDisplay(state), reset.getLeftDisplay(state));
				assertEquals(destination.getRightDisplay(state), reset.getRightDisplay(state));
			}
		}
		assertArrayEquals(new int[]{RED, RED, RED, 0xFFAA00, 0xFFAA00, GREEN, GREEN, RED}, SignalLampPreset.capture(TWO.defaults).encode());
	}

	@Test
	void explicitPlacementDataTakesPriorityOnEachFace() {
		edit(SAVE, "A", "", A);
		final Library selected = edit(SELECT_NEW, "A", "", null);
		final CompoundTag tag = new CompoundTag();
		tag.putIntArray("aspect_lamps_back", new int[0]);
		assertSame(TWO.defaults, selected.forPlacement(TWO.defaults, true, tag));
		assertTrue(A.matches(selected.forPlacement(TWO.defaults, false, tag)));
		tag.remove("aspect_lamps_back");
		tag.putIntArray("aspect_lamps", new int[0]);
		assertSame(TWO.defaults, selected.forPlacement(TWO.defaults, false, tag));
		assertTrue(A.matches(selected.forPlacement(TWO.defaults, true, tag)));
		tag.remove("aspect_lamps");
		tag.putIntArray("front_route_" + Integer.toHexString(BLUE_PATH), new int[0]);
		assertSame(TWO.defaults, selected.forPlacement(TWO.defaults, false, tag));
		assertTrue(A.matches(selected.forPlacement(TWO.defaults, true, tag)));
		tag.remove("front_route_" + Integer.toHexString(BLUE_PATH));
		tag.putInt("signal_distances", 3);
		assertSame(TWO.defaults, selected.forPlacement(TWO.defaults, false, tag));
		final SignalAppearance explicit = B.apply(TWO.defaults);
		assertSame(explicit, selected.forPlacement(explicit, true, null));
		assertSame(THREE.defaults, selected.forPlacement(THREE.defaults, true, null));
	}

	@Test
	void invalidDataAndStaleSelectionsCannotReplaceSettings() {
		final Library library = edit(SAVE, "A", "", A);
		assertFalse(store.edit(ALICE, TWO, 0, DELETE, "A", "", null));
		assertFalse(store.edit(ALICE, TWO, 1, SELECT_NEW, "Deleted", "", null));
		assertFalse(store.edit(ALICE, TWO, 1, UPDATE, "", "", B));
		assertFalse(store.edit(ALICE, TWO, 1, DELETE, "", "", null));
		assertFalse(store.edit(ALICE, VR_INDICATOR, 0, SAVE, "B", "", B));
		for (String invalid : new String[]{"", " ", "a", "Mod default", "A\nB", "\u00A7bC"}) {
			assertFalse(store.edit(ALICE, TWO, 1, SAVE, invalid, "", B));
		}
		assertNull(library.apply("A", 0, A, TWO.defaults));
		assertNull(library.apply("A", 1, B, TWO.defaults));
		assertNull(library.apply("A", 1, A, THREE.defaults));
		assertThrows(IllegalArgumentException.class, () -> A.apply(VR_INDICATOR.defaults));
		assertNull(SignalLampPreset.decode(TWO, new int[7]));
		for (int invalid : new int[]{-2, 0x1000000}) {
			final int[] rows = A.encode();
			rows[2] = invalid;
			assertNull(SignalLampPreset.decode(TWO, rows));
		}
		final Library incompatible = new Library(THREE, 0, "A", Collections.singletonMap("A", A));
		assertEquals("", incompatible.placement);
		assertSame(THREE.defaults, incompatible.forPlacement(THREE.defaults, false, null));
		edit(SELECT_NEW, "A", "", null);
		final CompoundTag tag = store.writeNbt2(new CompoundTag());
		tag.putIntArray("0_colors_0", new int[0]);
		store.readNbt(tag);
		assertEquals("", store.getLibrary(ALICE, TWO).placement);
		assertTrue(store.getLibrary(ALICE, TWO).saved.isEmpty());
	}
}
