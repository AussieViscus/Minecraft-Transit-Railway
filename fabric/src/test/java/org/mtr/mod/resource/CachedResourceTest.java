package org.mtr.mod.resource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CachedResourceTest {

	@AfterEach
	void clearResources() {
		CachedResource.clearAll();
	}

	@Test
	void nestedMissesUseTheTickBudgetAndNullResultsCanRetry() {
		final AtomicInteger attempts = new AtomicInteger();
		final CachedResource<CachedResource<String>> parent = new CachedResource<>(
				() -> new CachedResource<>(() -> attempts.incrementAndGet() == 1 ? null : "model", 60000), 60000
		);
		CachedResource.tick();
		final CachedResource<String> child = parent.getData(false);
		assertNotNull(child);
		assertNull(child.getData(false));
		assertEquals(0, attempts.get());
		CachedResource.tick();
		assertSame(child, parent.getData(false));
		assertNull(child.getData(false));
		assertNull(child.getData(false));
		assertEquals(1, attempts.get());
		assertEquals("model", child.getData(true));
		assertEquals("model", child.getData(false));
		assertEquals(2, attempts.get());

		CachedResource.clearAll();
		assertNull(parent.getIfPresent());
		assertNull(child.getIfPresent());
		assertNotSame(child, parent.getData(true));
	}

	@Test
	void expiryRemovesPopulatedFormationsOnceAndAllowsRevisits() {
		final Map<Integer, CachedResource<Object>> owner = new HashMap<>();
		final AtomicInteger evictions = new AtomicInteger();
		for (int visit = 0; visit < 10; visit++) {
			final CachedResource<Object> resource = new CachedResource<>(Object::new, -1, () -> {
				owner.remove(0);
				evictions.incrementAndGet();
			});
			owner.put(0, resource);
			assertNotNull(resource.getData(true));
			CachedResource.tick();
			assertNull(resource.getIfPresent());
			assertTrue(owner.isEmpty());
			CachedResource.tick();
			assertEquals(visit + 1, evictions.get());
		}
	}
}
