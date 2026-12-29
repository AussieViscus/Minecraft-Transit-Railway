package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Utilities;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class VehiclePreloadPlanTest {

	@Test
	void preservesPriorityAndDeduplicatesModelAndTextureRequests() {
		final VehiclePreloadPlan plan = new VehiclePreloadPlan(Utilities.parseJson("{" +
				"\"vehicles\":[\" first \",\"second\",\"\",\"first\"]," +
				"\"textures\":[\"mtr:big.png\",\"mtr:small.png\",\"mtr:big.png\",\"mtr:x.obj\"]}"));
		assertEquals(Arrays.asList("first", "second"), new ArrayList<>(plan.vehicles));
		assertEquals(Arrays.asList("mtr:big.png", "mtr:small.png"), new ArrayList<>(plan.textures));
	}

	@Test
	void modelOnlyPacksDoNotRequireTextureEntries() {
		final VehiclePreloadPlan plan = new VehiclePreloadPlan(Utilities.parseJson("{\"vehicles\":[\"cab\"]}"));
		assertTrue(plan.vehicles.contains("cab"));
		assertTrue(plan.textures.isEmpty());
	}

	@Test
	void rejectsMalformedListsBeforeSubmittingAnyWork() {
		for (final String json : Arrays.asList("{}", "{\"vehicles\":\"all\"}", "{\"vehicles\":[\"cab\",false]}", "{\"vehicles\":[\"cab\"],\"textures\":[null]}")) {
			assertThrows(IllegalArgumentException.class, () -> new VehiclePreloadPlan(Utilities.parseJson(json)));
		}
	}
}
