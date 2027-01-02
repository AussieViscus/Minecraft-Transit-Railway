package org.mtr.mod.resource;

public enum PartCondition {
	NORMAL, AT_DEPOT,
	ON_ROUTE_FORWARDS, ON_ROUTE_BACKWARDS,
	DOORS_CLOSED, DOORS_OPENED,
	CHRISTMAS_LIGHT_RED,
	CHRISTMAS_LIGHT_YELLOW,
	CHRISTMAS_LIGHT_GREEN,
	CHRISTMAS_LIGHT_BLUE,
	OUTER_CAR, LEADING_CAB, TRAILING_CAB,
	// Model the moving drawgear at the coupling plane, including padding.
	// Keep the fairing on the corresponding FREE_END and the recess fixed.
	FREE_END_1, FREE_END_2, COUPLED_END_1, COUPLED_END_2;

	// These opt-in conditions also work on a pair of coupled units. Car numbers
	// follow the stored consist order, even when the service reverses.
	boolean matchesEnd(int car, int count, boolean onRoute, boolean reversed) {
		if (car < 0 || car >= count) {
			return false;
		}
		// As with couplingPadding1/2, end 1 faces the preceding car and
		// end 2 the following car. Reversing a train does not uncouple it.
		switch (this) {
			case FREE_END_1:
				return car == 0;
			case FREE_END_2:
				return car == count - 1;
			case COUPLED_END_1:
				return car > 0;
			case COUPLED_END_2:
				return car < count - 1;
		}
		if (car != 0 && car != count - 1) return false;
		final boolean driving = onRoute && car == (reversed ? count - 1 : 0);
		return this == OUTER_CAR || this == (driving ? LEADING_CAB : TRAILING_CAB);
	}
}
