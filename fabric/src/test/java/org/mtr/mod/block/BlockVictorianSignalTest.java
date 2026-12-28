package org.mtr.mod.block;

import org.junit.jupiter.api.Test;
import org.mtr.mod.block.BlockVictorianSignal.Variant;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalPathTemplates;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BlockVictorianSignalTest {

	@Test
	void mirroredAutomaticsSwapOnlyTheTwoFullSizeHeads() {
		final Map<String, Variant> variants = new HashMap<>();
		for (Variant variant : Variant.values()) assertNull(variants.put(variant.asString2(), variant));
		for (Variant original : Variant.values()) {
			if (!original.offset || original.asString2().contains("_mirrored_")) continue;
			final String id = original.asString2().replace("offset_", "offset_mirrored_");
			final Variant mirror = variants.get(id);
			if (original.hasSmallLowerHead()) {
				assertNull(mirror, id);
				continue;
			}
			assertNotNull(mirror, id);
			assertSame(original.layout, mirror.layout);
			assertEquals(original.extendsUp, mirror.extendsUp);
			assertEquals(original.canonical().asString2().replace("offset_", "offset_mirrored_"), mirror.canonical().asString2());
			for (int step = 0; step < 16; step++) {
				for (boolean extended : new boolean[]{false, true}) {
					assertEquals(original.headOffset(extended, false, step), mirror.headOffset(extended, true, step));
					assertEquals(original.headOffset(extended, true, step), mirror.headOffset(extended, false, step));
				}
			}
		}
	}

	@Test
	void routeTemplateKeepsLampOrderAndIndicatorTextOnMirroredSignals() {
		final SignalAppearance original = Variant.INDICATOR_OFFSET.layout.defaults;
		final int[] colors = original.toArray();
		colors[0] = 0x112233;
		colors[1] = 0x445566;
		final SignalAppearance template = original.withColors(colors).withDisplays(State.STOP, "\u2190", "007");
		final SignalAppearance mirrored = SignalPathTemplates.apply(template, Variant.INDICATOR_OFFSET_MIRRORED_DOUBLE_UP.layout.defaults);
		assertEquals(0x112233, mirrored.getColor(State.STOP, 0));
		assertEquals(0x445566, mirrored.getColor(State.STOP, 1));
		assertEquals("\u2190", mirrored.getLeftDisplay(State.STOP));
		assertEquals("007", mirrored.getRightDisplay(State.STOP));
	}
}
