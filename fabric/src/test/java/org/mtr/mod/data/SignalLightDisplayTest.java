package org.mtr.mod.data;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mtr.mod.data.SignalAppearance.*;
import static org.mtr.mod.data.SignalAppearance.Layout.TWO;

class SignalLightDisplayTest {

	private static final int STOP = 0;
	private static final int ONE_AHEAD = 1;
	private static final int PROCEED = 3;

	private SignalAppearance appearance = TWO.defaults;
	private SignalLightDisplay display;

	@Test
	void stopToProceedFlickersOnlyChangedLampsAndHoldsEachCompletedRow() {
		display = new SignalLightDisplay(appearance, STOP);
		expectTicks(PROCEED, 1, RED, UNLIT);
		expectTicks(PROCEED, 20, RED, YELLOW);
		expectTicks(PROCEED, 1, UNLIT, YELLOW);
		expectTicks(PROCEED, 6, YELLOW, YELLOW);
		expectTicks(PROCEED, 1, YELLOW, UNLIT);
		expectTicks(PROCEED, 20, YELLOW, GREEN);
		expectTicks(PROCEED, 1, UNLIT, GREEN);
		expectTicks(PROCEED, 6, GREEN, GREEN);
		expectTicks(PROCEED, 1, GREEN, UNLIT);
		expectTicks(PROCEED, 30, GREEN, RED);
	}

	@Test
	void targetReversalCompletesTheActiveStepThenHeadsBackToProceed() {
		display = new SignalLightDisplay(appearance, PROCEED);
		expectTicks(ONE_AHEAD, 1, UNLIT, RED);
		expectTicks(PROCEED, 6, YELLOW, RED);
		expectTicks(PROCEED, 1, YELLOW, UNLIT);
		expectTicks(PROCEED, 20, YELLOW, GREEN);
		expectTicks(PROCEED, 1, UNLIT, GREEN);
		expectTicks(PROCEED, 6, GREEN, GREEN);
		expectTicks(PROCEED, 1, GREEN, UNLIT);
		expectTicks(PROCEED, 30, GREEN, RED);
	}

	@Test
	void advancingSignalHoldsBothIdenticalDarkRowsOnTheWayToProceed() {
		final int[] colors = TWO.defaults.toArray();
		Arrays.fill(colors, UNLIT);
		colors[State.PROCEED.ordinal() * TWO.lampCount + 1] = 0; // Black is a lit RGB value.
		appearance = TWO.fromArray(colors);
		display = new SignalLightDisplay(appearance, STOP);

		// Both one-second holds elapse, then the bottom lamp takes one tick to light.
		expectTicks(PROCEED, 41, UNLIT, UNLIT);
		expectTicks(PROCEED, 30, UNLIT, 0);
	}

	@Test
	void dangerOverridesEveryPhaseAndClearsThePreviousTransition() {
		final int[] colors = TWO.defaults.toArray();
		colors[0] = UNLIT;
		colors[1] = 0x880000;
		appearance = TWO.fromArray(colors);
		// Interrupt any tick of the descent from Proceed to One Ahead, including its final state.
		for (int elapsed = 0; elapsed < 50; elapsed++) {
			display = new SignalLightDisplay(appearance, PROCEED);
			for (int tick = 0; tick < elapsed; tick++) display.tick(appearance, ONE_AHEAD);
			expectTicks(STOP, 1, UNLIT, 0x880000);
			expectTicks(ONE_AHEAD, 1, UNLIT, 0x880000);
			expectTicks(ONE_AHEAD, 6, RED, 0x880000);
			expectTicks(ONE_AHEAD, 1, RED, UNLIT);
			expectTicks(ONE_AHEAD, 1, RED, YELLOW);
		}
	}

	@Test
	void fourLampsSkipTheUnchangedMiddleLampAndExtinguishTheBottomLampLast() {
		final int teal = 0x009E98;
		final int violet = 0x9840EA;
		final int[] firstTwoRows = {RED, teal, GREEN, YELLOW, violet, teal, RED, UNLIT};
		final int[] colors = Layout.FOUR.defaults.toArray();
		System.arraycopy(firstTwoRows, 0, colors, 0, firstTwoRows.length);
		appearance = Layout.FOUR.fromArray(colors);
		display = new SignalLightDisplay(appearance, STOP);

		expectTicks(ONE_AHEAD, 1, UNLIT, teal, GREEN, YELLOW);
		expectTicks(ONE_AHEAD, 6, violet, teal, GREEN, YELLOW);
		expectTicks(ONE_AHEAD, 1, violet, teal, UNLIT, YELLOW);
		expectTicks(ONE_AHEAD, 6, violet, teal, RED, YELLOW);
		expectTicks(ONE_AHEAD, 30, violet, teal, RED, UNLIT);
	}

	private void expectTicks(int target, int count, int... lamps) {
		for (int tick = 0; tick < count; tick++) {
			display.tick(appearance, target);
			for (int lamp = 0; lamp < lamps.length; lamp++) {
				assertEquals(lamps[lamp], display.getColor(lamp), "Tick " + (tick + 1) + " in interval, lamp " + lamp);
			}
		}
	}
}
