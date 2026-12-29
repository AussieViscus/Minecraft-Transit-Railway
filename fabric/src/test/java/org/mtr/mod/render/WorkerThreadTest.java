package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WorkerThreadTest {

	@Test
	@Timeout(10)
	void concurrentTextureRequestsAreDeliveredOnceInProducerOrder() {
		final WorkerThread worker = new WorkerThread();
		final int[] next = new int[4];
		final CountDownLatch start = new CountDownLatch(1);
		final List<CompletableFuture<Void>> producers = new ArrayList<>();
		for (int i = 0; i < next.length; i++) {
			final int source = i;
			producers.add(CompletableFuture.runAsync(() -> {
				try {
					start.await();
				} catch (InterruptedException e) {
					throw new AssertionError(e);
				}
				for (int j = 0; j < 10; j++) {
					final int expected = j;
					worker.scheduleDynamicTextures(() -> assertEquals(expected, next[source]++));
				}
			}));
		}
		start.countDown();
		worker.runTick();
		producers.forEach(CompletableFuture::join);
		for (int i = 0; i <= 40; i++) {
			worker.runTick();
		}
		for (final int delivered : next) {
			assertEquals(10, delivered);
		}
	}
}
