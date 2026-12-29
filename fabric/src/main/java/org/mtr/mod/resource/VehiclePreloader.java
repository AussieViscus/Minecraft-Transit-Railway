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
import org.mtr.mod.config.Config;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional pack-supplied list of fixed cars to prepare during client resource loading. */
public final class VehiclePreloader {

	private static final List<VehicleResource> CARS = new ArrayList<>();
	private static final List<OptimizedModel> UPLOADS = new ArrayList<>();
	private static final int BUFFERS_PER_FRAME = 32;
	private static final int BUFFERS_PER_TITLE_TICK = 128;
	private static CompletableFuture<Void> texturesReady = CompletableFuture.completedFuture(null);
	private static boolean baking;
	private static int pending;

	private VehiclePreloader() {
	}

	private static ExecutorService readers(String name) {
		return Executors.newFixedThreadPool(Math.min(2, Runtime.getRuntime().availableProcessors()), r -> {
			final Thread thread = new Thread(r, name);
			thread.setDaemon(true);
			return thread;
		});
	}

	public static void load() {
		if (!OptimizedRenderer.hasOptimizedRendering() || Boolean.getBoolean("mtr.disableVehiclePreload")) {
			return;
		}
		final Set<VehicleResource> cars = new LinkedHashSet<>();
		final Set<String> textures = new LinkedHashSet<>();
		ResourceManagerHelper.readAllResources(new Identifier(Init.MOD_ID, "vehicle_preload.json"), stream -> {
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
		if (cars.isEmpty()) {
			return;
		}

		final long start = System.nanoTime();
		final ExecutorService decoders = readers("MTR vehicle texture reader");
		final ExecutorService meshes = readers("MTR vehicle mesh reader");
		try {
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
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.uploadBatch(() -> bake(new ArrayList<>(cars), meshes));
		} finally {
			meshes.shutdown();
			decoders.shutdown();
		}
		pending = UPLOADS.size();
		Init.LOGGER.info("Prepared {} vehicles, {} buffers and requested {} textures in {} ms", CARS.size(), pending, textures.size(), (System.nanoTime() - start) / 1000000);
	}

	// Read the next car while the render thread uploads this one. Keep the
	// window small so that only two cars' parsed models need to coexist.
	private static void bake(List<VehicleResource> cars, ExecutorService meshes) {
		baking = true;
		try {
			int next = 0;
			for (int i = 0; i < cars.size(); i++) {
				while (next < cars.size() && next <= i + 1) {
					cars.get(next++).forEachFixedModel(model -> model.prepareObj(meshes));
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

	static boolean isBaking() {
		return baking;
	}

	static OptimizedModel trackUpload(OptimizedModel model) {
		if (baking) {
			UPLOADS.add(model);
		}
		return model;
	}

	public static void clear() {
		pending = 0;
		texturesReady = CompletableFuture.completedFuture(null);
		CARS.forEach(VehicleResource::releasePreload);
		CARS.clear();
		UPLOADS.forEach(OptimizedModel::close);
		UPLOADS.clear();
	}
}
