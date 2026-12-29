package org.mtr.mod.resource;

public enum PartCondition {
	NORMAL, AT_DEPOT,
	ON_ROUTE_FORWARDS, ON_ROUTE_BACKWARDS,
	DOORS_CLOSED, DOORS_OPENED,
	CHRISTMAS_LIGHT_RED,
	CHRISTMAS_LIGHT_YELLOW,
	CHRISTMAS_LIGHT_GREEN,
	CHRISTMAS_LIGHT_BLUE,
	OUTER_CAR, LEADING_CAB, TRAILING_CAB;

	// These opt-in conditions also work on a pair of coupled units. Car numbers
	// follow the stored consist order, even when the service reverses.
	boolean matchesEnd(int car, int count, boolean onRoute, boolean reversed) {
		if (count <= 0 || (car != 0 && car != count - 1)) {
			return false;
		}
		final boolean driving = onRoute && car == (reversed ? count - 1 : 0);
		return this == OUTER_CAR || this == (driving ? LEADING_CAB : TRAILING_CAB);
	}
}
