package org.mtr.mod.data;

import org.mtr.mod.data.SignalAppearance.State;

/** The lamps visible on one face of a signal. Advanced once per client game tick. */
public final class SignalLightDisplay {

	private static final int FLICKER_TICKS = 1;
	private static final int BETWEEN_LAMPS_TICKS = 6;
	private static final int INTERMEDIATE_STATE_TICKS = 20;

	private final int[] colors;
	private SignalAppearance appearance;
	private CbtcSignals.Indication cbtc = CbtcSignals.Indication.NORMAL;
	private int distance;
	private int darkenedLamp = -1;
	private int ticksUntilChange;

	public SignalLightDisplay(SignalAppearance appearance, int initialDistance) {
		this.appearance = appearance;
		colors = new int[appearance.layout.lampCount];
		distance = initialDistance;
		setAllLamps(appearance, State.forDistance(distance));
	}

	/** Interrupt the current step. The next client tick starts the Stop flicker from the visible colours. */
	public void requestStop() {
		if (distance == 0) return;
		distance = 0;
		darkenedLamp = -1;
		ticksUntilChange = 0;
	}

	private void setAllLamps(SignalAppearance appearance, State state) {
		for (int lamp = 0; lamp < colors.length; lamp++) {
			colors[lamp] = appearance.getColor(state, lamp);
		}
	}

	public void tick(SignalAppearance appearance, int targetDistance) {
		this.appearance = appearance;
		if (targetDistance == 0) requestStop();
		if (ticksUntilChange > 0 && --ticksUntilChange > 0) return;

		if (darkenedLamp >= 0) {
			colors[darkenedLamp] = appearance.getColor(State.forDistance(distance), darkenedLamp);
			darkenedLamp = -1;
			if (firstChangedLamp(appearance) >= 0) {
				ticksUntilChange = BETWEEN_LAMPS_TICKS;
			} else if (distance != targetDistance) {
				ticksUntilChange = INTERMEDIATE_STATE_TICKS;
			}
			return;
		}

		int lamp = firstChangedLamp(appearance);
		if (lamp < 0) {
			if (distance == targetDistance) return;
			// Finish each adjacent state before choosing the next one from the latest target.
			distance += Integer.compare(targetDistance, distance);
			lamp = firstChangedLamp(appearance);
			if (lamp < 0) {
				// Adjacent states can have identical colours and still need their full hold.
				if (distance != targetDistance) ticksUntilChange = INTERMEDIATE_STATE_TICKS;
				return;
			}
		}

		darkenedLamp = lamp;
		colors[lamp] = SignalAppearance.UNLIT;
		ticksUntilChange = FLICKER_TICKS;
	}

	private int firstChangedLamp(SignalAppearance appearance) {
		final State state = State.forDistance(distance);
		for (int lamp = 0; lamp < colors.length; lamp++) {
			if (colors[lamp] != appearance.getColor(state, lamp)) return lamp;
		}
		return -1;
	}

	/** Keep ordinary lamp transitions running behind the override. All heads
	 * and route indicators change together, including during a lamp flicker. */
	public void setCbtc(CbtcSignals.Indication indication) {
		// A released exit starts its normal sequence at the red lamps the driver saw.
		if (isHeldAtStop() && indication == CbtcSignals.Indication.NORMAL) {
			distance = 0;
			darkenedLamp = -1;
			ticksUntilChange = 0;
			setAllLamps(appearance, State.STOP);
		}
		cbtc = indication;
	}

	public boolean isExtinguished() {
		return cbtc == CbtcSignals.Indication.DARK;
	}

	public boolean isHeldAtStop() {
		return cbtc == CbtcSignals.Indication.STOP;
	}

	private State visibleState() {
		return isHeldAtStop() ? State.STOP : State.forDistance(distance);
	}

	public int getColor(int lamp) {
		if (isExtinguished()) return SignalAppearance.UNLIT;
		return isHeldAtStop() ? appearance.getColor(State.STOP, lamp) : colors[lamp];
	}

	public String getLeftDisplay() {
		return isExtinguished() ? "" : appearance.getLeftDisplay(visibleState());
	}

	public String getRightDisplay() {
		return isExtinguished() ? "" : appearance.getRightDisplay(visibleState());
	}

	public boolean hasLitLamp() {
		for (int i = 0; i < colors.length; i++) {
			if (getColor(i) != SignalAppearance.UNLIT) return true;
		}
		return false;
	}
}
