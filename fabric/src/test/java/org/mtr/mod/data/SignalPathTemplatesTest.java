package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalPathTemplates.Library;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalAppearance.Layout.*;
import static org.mtr.mod.data.SignalPresets.Operation.*;

class SignalPathTemplatesTest {

	private static final UUID ALICE = UUID.randomUUID(), BOB = UUID.randomUUID();
	private static final String NAME = "Loop via platform 2";
	private final SignalPathTemplates store = new SignalPathTemplates();

	private static SignalAppearance custom(Layout layout, int base) {
		final int[] colors = layout.defaults.toArray();
		for (int i = 0; i < colors.length; i++) colors[i] = i % 3 == 1 ? SignalAppearance.UNLIT : base + i;
		final SignalAppearance appearance = layout.defaults.withColors(colors);
		return layout == VR_INDICATOR ? appearance
				.withDisplays(State.STOP, "\u2190", "007")
				.withDisplays(State.NEXT_STOP, "\u2191", "0")
				.withDisplays(State.SECOND_STOP, "B", "25")
				.withDisplays(State.COOLDOWN_2, "X", "111")
				.withDisplays(State.PROCEED, "\u2192", "999") : appearance;
	}

	@Test
	void compactRowsRoundTripAndKeepDestinationCooldownsOnEveryLayout() {
		for (Layout layout : Layout.values()) {
			final SignalAppearance template = custom(layout, 0x123456);
			SignalAppearance existing = custom(layout, 0xAABB00);
			if (layout == VR_INDICATOR) {
				for (State state : State.values()) existing = existing.withDisplays(state, "A", "09");
			}
			final int[] data = SignalPathTemplates.encode(template);
			assertEquals(4 * layout.lampCount + (layout == VR_INDICATOR ? 8 : 0), data.length);
			final SignalAppearance stored = SignalPathTemplates.decode(layout, data);
			assertNotNull(stored);
			assertArrayEquals(data, SignalPathTemplates.encode(stored));
			final SignalAppearance merged = SignalPathTemplates.apply(stored, existing);
			assertArrayEquals(data, SignalPathTemplates.encode(merged));
			final SignalAppearance cleared = SignalPathTemplates.apply(layout.defaults, merged);
			for (State state : State.values()) {
				final boolean legacy = state == State.COOLDOWN_1 || state == State.COOLDOWN_2 || state == State.COOLDOWN_3;
				assertRow(legacy ? layout.defaults : template, stored, state);
				assertRow(legacy ? existing : template, merged, state);
				assertRow(legacy ? existing : layout.defaults, cleared, state);
			}
		}
	}

	private static void assertRow(SignalAppearance expected, SignalAppearance actual, State state) {
		for (int lamp = 0; lamp < expected.layout.lampCount; lamp++) assertEquals(expected.getColor(state, lamp), actual.getColor(state, lamp));
		assertEquals(expected.getLeftDisplay(state), actual.getLeftDisplay(state));
		assertEquals(expected.getRightDisplay(state), actual.getRightDisplay(state));
	}

	@Test
	void templatesBelongToOnePlayerAndLayoutAndAreIndependentOfFacePresets() {
		final SignalAppearance path = custom(VR_INDICATOR, 0xC0FF00);
		final SignalPresets presets = new SignalPresets();
		assertTrue(presets.edit(ALICE, VR_INDICATOR, 0, SAVE, NAME, "", SignalLampPreset.capture(VR_INDICATOR.defaults)));
		assertTrue(presets.edit(ALICE, VR_INDICATOR, 1, SELECT_NEW, NAME, "", null));
		assertTrue(store.edit(ALICE, VR_INDICATOR, 0, SAVE, NAME, "", path));
		assertTrue(store.edit(ALICE, TWO, 0, SAVE, NAME, "", TWO.defaults));
		assertTrue(store.edit(BOB, VR_INDICATOR, 0, SAVE, NAME, "", VR_INDICATOR.defaults));
		final SignalPathTemplates restored = new SignalPathTemplates();
		restored.readNbt(store.writeNbt2(new CompoundTag()));
		final Library alice = restored.getLibrary(ALICE, VR_INDICATOR);
		assertEquals(1, alice.revision);
		assertArrayEquals(SignalPathTemplates.encode(path), SignalPathTemplates.encode(alice.saved.get(NAME)));
		assertRow(VR_INDICATOR.defaults, alice.saved.get(NAME), State.COOLDOWN_2);
		assertSame(TWO, restored.getLibrary(ALICE, TWO).saved.get(NAME).layout);
		assertRow(VR_INDICATOR.defaults, restored.getLibrary(BOB, VR_INDICATOR).saved.get(NAME), State.PROCEED);
		assertTrue(restored.getLibrary(BOB, TWO).saved.isEmpty());
		assertTrue(restored.edit(ALICE, VR_INDICATOR, 1, DELETE, NAME, "", null));
		assertEquals(NAME, presets.getLibrary(ALICE, VR_INDICATOR).placement);
		assertTrue(presets.getLibrary(ALICE, VR_INDICATOR).find(NAME).matches(VR_INDICATOR.defaults));
	}

	@Test
	void applyingOnePathDoesNotRewriteItsTemplateOrOtherProfiles() {
		final SignalAppearance template = custom(VR_INDICATOR, 0x123456);
		final SignalAppearance face = custom(VR_INDICATOR, 0xAB0000).withDisplays(State.COOLDOWN_2, "Q", "042");
		final SignalProfiles profiles = new SignalProfiles(face);
		final int pink = SignalProfiles.DYE_COLORS[6], red = SignalProfiles.DYE_COLORS[14], blue = SignalProfiles.DYE_COLORS[11];
		profiles.set(blue, VR_INDICATOR.defaults);
		assertTrue(store.edit(ALICE, VR_INDICATOR, 0, SAVE, NAME, "", template));
		final Library library = store.getLibrary(ALICE, VR_INDICATOR);
		final SignalAppearance preview = SignalPathTemplates.apply(library.saved.get(NAME), profiles.get(red));
		assertFalse(profiles.hasOverride(red));
		profiles.set(red, preview);
		assertTrue(store.edit(ALICE, VR_INDICATOR, 1, RENAME, NAME, "North", null));
		assertTrue(store.edit(ALICE, VR_INDICATOR, 2, UPDATE, "North", "", VR_INDICATOR.defaults));
		assertTrue(store.edit(ALICE, VR_INDICATOR, 3, DELETE, "North", "", null));
		assertTrue(store.getLibrary(ALICE, VR_INDICATOR).saved.isEmpty());
		assertEquals(4, store.getLibrary(ALICE, VR_INDICATOR).revision);
		assertThrows(UnsupportedOperationException.class, () -> library.saved.remove(NAME));
		assertRow(template, library.saved.get(NAME), State.PROCEED);
		assertSame(face, profiles.get(SignalProfiles.DEFAULT_ROUTE));
		assertSame(face, profiles.get(pink));
		assertSame(VR_INDICATOR.defaults, profiles.get(blue));
		assertRow(template, profiles.get(red), State.PROCEED);
		assertRow(face, profiles.get(red), State.COOLDOWN_2);
	}

	@Test
	void malformedRowsInvalidNamesAndStaleOrIncompatibleEditsAreRejected() {
		final SignalAppearance vr = custom(VR_INDICATOR, 0x123456);
		assertThrows(IllegalArgumentException.class, () -> SignalPathTemplates.apply(vr, TWO.defaults));
		assertThrows(IllegalArgumentException.class, () -> SignalPathTemplates.apply(THREE.defaults, VR_CAUTION.defaults));
		assertTrue(new Library(TWO, 0, Collections.singletonMap(NAME, vr)).saved.isEmpty());
		assertFalse(store.edit(ALICE, TWO, 0, SAVE, NAME, "", vr));
		assertTrue(store.edit(ALICE, VR_INDICATOR, 0, SAVE, NAME, "", vr));
		assertFalse(store.edit(ALICE, VR_INDICATOR, 0, DELETE, NAME, "", null));
		assertFalse(store.edit(ALICE, VR_INDICATOR, 1, UPDATE, NAME, "", TWO.defaults));
		assertFalse(store.edit(ALICE, VR_INDICATOR, 1, SELECT_NEW, NAME, "", null));
		for (String invalid : new String[]{"", " ", "loop via platform 2", "a\nb", "\u00A7bRed", "12345678901234567890123456789012345678901"}) {
			assertFalse(store.edit(ALICE, VR_INDICATOR, 1, SAVE, invalid, "", vr));
		}
		assertEquals(1, store.getLibrary(ALICE, VR_INDICATOR).revision);
		for (int[] corruption : new int[][]{{0, -2}, {7, 0x1000000}, {8, '!'}, {9, 2000}, {15, -1}}) {
			final int[] invalid = SignalPathTemplates.encode(vr);
			invalid[corruption[0]] = corruption[1];
			assertNull(SignalPathTemplates.decode(VR_INDICATOR, invalid));
		}
		assertNull(SignalPathTemplates.decode(VR_INDICATOR, vr.encode()));
		final CompoundTag tag = store.writeNbt2(new CompoundTag());
		tag.putIntArray("0_rows_0", new int[0]);
		store.readNbt(tag);
		assertTrue(store.getLibrary(ALICE, VR_INDICATOR).saved.isEmpty());
	}
}
