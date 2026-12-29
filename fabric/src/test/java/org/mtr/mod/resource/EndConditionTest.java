package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class EndConditionTest {

	@Test
	void onlyExposedEndsHaveSignsAndLightsInEitherDirection() {
		for (int count : new int[]{1, 3, 6, 9}) {
			for (boolean reversed : new boolean[]{false, true}) {
				for (boolean onRoute : new boolean[]{false, true}) {
					for (int car = 0; car < count; car++) {
						final boolean exposed = car == 0 || car == count - 1;
						final boolean head = onRoute && (reversed ? car == count - 1 : car == 0);
						assertEquals(exposed, PartCondition.OUTER_CAR.matchesEnd(car, count, onRoute, reversed));
						assertEquals(head, PartCondition.LEADING_CAB.matchesEnd(car, count, onRoute, reversed));
						assertEquals(exposed && !head, PartCondition.TRAILING_CAB.matchesEnd(car, count, onRoute, reversed));
					}
				}
			}
		}
		assertFalse(PartCondition.OUTER_CAR.matchesEnd(-1, 6, true, false));
		assertFalse(PartCondition.OUTER_CAR.matchesEnd(0, 0, true, false));
	}
}
