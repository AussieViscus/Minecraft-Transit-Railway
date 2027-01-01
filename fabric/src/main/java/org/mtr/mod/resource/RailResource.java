package org.mtr.mod.resource;

import org.mtr.core.serializer.ReaderBase;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.config.Config;
import org.mtr.mod.generated.resource.RailResourceSchema;
import org.mtr.mod.render.DynamicVehicleModel;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;
import org.mtr.mod.render.RailInstances;
import org.mtr.mod.render.StoredMatrixTransformations;

import javax.annotation.Nullable;
import java.util.ArrayDeque;

public final class RailResource extends RailResourceSchema implements StoredModelResourceBase {

	public final boolean shouldPreload;
	private final CachedResource<ObjectObjectImmutablePair<OptimizedModelWrapper, DynamicVehicleModel>> cachedRailResource;
	@Nullable
	private Placements activePlacements;
	private final ArrayDeque<OptimizedPlacements> availablePlacements = new ArrayDeque<>(4);
	private int retainedCapacity;

	public RailResource(ReaderBase readerBase, ResourceProvider resourceProvider) {
		super(readerBase, resourceProvider);
		updateData(readerBase);
		shouldPreload = Config.getClient().matchesPreloadResourcePattern(id);
		cachedRailResource = new CachedResource<>(() -> {
			final ObjectObjectImmutablePair<OptimizedModelWrapper, DynamicVehicleModel> models = load(modelResource, textureResource, flipTextureV, 0, resourceProvider);
			if (models.left() != null) RailInstances.enable(models.left().optimizedModel);
			return models;
		}, shouldPreload ? Integer.MAX_VALUE : VehicleModel.MODEL_LIFESPAN);
	}

	/**
	 * Used to create the default rail
	 */
	public RailResource(String id, String name, ResourceProvider resourceProvider) {
		super(id, name, "777777", "", "", false, 0, 0, resourceProvider);
		shouldPreload = false;
		cachedRailResource = new CachedResource<>(() -> null, Integer.MAX_VALUE);
	}

	@Override
	@Nullable
	public OptimizedModelWrapper getOptimizedModel() {
		final ObjectObjectImmutablePair<OptimizedModelWrapper, DynamicVehicleModel> railResource = cachedRailResource.getData(false);
		return railResource == null ? null : railResource.left();
	}

	@Override
	@Nullable
	public DynamicVehicleModel getDynamicVehicleModel() {
		final ObjectObjectImmutablePair<OptimizedModelWrapper, DynamicVehicleModel> railResource = cachedRailResource.getData(false);
		return railResource == null ? null : railResource.right();
	}

	@Override
	public void preload() {
		cachedRailResource.getData(true);
	}

	public String getId() {
		return id;
	}

	public String getName() {
		return TextHelper.translatable(name).getString();
	}

	public int getColor() {
		return CustomResourceTools.colorStringToInt(color);
	}

	public double getRepeatInterval() {
		return repeatInterval;
	}

	public double getModelYOffset() {
		return modelYOffset;
	}

	public Placements newPlacements() {
		// The caller owns the returned collection, including its lifetime.
		return OptimizedRenderer.hasOptimizedRendering() ? new OptimizedPlacements() : this::render;
	}

	/** Collect the final transforms after any add-on has adjusted the individual model submissions. */
	public void batchPlacements(Runnable submit) {
		final Placements previous = activePlacements;
		final OptimizedPlacements batch;
		if (!OptimizedRenderer.hasOptimizedRendering()) {
			batch = null;
		} else if (availablePlacements.isEmpty()) {
			batch = new OptimizedPlacements();
		} else {
			batch = availablePlacements.removeFirst();
			retainedCapacity -= batch.lights.elements().length;
		}
		try {
			activePlacements = batch;
			submit.run();
		} finally {
			activePlacements = previous;
			if (batch != null) {
				if (batch.hasModel) {
					batch.submitted = true;
				} else {
					batch.release();
				}
			}
		}
	}

	@Override
	public void render(StoredMatrixTransformations placement, int light) {
		if (activePlacements == null) {
			StoredModelResourceBase.super.render(placement, light);
		} else {
			activePlacements.render(placement, light);
		}
	}

	@FunctionalInterface
	public interface Placements {
		void render(StoredMatrixTransformations placement, int light);
	}

	/** The placements of one rail style in this pass, queued in their original order. */
	private final class OptimizedPlacements implements Placements {

		private final ObjectArrayList<StoredMatrixTransformations> transforms = new ObjectArrayList<>();
		private final IntArrayList lights = new IntArrayList();
		private boolean requestedModel;
		private boolean hasModel;
		private boolean submitted;

		// A scheduled callback still owns its transforms and lights until it
		// has queued the last model. Reuse only empty, bounded lists from
		// batchPlacements. Never keep a world, transform or light across draws.
		private void release() {
			transforms.clear();
			lights.clear();
			requestedModel = false;
			hasModel = false;
			submitted = false;
			final int capacity = lights.elements().length;
			if (availablePlacements.size() < 64 && capacity <= 4096 - retainedCapacity) {
				retainedCapacity += capacity;
				availablePlacements.addLast(this);
			}
		}

		@Override
		public void render(StoredMatrixTransformations placement, int light) {
			if (!requestedModel) {
				requestedModel = true;
				final OptimizedModelWrapper model = getOptimizedModel();
				hasModel = model != null;
				if (hasModel) {
					MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphics, offset) -> {
						for (int i = 0; i < transforms.size(); i++) {
							transforms.get(i).transform(graphics, offset);
							CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(model, graphics, lights.getInt(i));
							graphics.pop();
						}
						if (submitted) {
							release();
						}
					});
				}
			}
			if (hasModel) {
				transforms.add(placement);
				lights.add(light);
			}
		}
	}

	public static String getIdWithoutDirection(String id) {
		return id.endsWith("_1") || id.endsWith("_2") ? id.substring(0, id.length() - 2) : id;
	}
}
