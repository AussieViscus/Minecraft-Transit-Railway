package org.mtr.test;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.State;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalAppearance.Layout.FOUR;
import static org.mtr.mod.data.SignalAppearance.Layout.THREE;
import static org.mtr.mod.data.SignalAppearance.Layout.TWO;
import static org.mtr.mod.data.SignalAppearance.Layout.VR_CAUTION;

class SignalAppearanceTest {

	@Test
	void independentSignalsAndLampsSurviveStorageRoundTrip() {
		final int[] saved = new int[TWO.colorCount()];
		Arrays.fill(saved, SignalAppearance.UNLIT);
		final SignalAppearance a = TWO.fromArray(saved);
		saved[0] = 0; // Lit black is distinct from unlit.
		saved[1] = 0xDA03BF;
		final SignalAppearance b = TWO.fromArray(saved);
		assertEquals(-1, a.getColor(State.STOP, 0));
		assertEquals(-1, a.getColor(State.STOP, 1));
		final CompoundTag tagA = new CompoundTag();
		final CompoundTag tagB = new CompoundTag();
		a.write(tagA);
		b.write(tagB);
		final SignalAppearance loaded = TWO.read(tagB.copy());
		assertEquals(0, loaded.getColor(State.STOP, 0));
		assertEquals(0xDA03BF, loaded.getColor(State.STOP, 1));
		TWO.defaults.write(tagB);
		assertSame(TWO.defaults, TWO.read(tagB));
		assertArrayEquals(a.toArray(), TWO.read(tagA.copy()).toArray());
		saved[1] = SignalAppearance.UNLIT;
		assertEquals(-1, TWO.fromArray(saved).getColor(State.STOP, 1));
		saved[0] = SignalAppearance.UNLIT;
		saved[1] = SignalAppearance.GREEN;
		assertEquals(-1, TWO.fromArray(saved).getColor(State.STOP, 0));
		assertEquals(SignalAppearance.GREEN, TWO.fromArray(saved).getColor(State.STOP, 1));
	}

	@Test
	void brushKeepsAnIndependentReusablePreset() {
		final CompoundTag brush = new CompoundTag();
		brush.putInt("other_brush_data", 42);
		assertNull(TWO.fromBrush(brush));
		final int[] colors = new int[TWO.colorCount()];
		for (int i = 0; i < colors.length; i++) colors[i] = i % 3 == 0 ? SignalAppearance.UNLIT : i * 0x10203;
		TWO.fromArray(colors).copyToBrush(brush);
		final CompoundTag reloadedBrush = brush.copy();
		for (int i = 0; i < 10; i++) {
			final CompoundTag target = new CompoundTag();
			target.putBoolean("accept_redstone", true);
			TWO.fromBrush(reloadedBrush).write(target);
			assertArrayEquals(colors, TWO.read(target).toArray());
			assertTrue(target.getBoolean("accept_redstone"));
		}
		TWO.defaults.copyToBrush(brush);
		assertSame(TWO.defaults, TWO.fromBrush(brush));
		assertEquals(42, brush.getInt("other_brush_data"));
		assertArrayEquals(colors, TWO.fromBrush(reloadedBrush).toArray());
	}

	@Test
	void missingOrInvalidDataUsesCheckoutDefaults() {
		assertSame(TWO.defaults, TWO.fromArray(new int[0]));
		final int[] invalid = new int[TWO.colorCount()];
		invalid[2] = 0x1000000;
		assertSame(TWO.defaults, TWO.fromArray(invalid));
		final int[] tops = {SignalAppearance.RED, SignalAppearance.RED, SignalAppearance.YELLOW, SignalAppearance.GREEN};
		final int[] bottoms = {SignalAppearance.RED, SignalAppearance.YELLOW, SignalAppearance.GREEN, SignalAppearance.RED};
		for (int i = 0; i < tops.length; i++) {
			final State state = State.forDistance(i);
			assertEquals(tops[i], TWO.defaults.getColor(state, 0));
			assertEquals(bottoms[i], TWO.defaults.getColor(state, 1));
		}
	}

	@Test
	void victorianCautionUsesTwoAspectColoursAndAnIndependentlyEditableThirdLamp() {
		final CompoundTag block = new CompoundTag();
		final SignalAppearance defaults = VR_CAUTION.read(block);
		assertSame(VR_CAUTION.defaults, defaults);
		for (State state : State.values()) {
			assertEquals(TWO.defaults.getColor(state, 0), defaults.getColor(state, 0));
			assertEquals(TWO.defaults.getColor(state, 1), defaults.getColor(state, 1));
			assertEquals(SignalAppearance.UNLIT, defaults.getColor(state, 2));
		}
		final int[] colors = defaults.toArray();
		colors[State.NEXT_STOP.ordinal() * 3 + 2] = SignalAppearance.YELLOW;
		VR_CAUTION.fromArray(colors).write(block);
		assertArrayEquals(colors, VR_CAUTION.read(block.copy()).toArray());
		defaults.write(block);
		assertSame(defaults, VR_CAUTION.read(block));
	}

	@Test
	void brushCopiesActualColoursBetweenBothKindsOfThreeLampHead() {
		final CompoundTag brush = new CompoundTag();
		THREE.defaults.copyToBrush(brush);
		assertArrayEquals(THREE.defaults.toArray(), VR_CAUTION.fromBrush(brush).toArray());
		VR_CAUTION.defaults.copyToBrush(brush);
		assertArrayEquals(VR_CAUTION.defaults.toArray(), THREE.fromBrush(brush).toArray());
		final int[] colors = VR_CAUTION.defaults.toArray();
		colors[2] = 0x998800;
		VR_CAUTION.fromArray(colors).copyToBrush(brush);
		assertArrayEquals(colors, THREE.fromBrush(brush).toArray());
		THREE.fromBrush(brush).copyToBrush(brush);
		assertArrayEquals(colors, VR_CAUTION.fromBrush(brush).toArray());
	}

	@Test
	void threeLampDefaultsMatchTheOriginalLampPositions() {
		final SignalAppearance appearance = THREE.read(new CompoundTag());
		assertSame(THREE.defaults, appearance);
		final int off = SignalAppearance.UNLIT;
		final int[][] expected = {
				{off, off, SignalAppearance.RED},
				{off, SignalAppearance.YELLOW, off},
				{SignalAppearance.GREEN, off, off},
				{SignalAppearance.GREEN, off, off}
		};
		for (int distance = 0; distance < expected.length; distance++) {
			final State state = State.forDistance(distance);
			for (int lamp = 0; lamp < THREE.lampCount; lamp++) {
				assertEquals(expected[distance][lamp], appearance.getColor(state, lamp));
			}
		}
	}

	@Test
	void fourLampDefaultsMatchTheOriginalLampPositions() {
		final SignalAppearance appearance = FOUR.read(new CompoundTag());
		assertSame(FOUR.defaults, appearance);
		final int off = SignalAppearance.UNLIT;
		final int[][] expected = {
				{off, off, off, SignalAppearance.RED},
				{off, off, SignalAppearance.YELLOW, off},
				{SignalAppearance.YELLOW, off, SignalAppearance.YELLOW, off},
				{off, SignalAppearance.GREEN, off, off}
		};
		for (int distance = 0; distance < expected.length; distance++) {
			for (int lamp = 0; lamp < FOUR.lampCount; lamp++) {
				assertEquals(expected[distance][lamp], appearance.getColor(State.forDistance(distance), lamp));
			}
		}
	}

	@Test
	void fourLampCustomAndDefaultPresetsCoexistWithSmallerHeads() {
		final CompoundTag brush = new CompoundTag();
		TWO.defaults.copyToBrush(brush);
		THREE.defaults.copyToBrush(brush);
		assertNull(FOUR.fromBrush(brush));

		final int[] colors = FOUR.defaults.toArray();
		for (int i = 0; i < colors.length; i++) colors[i] = 0x123400 + i;
		FOUR.fromArray(colors).copyToBrush(brush);
		final CompoundTag block = new CompoundTag();
		FOUR.fromBrush(brush.copy()).write(block);
		assertArrayEquals(colors, FOUR.read(block.copy()).toArray());

		FOUR.defaults.copyToBrush(brush);
		FOUR.fromBrush(brush).write(block);
		assertSame(FOUR.defaults, FOUR.read(block));
		assertSame(TWO.defaults, TWO.fromBrush(brush));
		assertSame(THREE.defaults, THREE.fromBrush(brush));
	}

	@Test
	void allThreeLampsRoundTripAlongsideALegacyBrushPreset() {
		final CompoundTag brush = new CompoundTag();
		final int[] oldPreset = new int[14];
		for (int i = 0; i < oldPreset.length; i++) oldPreset[i] = 0x123456 + i;
		brush.putIntArray("mtr_two_aspect_lamps", oldPreset);
		assertNull(THREE.fromBrush(brush));

		final int[] colors = THREE.defaults.toArray();
		for (int i = 0; i < colors.length; i++) colors[i] = i * 0x010101;
		Arrays.fill(colors, 0, 3, SignalAppearance.UNLIT);
		final SignalAppearance palette = THREE.fromArray(colors);
		assertFalse(palette.hasLitLamp(State.STOP));
		assertTrue(palette.hasLitLamp(State.NEXT_STOP));
		palette.copyToBrush(brush);

		final CompoundTag block = new CompoundTag();
		THREE.fromBrush(brush.copy()).write(block);
		final SignalAppearance restored = THREE.read(block.copy());
		for (State state : State.values()) {
			for (int lamp = 0; lamp < THREE.lampCount; lamp++) {
				assertEquals(colors[state.ordinal() * 3 + lamp], restored.getColor(state, lamp));
			}
		}
		assertArrayEquals(oldPreset, TWO.fromBrush(brush).toArray());
		assertSame(TWO.defaults, TWO.read(block));
		THREE.defaults.copyToBrush(brush);
		assertSame(THREE.defaults, THREE.fromBrush(brush));
		THREE.fromBrush(brush).write(block);
		assertSame(THREE.defaults, THREE.read(block));
		assertArrayEquals(oldPreset, TWO.fromBrush(brush).toArray());
	}
}
