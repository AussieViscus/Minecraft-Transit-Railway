package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;
import org.mtr.mod.render.StoredMatrixTransformations;

import java.lang.reflect.Field;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RailPlacementTest {

	private static Object read(RailResource rail, String name) {
		try {
			final Field field = RailResource.class.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(rail);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	@Test
	void nestedAndFailedRequestsRestoreTheOuterCollection() {
		final RailResource rail = new RailResource("rail", "test", id -> "");
		final RailResource.Placements callerOwned = rail.newPlacements();
		final Set<Object> used = new HashSet<>();
		for (int pass = 0; pass < 20; pass++) {
			rail.batchPlacements(() -> {
				final Object outer = read(rail, "activePlacements");
				assertNotNull(outer);
				used.add(outer);
				rail.render(new StoredMatrixTransformations(), 1);
				assertThrows(IllegalStateException.class, () -> rail.batchPlacements(() -> {
					final Object inner = read(rail, "activePlacements");
					assertNotSame(outer, inner);
					used.add(inner);
					throw new IllegalStateException("abandoned placement");
				}));
				assertSame(outer, read(rail, "activePlacements"));
			});
			assertNull(read(rail, "activePlacements"));
		}
		assertEquals(2, used.size());
		assertFalse(used.contains(callerOwned));
	}

	@Test
	void emptyBatchesCannotGrowStorageWithoutBound() {
		final RailResource rail = new RailResource("rail", "test", id -> "");
		Runnable submit = () -> {};
		for (int i = 0; i < 100; i++) {
			final Runnable nested = submit;
			submit = () -> rail.batchPlacements(nested);
		}
		submit.run();
		assertEquals(64, ((Deque<?>) read(rail, "availablePlacements")).size());
		assertEquals(0, read(rail, "retainedCapacity"));
	}
}
