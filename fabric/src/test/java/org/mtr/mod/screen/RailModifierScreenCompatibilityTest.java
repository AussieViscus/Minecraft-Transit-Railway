package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Rail;
import org.mtr.mapping.holder.BlockPos;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.*;

class RailModifierScreenCompatibilityTest {

	@Test
	void magicRailTiltMixinCanResolveItsConstructorAndShadowFields() throws ReflectiveOperationException {
		// A failed mixin also prevents ClientPacketHelper from opening the signal editor.
		final Class<RailModifierScreen> screen = RailModifierScreen.class;
		screen.getConstructor(String.class);
		screen.getConstructor(String.class, BlockPos.class);
		for (String name : new String[]{"rail", "buttonsWidth", "xStart"}) {
			final Field field = screen.getDeclaredField(name);
			assertEquals(name.equals("rail") ? Rail.class : int.class, field.getType(), name);
			assertTrue(Modifier.isFinal(field.getModifiers()), name);
			assertFalse(Modifier.isStatic(field.getModifiers()), name);
		}
	}
}
