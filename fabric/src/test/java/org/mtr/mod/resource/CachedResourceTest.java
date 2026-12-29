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
	void preparedWorkNeitherStealsNorRestoresTheTickBudget() {
		final AtomicInteger work = new AtomicInteger();
		final CachedResource<Integer> first = new CachedResource<>(work::incrementAndGet, 60000);
		final CachedResource<Integer> second = new CachedResource<>(work::incrementAndGet, 60000);
		final CachedResource<Integer> ordinary = new CachedResource<>(work::incrementAndGet, 60000);
		final CachedResource<Integer> other = new CachedResource<>(work::incrementAndGet, 60000);
		CachedResource.tick();
		assertEquals(1, first.getWithinFrameBudget());
		assertEquals(2, ordinary.getData(false));
		assertEquals(3, second.getWithinFrameBudget());
		assertEquals(3, second.getData(false));
		assertNull(other.getData(false));
		CachedResource.tick();
		assertEquals(4, other.getData(false));
	}

	@Test
	void aFrameBudgetDoesNotForceNestedWorkOrKeepFailedResources() {
		final AtomicInteger releases = new AtomicInteger();
		final CachedResource<String> source = new CachedResource<>(() -> "model", 60000);
		final CachedResource<String> prepared = CachedResource.dependent(force -> {
			assertFalse(force);
			CachedResource.onRelease(releases::incrementAndGet);
			return source.getData(force);
		}, 60000);
		CachedResource.tick();
		assertTrue(CachedResource.takeBudget(false));
		assertNull(prepared.getWithinFrameBudget());
		assertEquals(1, releases.get());
		CachedResource.tick();
		assertEquals("model", prepared.getWithinFrameBudget());
		assertFalse(CachedResource.canFetch(false));
		CachedResource.clearAll();
		assertEquals(2, releases.get());
	}

	@Test
	void partialUploadIsReleasedWithTheCarEvenBeforeTheLastStep() {
		final AtomicInteger releases = new AtomicInteger();
		final CachedResource<CachedResource.Loader<Boolean>> car = new CachedResource<>(() -> CachedResource.defer(force -> {
			CachedResource.onRelease(releases::incrementAndGet);
			return force;
		}), -1);
		final CachedResource.Loader<Boolean> pending = car.getData(true);
		assertNotNull(pending);
		assertFalse(pending.load(false));
		assertEquals(0, releases.get());
		CachedResource.tick();
		assertEquals(1, releases.get());
		assertNull(car.getIfPresent());
		final CachedResource.Loader<Boolean> replacement = car.getData(true);
		assertNotNull(replacement);
		assertFalse(replacement.load(false));
		assertTrue(replacement.load(true));
		CachedResource.clearAll();
		assertEquals(3, releases.get());
	}

	@Test
	void nestedUploadsHaveIndependentLifetimesAndCloseOnlyOnce() {
		final AtomicInteger carReleases = new AtomicInteger();
		final AtomicInteger bogieReleases = new AtomicInteger();
		final CachedResource<String> bogie = new CachedResource<>(() -> {
			CachedResource.onRelease(bogieReleases::incrementAndGet);
			return "bogie";
		}, 60000);
		final CachedResource<String> car = new CachedResource<>(() -> {
			CachedResource.onRelease(carReleases::incrementAndGet);
			assertNotNull(bogie.getData(true));
			CachedResource.onRelease(carReleases::incrementAndGet);
			return "car";
		}, -1);
		assertNotNull(car.getData(true));
		CachedResource.tick();
		assertEquals(2, carReleases.get());
		assertEquals(0, bogieReleases.get());
		assertEquals("bogie", bogie.getIfPresent());
		CachedResource.clearAll();
		CachedResource.clearAll();
		assertEquals(2, carReleases.get());
		assertEquals(1, bogieReleases.get());
	}

	@Test
	void failedAndReplacedUploadsDoNotLeakOrCloseTheNextValue() {
		final AtomicInteger attempts = new AtomicInteger();
		final AtomicInteger releases = new AtomicInteger();
		final CachedResource<Integer> resource = new CachedResource<>(() -> {
			CachedResource.onRelease(releases::incrementAndGet);
			final int attempt = attempts.incrementAndGet();
			if (attempt == 1) {
				throw new IllegalStateException();
			}
			return attempt == 2 ? null : attempt;
		}, -1);
		assertThrows(IllegalStateException.class, () -> resource.getData(true));
		assertEquals(1, releases.get());
		assertNull(resource.getData(true));
		assertEquals(2, releases.get());
		assertEquals(3, resource.getData(true));
		assertEquals(4, resource.getData(true));
		assertEquals(3, releases.get());
		resource.retainUntilReload();
		CachedResource.tick();
		assertEquals(3, releases.get());
		assertEquals(4, resource.getData(false));
		CachedResource.clearAll();
		assertEquals(4, releases.get());
	}

	@Test
	void aForcedRequestCompletesPendingDependenciesEvenWithinTheSameTick() {
		final AtomicInteger attempts = new AtomicInteger();
		final CachedResource<String> model = new CachedResource<>(() -> attempts.incrementAndGet() == 1 ? null : "ready", 60000);
		final CachedResource<String> car = CachedResource.dependent(model::getData, 60000);
		CachedResource.tick();
		assertNull(car.getData(false));
		assertNull(car.getData(false));
		assertEquals(1, attempts.get());
		assertEquals("ready", car.getData(true));
		assertEquals("ready", car.getData(false));
		assertEquals(2, attempts.get());
	}

	@Test
	void retainedCarSurvivesExpiryWithoutTakingTheNextTickAndReleasesOnReload() {
		final AtomicInteger releases = new AtomicInteger();
		final CachedResource<Object> car = new CachedResource<>(Object::new, -1, releases::incrementAndGet);
		final CachedResource<Object> other = new CachedResource<>(Object::new, 60000);
		final Object initial = car.getData(true);
		car.retainUntilReload();
		CachedResource.tick();
		assertSame(initial, car.getData(false));
		assertSame(initial, car.getData(true));
		assertNotNull(other.getData(false));
		assertEquals(0, releases.get());

		CachedResource.clearAll();
		CachedResource.clearAll();
		assertEquals(1, releases.get());
		assertNull(car.getIfPresent());
		assertNotSame(initial, car.getData(true));
		CachedResource.tick();
		assertEquals(2, releases.get());
		assertNull(car.getIfPresent());
	}

	@Test
	void retainingAMissingModelDoesNotSuppressALaterRetry() {
		final AtomicInteger tries = new AtomicInteger();
		final CachedResource<String> car = new CachedResource<>(() -> tries.incrementAndGet() == 1 ? null : "ready", -1);
		assertNull(car.getData(true));
		car.retainUntilReload();
		assertEquals("ready", car.getData(true));
		CachedResource.tick();
		assertNull(car.getIfPresent());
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
