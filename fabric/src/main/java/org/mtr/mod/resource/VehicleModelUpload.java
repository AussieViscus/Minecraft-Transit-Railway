package org.mtr.mod.resource;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;

import javax.annotation.Nullable;
import java.util.IdentityHashMap;
import java.util.concurrent.CompletableFuture;

/** One ordered, resumable set of body or bogie meshes for a single car. */
final class VehicleModelUpload {

	final Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> models = new Object2ObjectOpenHashMap<>();
	private final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materials;
	private final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objects;
	private final boolean incremental;
	private int conditionIndex;
	private int partIndex;
	@Nullable
	private OptimizedModel[] parts;
	@Nullable
	private VehicleMesh[] prepared;
	@Nullable
	private CompletableFuture<Void> preparation;
	private static final PartCondition[] CONDITIONS = PartCondition.values();

	boolean contains(PartCondition condition) {
		return materials.containsKey(condition) || objects.containsKey(condition);
	}

	VehicleModelUpload(
			Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materials,
			Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objects,
			boolean incremental
	) {
		this.materials = materials;
		this.objects = objects;
		this.incremental = incremental && materials.isEmpty();
	}

	boolean advance(boolean force) {
		if (conditionIndex == CONDITIONS.length) {
			return true;
		}
		if (!force && preparation != null && !preparation.isDone()) {
			return false;
		}
		final boolean limitTime = !force && incremental && VehiclePreloader.inFrame();
		if (limitTime ? !VehiclePreloader.hasUploadTime() : !CachedResource.takeBudget(force)) {
			return false;
		}
		boolean uploaded = false;
		CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.beginReload();
		try {
			while (conditionIndex < CONDITIONS.length) {
				final PartCondition condition = CONDITIONS[conditionIndex];
				final ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper> groups = materials.get(condition);
				final ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper> objectsForCondition = objects.get(condition);
				final OptimizedModelWrapper materialModel = groups == null ? null : OptimizedModelWrapper.fromMaterialGroups(groups);
				final OptimizedModelWrapper objectModel;
				if (objectsForCondition == null) {
					objectModel = null;
				} else if (limitTime || parts != null) {
					// Keep the exact original group sequence, even for repeated
					// geometry. A forced editor load finishes any partial array.
					if (parts == null) {
						parts = new OptimizedModel[objectsForCondition.size()];
						prepare(objectsForCondition);
					}
					if (preparation != null) {
						if (!force && !preparation.isDone()) {
							return false;
						}
						preparation.join();
						preparation = null;
					}
					while (partIndex < parts.length) {
						// Even if the driver spent the remaining budget setting up
						// GL state, make progress on at least one complete group.
						if (limitTime && uploaded && !VehiclePreloader.hasUploadTime()) {
							return false;
						}
						final VehicleMesh raw = prepared == null ? null : prepared[partIndex];
						parts[partIndex] = raw == null ? OptimizedModelWrapper.upload(objectsForCondition.get(partIndex)) :
								VehiclePreloader.trackUpload(raw.mtr$uploadGeometry());
						partIndex++;
						uploaded = true;
					}
					objectModel = OptimizedModelWrapper.combine(parts);
					parts = null;
					prepared = null;
					partIndex = 0;
				} else {
					objectModel = OptimizedModelWrapper.fromVehicleParts(objectsForCondition);
				}
				models.put(condition, new OptimizedModelWrapper(materialModel, objectModel));
				conditionIndex++;
			}
			return true;
		} finally {
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.finishReload();
		}
	}

	private void prepare(ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper> source) {
		// These are the two CPU passes in OptimizedModel.fromObjModels.
		// Both mutate their input. Finish this condition before the next
		// one, and keep repeated groups on the original sequential path.
		final IdentityHashMap<OptimizedModel.ObjModel, Boolean> unique = new IdentityHashMap<>();
		for (final OptimizedModelWrapper.ObjModelWrapper part : source) {
			unique.put(part.objModel, !unique.containsKey(part.objModel));
		}
		final VehicleMesh[] work = new VehicleMesh[source.size()];
		int faces = 0;
		for (int i = 0; i < source.size(); i++) {
			final Object model = source.get(i).objModel;
			if (model instanceof VehicleMesh && unique.get(model)) {
				work[i] = (VehicleMesh) model;
				faces += work[i].mtr$countFaces();
			}
		}
		if (faces >= 1024) {
			prepared = work;
			preparation = VehiclePreloader.prepareGeometry(() -> {
				for (int i = 0; i < work.length; i++) {
					if (work[i] != null) {
						try {
							work[i].mtr$prepareGeometry();
						} catch (RuntimeException e) {
							// Retry only the failed group on the normal upload path.
							Init.LOGGER.warn("Could not prepare OBJ group {}, retrying on the client", i, e);
							work[i] = null;
						}
					}
				}
			});
		}
	}
}
