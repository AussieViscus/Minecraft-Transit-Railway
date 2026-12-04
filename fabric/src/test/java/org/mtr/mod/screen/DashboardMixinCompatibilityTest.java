package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DashboardMixinCompatibilityTest {

	@Test
	void magicCanBindItsAlternativePlatformEditor() throws ReflectiveOperationException {
		// MAGIC's required mixins resolve these three members when the brush loads the dashboard.
		assertEquals(int.class, DashboardScreen.class.getDeclaredField("editingRoutePlatformIndex").getType());
		assertEquals(boolean.class, DashboardScreen.class.getDeclaredMethod("isValidRoutePlatformIndex").getReturnType());
		assertEquals(void.class, DashboardScreen.class.getDeclaredMethod("startEditingRouteDestination", int.class).getReturnType());
	}
}
