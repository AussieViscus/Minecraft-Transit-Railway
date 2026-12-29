package org.mtr.mod.resource;

import org.mtr.core.data.TransportMode;
import org.mtr.init.VehicleRenderContext;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.mapper.ResourceManagerHelper;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.config.Config;
import org.mtr.mod.render.RenderVehicles;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Optional pack-supplied list of fixed cars to prepare during client resource loading. */
public final class VehiclePreloader {

	private static final List<VehicleResource> CARS = new ArrayList<>();
	private static final List<OptimizedModel> UPLOADS = new ArrayList<>();
	private static final Set<VehicleModel> READING = new LinkedHashSet<>();
	private static final Set<VehicleModel> WAITING = new LinkedHashSet<>();
	private static final Map<Identifier, CompletableFuture<Void>> TEXTURE_READS = new HashMap<>();
	private static final ExecutorService VISIBLE_READERS = readers("MTR visible model reader");
	private static final int MAX_READS = 2;
	private static final int BUFFERS_PER_FRAME = 32;
	private static final int BUFFERS_PER_TITLE_TICK = 128;
	private static CompletableFuture<Void> texturesReady = CompletableFuture.completedFuture(null);
	private static boolean baking;
	private static boolean shareStaticParts;
	private static boolean rendering;
	private static long uploadStart;
	private static final long UPLOAD_NANOS = 3000000;
	private static int pending;

	private VehiclePreloader() {
	}

	// Only prepared fixed models may make incremental progress between
	// ticks. The limit is shared by all visible cars and checked between
	// complete OBJ groups. No GL calls are made by the readers.
	public static void beginFrame() {
		uploadStart = 0;
		rendering = true;
	}

	public static void endFrame() {
		rendering = false;
		// Do not pin both reader slots for a minute if the player left
		// before the first two files were ready. Let active reads finish.
		if (!READING.isEmpty()) {
			for (final VehicleModel model : new ArrayList<>(READING)) {
				if (!WAITING.contains(model) && model.isPrepared()) {
					model.clearPreparedObj();
				}
			}
		}
		WAITING.clear();
	}

	static boolean inFrame() {
		return rendering;
	}

	static boolean hasUploadTime() {
		final long now = System.nanoTime();
		if (uploadStart == 0) {
			uploadStart = now;
		}
		return now - uploadStart < UPLOAD_NANOS;
	}

	static boolean canStartRead(List<VehicleModel> models) {
		if (rendering && READING.size() < MAX_READS && OptimizedRenderer.hasOptimizedRendering()) {
			for (int i = 0; i < models.size(); i++) {
				if (models.get(i).canReadAhead()) {
					return hasUploadTime();
				}
			}
		}
		return false;
	}

	// For cars requested on demand, overlap just two source reads with the
	// existing tick budget. Only the render thread owns this set, requests
	// textures from those models' materials and consumes the results.
	static boolean readAhead(List<VehicleModel> models) {
		if (!rendering || !OptimizedRenderer.hasOptimizedRendering()) {
			return true;
		}
		boolean ready = true;
		for (final VehicleModel model : models) {
			if (model.canReadAhead()) {
				if (model.isPrepared() && hasUploadTime()) {
					model.cachedModel.getWithinFrameBudget();
				} else {
					if (READING.size() < MAX_READS && READING.add(model)) {
						model.readAhead(VISIBLE_READERS);
					}
					WAITING.add(model);
					ready = false;
				}
			}
		}
		return ready;
	}

	static boolean waiting(VehicleModel model) {
		return !WAITING.isEmpty() && WAITING.contains(model);
	}

	static CompletableFuture<Void> prepareGeometry(Runnable work) {
		final CompletableFuture<Void> future = CompletableFuture.runAsync(work, VISIBLE_READERS);
		CachedResource.onRelease(() -> future.cancel(false));
		return future;
	}

	static void finishRead(VehicleModel model) {
		READING.remove(model);
		WAITING.remove(model);
	}

	static CompletableFuture<Void> readTextures(Set<Identifier> textures, Executor executor) {
		// Vanilla returns an already-completed future on a second request for
		// an in-flight ID. Wait for the first decode in both cars instead.
		TEXTURE_READS.values().removeIf(CompletableFuture::isDone);
		final List<CompletableFuture<Void>> requested = new ArrayList<>();
		for (final Identifier texture : textures) {
			try {
				requested.add(TEXTURE_READS.computeIfAbsent(texture, id -> MinecraftClient.getInstance().getTextureManager().loadTextureAsync(id, executor)));
			} catch (Exception e) {
				Init.LOGGER.warn("Could not prepare texture {}", texture, e);
			}
		}
		return CompletableFuture.allOf(requested.toArray(new CompletableFuture<?>[0]));
	}

	private static ExecutorService readers(String name) {
		final int size = Math.min(2, Runtime.getRuntime().availableProcessors());
		final ThreadPoolExecutor executor = new ThreadPoolExecutor(size, size, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
			final Thread thread = new Thread(r, name);
			thread.setDaemon(true);
			return thread;
		});
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	public static void load() {
		if (!OptimizedRenderer.hasOptimizedRendering()) {
			return;
		}
		RenderVehicles.prepareForFleet();
		if (Boolean.getBoolean("mtr.disableVehiclePreload")) {
			return;
		}
		final Set<VehicleResource> cars = new LinkedHashSet<>();
		final Set<String> textures = new LinkedHashSet<>();
		final boolean[] hasList = {false};
		ResourceManagerHelper.readAllResources(new Identifier(Init.MOD_ID, "vehicle_preload.json"), stream -> {
			hasList[0] = true;
			try {
				final VehiclePreloadPlan plan = new VehiclePreloadPlan(Config.readResource(stream).getAsJsonObject());
				final Set<VehicleResource> resolved = new LinkedHashSet<>();
				plan.vehicles.forEach(id -> CustomResourceLoader.getVehicleById(TransportMode.TRAIN, id, vehicle -> {
					if (!vehicle.rightBoolean() && vehicle.left().hasFixedModels()) {
						resolved.add(vehicle.left());
					}
				}));
				if (!resolved.isEmpty()) {
					cars.addAll(resolved);
					textures.addAll(plan.textures);
				}
			} catch (Exception e) {
				Init.LOGGER.warn("Skipping invalid vehicle preload list", e);
			}
		});
		if (!hasList[0]) {
			LegacyVicTrainsPreload.resolve(cars, textures);
		}
		if (cars.isEmpty()) {
			return;
		}

		final long start = System.nanoTime();
		final ExecutorService decoders = readers("MTR vehicle texture reader");
		final ExecutorService meshes = readers("MTR vehicle mesh reader");
		try {
			DynamicTextureCache.instance.prepareFonts(decoders);
			// Vanilla owns the texture, asynchronous decode and render-thread
			// upload. The same resource is used by the ordinary rendering path.
			final List<CompletableFuture<Void>> requested = new ArrayList<>();
			for (final String texture : textures) {
				try {
					requested.add(MinecraftClient.getInstance().getTextureManager().loadTextureAsync(new Identifier(texture), decoders));
				} catch (Exception e) {
					Init.LOGGER.warn("Could not prepare texture {}", texture, e);
				}
			}
			texturesReady = CompletableFuture.allOf(requested.toArray(new CompletableFuture<?>[0]));
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.uploadBatch(() -> bake(new ArrayList<>(cars), meshes, hasList[0]));
		} finally {
			meshes.shutdown();
			decoders.shutdown();
		}
		pending = UPLOADS.size();
		Init.LOGGER.info("Prepared {} vehicles, {} buffers and requested {} textures in {} ms", CARS.size(), pending, textures.size(), (System.nanoTime() - start) / 1000000);
	}

	// Read the next car while the render thread uploads this one. Keep the
	// window small so that only two cars' parsed models need to coexist.
	private static void bake(List<VehicleResource> cars, ExecutorService meshes, boolean listed) {
		baking = true;
		// Rebuilding the closed mesh also changes the renderer's triangle
		// ordering. Preserve the on-demand order for packs without a list.
		shareStaticParts = listed;
		final Map<List<String>, VehicleModel> bogies = listed ? new HashMap<>() : null;
		try {
			int next = 0;
			for (int i = 0; i < cars.size(); i++) {
				while (next < cars.size() && next <= i + 1) {
					cars.get(next++).prepareModels(meshes, bogies);
				}
				final VehicleResource car = cars.get(i);
				try {
					if (car.preload()) {
						CARS.add(car);
					}
				} catch (Exception e) {
					Init.LOGGER.warn("Could not prepare vehicle {}", car.getId(), e);
				} finally {
					car.forEachFixedModel(VehicleModel::clearPreparedObj);
				}
			}
		} finally {
			baking = false;
			shareStaticParts = false;
			cars.forEach(car -> car.forEachFixedModel(VehicleModel::finishBaking));
		}
	}

	// During initial loading, use spare title-screen ticks to prepare the
	// buffers before the first world frame. Shader packs need a world pass.
	public static void prepareTitleBuffers() {
		if (pending > 0 && texturesReady.isDone() && !texturesReady.isCompletedExceptionally() && Utilities.canUseCustomShader()) {
			VehicleRenderContext.use(graphics -> {
				prepareBuffers(graphics, BUFFERS_PER_TITLE_TICK);
				CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.render(false);
				CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.render(true);
			});
		}
	}

	/**
	 * Some drivers defer buffer and texture setup until the first draw.
	 * Touch a bounded batch per world frame with zero-area triangles. This
	 * uses the normal render pass without spawning cars, PIDs or sounds.
	 */
	public static void prepareBuffers(GraphicsHolder graphics) {
		prepareBuffers(graphics, BUFFERS_PER_FRAME);
	}

	private static void prepareBuffers(GraphicsHolder graphics, int count) {
		if (pending == 0 || !texturesReady.isDone()) {
			return;
		}
		graphics.push();
		try {
			graphics.scale(0, 0, 0);
			final int stop = Math.max(0, pending - count);
			while (pending > stop) {
				CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.prepare(UPLOADS.get(--pending), graphics);
			}
		} finally {
			graphics.pop();
		}
	}

	static boolean shareStaticParts() {
		return shareStaticParts;
	}

	static OptimizedModel trackUpload(OptimizedModel model) {
		if (baking) {
			UPLOADS.add(model);
		} else {
			CachedResource.onRelease(model::close);
		}
		return model;
	}

	public static void clear() {
		pending = 0;
		new ArrayList<>(READING).forEach(VehicleModel::clearPreparedObj);
		WAITING.clear();
		TEXTURE_READS.clear();
		texturesReady = CompletableFuture.completedFuture(null);
		CARS.forEach(VehicleResource::releasePreload);
		CARS.clear();
		UPLOADS.forEach(OptimizedModel::close);
		UPLOADS.clear();
	}
}
