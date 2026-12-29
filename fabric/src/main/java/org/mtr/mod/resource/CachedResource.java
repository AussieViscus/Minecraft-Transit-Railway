package org.mtr.mod.resource;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.function.Supplier;

public final class CachedResource<T> {

	@Nullable
	private T data;
	private long expiry;
	private boolean tracked;
	private boolean retained;

	private final Supplier<T> dataSupplier;
	private final long lifespan;
	@Nullable
	private final Runnable onExpire;

	private static boolean canFetchCache;
	// The pack or the parent cache owns each supplier and its captured model data.
	private static final ArrayList<WeakReference<CachedResource<?>>> ACTIVE_RESOURCES = new ArrayList<>();

	public CachedResource(final Supplier<T> dataSupplier, final long lifespan) {
		this(dataSupplier, lifespan, null);
	}

	CachedResource(Supplier<T> dataSupplier, long lifespan, @Nullable Runnable onExpire) {
		this.dataSupplier = dataSupplier;
		this.lifespan = lifespan;
		this.onExpire = onExpire;
	}

	@Nullable
	public T getData(boolean force) {
		if (!retained && canFetch(force)) {
			final long currentMillis = System.currentTimeMillis();
			if (data == null || currentMillis > expiry) {
				data = dataSupplier.get();
				canFetchCache = false;
				if (data != null && !tracked) {
					ACTIVE_RESOURCES.add(new WeakReference<>(this));
					tracked = true;
				}
			}
			expiry = currentMillis + lifespan;
		}
		return data;
	}

	@Nullable
	T getIfPresent() {
		return data;
	}

	/** Retain a completed value only for the lifetime of its current pack. */
	void retainUntilReload() {
		if (data != null) {
			retained = true;
			expiry = Long.MAX_VALUE;
		}
	}

	static boolean canFetch(boolean force) {
		return force || canFetchCache;
	}

	private void expire() {
		data = null;
		retained = false;
		tracked = false;
		if (onExpire != null) {
			onExpire.run();
		}
	}

	public static void tick() {
		canFetchCache = true;
		final long currentMillis = System.currentTimeMillis();
		ACTIVE_RESOURCES.removeIf(reference -> {
			final CachedResource<?> resource = reference.get();
			if (resource == null) {
				return true;
			} else if (resource.data == null || currentMillis > resource.expiry) {
				resource.expire();
				return true;
			} else {
				return false;
			}
		});
	}

	public static void clearAll() {
		ACTIVE_RESOURCES.forEach(reference -> {
			final CachedResource<?> resource = reference.get();
			if (resource != null) {
				resource.expire();
			}
		});
		ACTIVE_RESOURCES.clear();
	}
}
