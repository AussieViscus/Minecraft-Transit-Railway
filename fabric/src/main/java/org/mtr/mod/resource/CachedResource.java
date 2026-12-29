package org.mtr.mod.resource;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.function.Supplier;

public final class CachedResource<T> {

	@Nullable
	private T data;
	private long expiry;
	@Nullable
	private Entry entry;
	private boolean retained;

	private final Loader<T> dataSupplier;
	private final long lifespan;
	@Nullable
	private final Runnable onExpire;

	private static boolean canFetchCache;
	// The pack or the parent cache owns each supplier and its captured model data.
	private static final ArrayList<Entry> ACTIVE_RESOURCES = new ArrayList<>();
	private static final ThreadLocal<Entry> LOADING = new ThreadLocal<>();

	public CachedResource(final Supplier<T> dataSupplier, final long lifespan) {
		this(dataSupplier, lifespan, null);
	}

	CachedResource(Supplier<T> dataSupplier, long lifespan, @Nullable Runnable onExpire) {
		this(ignored -> dataSupplier.get(), lifespan, onExpire);
	}

	// A visible car can start loading lazily and then be opened in the
	// resource editor. Its dependencies must use the current caller's mode.
	static <T> CachedResource<T> dependent(Loader<T> loader, long lifespan) {
		return new CachedResource<>(loader, lifespan, null);
	}

	private CachedResource(Loader<T> dataSupplier, long lifespan, @Nullable Runnable onExpire) {
		this.dataSupplier = dataSupplier;
		this.lifespan = lifespan;
		this.onExpire = onExpire;
	}

	@Nullable
	public T getData(boolean force) {
		return getData(force, false);
	}

	// The vehicle uploader has already checked its shared per-frame limit.
	// Do not use up the general cache's one miss per tick as well, or
	// accidentally force any nested, unprepared dependency.
	@Nullable
	T getWithinFrameBudget() {
		return getData(false, true);
	}

	@Nullable
	private T getData(boolean force, boolean frameBudget) {
		if (!retained && (frameBudget || canFetch(force))) {
			final long currentMillis = System.currentTimeMillis();
			if (data == null || currentMillis > expiry) {
				load(force);
				if (!frameBudget) {
					canFetchCache = false;
				}
			}
			expiry = currentMillis + lifespan;
		}
		return data;
	}

	private void load(boolean force) {
		final Entry next = new Entry(this);
		try {
			data = next.run(dataSupplier, force);
		} catch (RuntimeException | Error e) {
			next.release();
			throw e;
		}
		if (entry != null) {
			// A forced replacement may precede the next expiry sweep.
			entry.release();
			entry.clear();
		}
		if (data == null) {
			next.release();
		}
		if (data != null || entry != null) {
			entry = next;
			ACTIVE_RESOURCES.add(next);
		}
	}

	// A car's later upload steps share the lifetime of its layout. This
	// also releases partially built cars if the player leaves or reloads.
	static <T> Loader<T> defer(Loader<T> loader) {
		final Entry owner = LOADING.get();
		return force -> owner.run(loader, force);
	}

	static boolean takeBudget(boolean force) {
		if (!canFetch(force)) {
			return false;
		}
		canFetchCache = false;
		return true;
	}

	// Each nested load owns only its own uploads. Keep the close actions
	// with the weak entry so that even a discarded formation releases them.
	static void onRelease(Runnable cleanup) {
		final Entry loading = LOADING.get();
		if (loading != null) {
			if (loading.releases == null) {
				loading.releases = new ArrayList<>();
			}
			loading.releases.add(cleanup);
		}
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
		entry = null;
		if (onExpire != null) {
			onExpire.run();
		}
	}

	public static void tick() {
		canFetchCache = true;
		final long currentMillis = System.currentTimeMillis();
		ACTIVE_RESOURCES.removeIf(reference -> {
			final CachedResource<?> resource = reference.get();
			if (resource != null && resource.data != null && currentMillis <= resource.expiry) {
				return false;
			}
			reference.release();
			if (resource != null) {
				resource.expire();
			}
			return true;
		});
	}

	public static void clearAll() {
		ACTIVE_RESOURCES.forEach(reference -> {
			reference.release();
			final CachedResource<?> resource = reference.get();
			if (resource != null) {
				resource.expire();
			}
		});
		ACTIVE_RESOURCES.clear();
	}

	private static final class Entry extends WeakReference<CachedResource<?>> {

		@Nullable
		private ArrayList<Runnable> releases;

		private Entry(CachedResource<?> resource) {
			super(resource);
		}

		private <T> T run(Loader<T> loader, boolean force) {
			final Entry parent = LOADING.get();
			LOADING.set(this);
			try {
				return loader.load(force);
			} finally {
				LOADING.set(parent);
			}
		}

		private void release() {
			if (releases != null) {
				releases.forEach(Runnable::run);
				releases = null;
			}
		}
	}

	@FunctionalInterface
	interface Loader<T> {
		@Nullable
		T load(boolean force);
	}
}
