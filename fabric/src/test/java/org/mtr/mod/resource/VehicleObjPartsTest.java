package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VehicleObjPartsTest {

	@Test
	void onlyBakedPartsAreOmittedFromTheOptimizedRenderPass() {
		checkPass(part("wall"), true, false);
		checkPass(control("handle"), true, true);
		checkPass("{\"type\":\"NORMAL\",\"doorXMultiplier\":-1}", true, true);
		checkPass("{\"type\":\"NORMAL\",\"doorZMultiplier\":1}", true, true);
		checkPass("{\"type\":\"DISPLAY\"}", true, true);
		checkPass("{\"type\":\"CAB_DISPLAY\"}", true, true);
		checkPass("{\"type\":\"FLOOR\"}", false, false);
		checkPass("{\"type\":\"DOORWAY\"}", false, false);
		checkPass("{\"type\":\"SEAT\"}", false, false);
	}

	private static void checkPass(String json, boolean ordinary, boolean optimized) {
		final ModelPropertiesPart part = new ModelPropertiesPart(new JsonReader(Utilities.parseJson(json)));
		assertEquals(ordinary, part.needsRenderPass(false), json);
		assertEquals(optimized, part.needsRenderPass(true), json);
	}

	@Test
	void independentCabControlsCanUseTheOriginalGroups() {
		assertEquals("CCC", sources(control("lever"), control("button"), control("speedometer")));
	}

	@Test
	void sharedNamesRemainIsolatedInBothOrders() {
		assertEquals("IS", sources(control("lever"), part("lever")));
		assertEquals("SI", sources(part("lever"), control("lever")));
		assertEquals("ISI", sources(control("lever"), part("desk"), control("lever")));
	}

	@Test
	void oneOverlappingGroupIsEnoughButUnrelatedControlsRemainShared() {
		assertEquals("SIC", sources(part("wheel"), control("handle", "wheel"), control("button")));
		assertEquals("ISS", sources(control("lever", "lever"), part("wall"), part("wall")));
	}

	private static String sources(String... parts) {
		final ModelProperties properties = new ModelProperties(new JsonReader(Utilities.parseJson("{\"parts\":[" + String.join(",", parts) + "]}")));
		final StringBuilder result = new StringBuilder();
		properties.writeObjParts(part -> result.append(part.isCabControl() ? 'C' : 'S'), part -> result.append('I'));
		return result.toString();
	}

	private static String part(String name) {
		return "{\"type\":\"NORMAL\",\"names\":[\"" + name + "\"]}";
	}

	private static String control(String... names) {
		return "{\"type\":\"NORMAL\",\"cabControl\":\"POWER_BRAKE_LEVER\",\"names\":[\"" + String.join("\",\"", names) + "\"]}";
	}
}
