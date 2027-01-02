package org.mtr.mod.data;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mtr.mod.data.SignalAppearance.*;
import static org.mtr.mod.data.SignalAppearance.Layout.TWO;

class SignalLightDisplayTest {

	private static final int STOP = 0;
	private static final int ONE_AHEAD = 1;
	private static final int TWO_AHEAD = 2;
	private static final int PROCEED = 3;

	private SignalAppearance appearance = TWO.defaults;
	private SignalLightDisplay display;

	@Test
	void waitingForAPathUsesDoubleRedAndLeavesCustomStopsAndIndicatorsIntact() {
		final int blue = SignalProfiles.DYE_COLORS[11];
		final int[] colors = Layout.VR_INDICATOR.defaults.toArray();
		colors[0] = YELLOW;
		final SignalAppearance custom = Layout.VR_INDICATOR.fromArray(colors).withDisplays(State.STOP, "A", "40");
		final SignalProfiles profiles = new SignalProfiles(custom);
		profiles.set(blue, custom.withDisplays(State.STOP, "B", "60"));
		for (int route : new int[]{SignalProfiles.DEFAULT_ROUTE, blue}) {
			display = new SignalLightDisplay(profiles.forDisplay(route, true), STOP);
			assertEquals(RED, display.getColor(0));
			assertEquals(RED, display.getColor(1));
			assertEquals("", display.getLeftDisplay());
			assertEquals("", display.getRightDisplay());
			display = new SignalLightDisplay(profiles.forDisplay(route, false), STOP);
			assertEquals(YELLOW, display.getColor(0));
			assertEquals(route == blue ? "B" : "A", display.getLeftDisplay());
			assertEquals(route == blue ? "60" : "40", display.getRightDisplay());
		}
	}

	@Test
	void cbtcBlanksEveryHeadAndIndicatorWithoutFreezingUnderlyingTransitions() {
		appearance = Layout.VR_INDICATOR.defaults.withDisplays(State.PROCEED, "A", "80").withDisplays(State.STOP, "B", "0");
		display = new SignalLightDisplay(appearance, PROCEED);
		display.setCbtc(CbtcSignals.Indication.STOP);
		assertTrue(display.isHeldAtStop());
		assertEquals(RED, display.getColor(0));
		assertEquals(RED, display.getColor(1));
		assertEquals("B", display.getLeftDisplay());
		display.setCbtc(CbtcSignals.Indication.DARK);
		assertFalse(display.isHeldAtStop());
		for (int i = 0; i < 80; i++) {
			display.tick(appearance, i < 10 ? STOP : PROCEED);
			assertEquals(UNLIT, display.getColor(0));
			assertEquals(UNLIT, display.getColor(1));
			assertFalse(display.hasLitLamp());
			assertEquals("", display.getLeftDisplay());
			assertEquals("", display.getRightDisplay());
		}
		display.setCbtc(CbtcSignals.Indication.NORMAL);
		assertEquals(GREEN, display.getColor(0));
		assertEquals("A", display.getLeftDisplay());
		assertEquals("80", display.getRightDisplay());
	}

	@Test
	void cbtcExitRestartsTheActualLampSequence() {
		display = new SignalLightDisplay(appearance, PROCEED);
		display.setCbtc(CbtcSignals.Indication.STOP);
		display.tick(appearance, PROCEED);
		display.setCbtc(CbtcSignals.Indication.NORMAL);
		assertEquals(RED, display.getColor(0));
		assertEquals(RED, display.getColor(1));
		expectTicks(PROCEED, 1, RED, UNLIT);
		expectTicks(PROCEED, 20, RED, YELLOW);
		for (int i = 0; i < 80; i++) display.tick(appearance, PROCEED);
		assertEquals(GREEN, display.getColor(0));
	}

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
	void proceedToStopFlickersOnlyChangedLampsTopToBottomEvenWithRepeatedStopPackets() {
		final int[] colors = Layout.FOUR.defaults.toArray();
		final int[] stop = {RED, UNLIT, 0, RED};
		final int[] proceed = {GREEN, UNLIT, YELLOW, RED};
		System.arraycopy(stop, 0, colors, 0, stop.length);
		System.arraycopy(proceed, 0, colors, State.PROCEED.ordinal() * proceed.length, proceed.length);
		appearance = Layout.FOUR.fromArray(colors);
		display = new SignalLightDisplay(appearance, PROCEED);

		display.requestStop();
		assertEquals(GREEN, display.getColor(0));
		expectTicks(STOP, 1, UNLIT, UNLIT, YELLOW, RED);
		for (int tick = 0; tick < 6; tick++) {
			display.requestStop();
			expectTicks(STOP, 1, RED, UNLIT, YELLOW, RED);
		}
		expectTicks(STOP, 1, RED, UNLIT, UNLIT, RED);
		expectTicks(STOP, 30, stop);
	}

	@Test
	void stopAndClearPacketsBetweenTicksStillDisplayTheCompleteStopRow() {
		display = new SignalLightDisplay(appearance, TWO_AHEAD);
		display.requestStop();
		expectTicks(PROCEED, 1, UNLIT, GREEN);
		expectTicks(PROCEED, 6, RED, GREEN);
		expectTicks(PROCEED, 1, RED, UNLIT);
		expectTicks(PROCEED, 1, RED, RED);
	}

	@Test
	void stopInterruptsAnIntermediateHoldAndCanClearNormallyAfterward() {
		display = new SignalLightDisplay(appearance, STOP);
		expectTicks(PROCEED, 1, RED, UNLIT);
		expectTicks(PROCEED, 5, RED, YELLOW);
		expectTicks(STOP, 1, RED, UNLIT);
		expectTicks(STOP, 1, RED, RED);
		expectTicks(PROCEED, 1, RED, UNLIT);
		expectTicks(PROCEED, 20, RED, YELLOW);
		expectTicks(PROCEED, 1, UNLIT, YELLOW);
	}

	@Test
	void stopPreemptsALowerLampMidFlickerAndCompletesFromTheTop() {
		display = new SignalLightDisplay(appearance, PROCEED);
		expectTicks(ONE_AHEAD, 1, UNLIT, RED);
		expectTicks(ONE_AHEAD, 6, YELLOW, RED);
		expectTicks(ONE_AHEAD, 1, YELLOW, UNLIT);

		expectTicks(STOP, 1, UNLIT, UNLIT);
		expectTicks(STOP, 7, RED, UNLIT);
		expectTicks(STOP, 30, RED, RED);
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
