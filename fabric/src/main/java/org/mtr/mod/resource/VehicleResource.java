package org.mtr.mod.resource;

import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.*;
import org.mtr.mapping.holder.Box;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.Keys;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.generated.resource.VehicleResourceSchema;
import org.mtr.mod.render.DynamicVehicleModel;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;
import org.mtr.mod.render.StoredMatrixTransformations;
import org.mtr.mod.sound.BlendedVehicleSound;
import org.mtr.mod.sound.BveVehicleSound;
import org.mtr.mod.sound.BveVehicleSoundConfig;
import org.mtr.mod.sound.LegacyVehicleSound;
import org.mtr.mod.sound.VehicleSoundBase;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class VehicleResource extends VehicleResourceSchema {

	public final Supplier<VehicleSoundBase> createVehicleSoundBase;
	private int audibleDistance;
	public final boolean shouldPreload;
	@Nullable
	private VehicleResourceCache preloaded;
	@Nullable
	private final LegacyVehicleSupplier<ObjectArrayList<VehicleModel>> extraModelsSupplier;
	private final Long2ObjectOpenHashMap<CachedResource<VehicleModels>> cachedVehicleResource = new Long2ObjectOpenHashMap<>();

	private static final boolean[][] CHRISTMAS_LIGHT_STAGES = {
			{true, false, false, false},
			{false, true, false, false},
			{false, false, true, false},
			{false, false, false, true},
			{true, false, false, false},
			{false, true, false, false},
			{false, false, true, false},
			{false, false, false, true},

			{true, true, false, false},
			{false, true, true, false},
			{false, false, true, true},
			{true, false, false, true},
			{true, true, false, false},
			{false, true, true, false},
			{false, false, true, true},
			{true, false, false, true},

			{true, false, true, false},
			{false, true, false, true},
			{true, false, true, false},
			{false, true, false, true},
			{true, false, true, false},
			{false, true, false, true},
			{true, false, true, false},
			{false, true, false, true},

			{true, false, false, false},
			{true, true, false, false},
			{true, true, true, false},
			{true, true, true, true},
			{false, true, false, false},
			{false, true, true, false},
			{false, true, true, true},
			{true, true, true, true},
			{false, false, true, false},
			{false, false, true, true},
			{true, false, true, true},
			{true, true, true, true},
			{false, false, false, true},
			{true, false, false, true},
			{true, true, false, true},
			{true, true, true, true},

			{false, false, false, false},
			{true, true, true, true},
			{true, true, true, true},
			{true, true, true, true},
			{false, false, false, false},
			{true, true, true, true},
			{true, true, true, true},
			{true, true, true, true},
	};

	public VehicleResource(ReaderBase readerBase, @Nullable LegacyVehicleSupplier<ObjectArrayList<VehicleModel>> extraModelsSupplier, ResourceProvider resourceProvider) {
		super(readerBase, resourceProvider);
		updateData(readerBase);
		this.extraModelsSupplier = extraModelsSupplier;
		createVehicleSoundBase = createVehicleSoundBaseInitializer();
		shouldPreload = Config.getClient().matchesPreloadResourcePattern(id);
		if (shouldPreload) {
			models.forEach(model -> model.shouldPreload = true);
		}
	}

	public VehicleResource(ReaderBase readerBase, ResourceProvider resourceProvider) {
		this(readerBase, null, resourceProvider);
	}

	VehicleResource(
			String id,
			String name,
			String color,
			TransportMode transportMode,
			double length,
			double width,
			double bogie1Position,
			double bogie2Position,
			double couplingPadding1,
			double couplingPadding2,
			String description,
			String wikipediaArticle,
			ObjectArrayList<String> tags,
			ObjectArrayList<VehicleModel> models,
			ObjectArrayList<VehicleModel> bogie1Models,
			ObjectArrayList<VehicleModel> bogie2Models,
			boolean hasGangway1,
			boolean hasGangway2,
			boolean hasBarrier1,
			boolean hasBarrier2,
			double legacyRiderOffset,
			String bveSoundBaseResource,
			String legacySpeedSoundBaseResource,
			long legacySpeedSoundCount,
			boolean legacyUseAccelerationSoundsWhenCoasting,
			boolean legacyConstantPlaybackSpeed,
			String legacyDoorSoundBaseResource,
			double legacyDoorCloseSoundTime,
			ResourceProvider resourceProvider
	) {
		super(
				id,
				name,
				color,
				transportMode,
				length,
				width,
				bogie1Position,
				bogie2Position,
				couplingPadding1,
				couplingPadding2,
				description,
				wikipediaArticle,
				hasGangway1,
				hasGangway2,
				hasBarrier1,
				hasBarrier2,
				legacyRiderOffset,
				bveSoundBaseResource,
				legacySpeedSoundBaseResource,
				legacySpeedSoundCount,
				legacyUseAccelerationSoundsWhenCoasting,
				legacyConstantPlaybackSpeed,
				legacyDoorSoundBaseResource,
				legacyDoorCloseSoundTime,
				resourceProvider
		);
		this.tags.addAll(tags);
		this.models.addAll(models);
		this.bogie1Models.addAll(bogie1Models);
		this.bogie2Models.addAll(bogie2Models);
		this.extraModelsSupplier = null;
		createVehicleSoundBase = createVehicleSoundBaseInitializer();
		shouldPreload = Config.getClient().matchesPreloadResourcePattern(id);
		if (shouldPreload) {
			models.forEach(model -> model.shouldPreload = true);
		}
	}

	@Nonnull
	@Override
	protected ResourceProvider modelsResourceProviderParameter() {
		return resourceProvider;
	}

	@Nonnull
	@Override
	protected ResourceProvider bogie1ModelsResourceProviderParameter() {
		return resourceProvider;
	}

	@Nonnull
	@Override
	protected ResourceProvider bogie2ModelsResourceProviderParameter() {
		return resourceProvider;
	}

	@Nullable
	public VehicleResourceCache getCachedVehicleResource(int carNumber, int totalCars, boolean force) {
		if (preloaded != null) {
			return preloaded;
		}
		final long key = getModelKey(carNumber, totalCars);
		final CachedResource<VehicleModels> cache = cachedVehicleResource.get(key);
		final VehicleModels vehicleModels;
		if (cache == null) {
			// A fixed car's first cache only collects its existing model
			// references. Let independent OBJ sources start reading without
			// waiting a whole client tick for each car in front of them.
			final boolean enqueue = !force && hasFixedModels() && VehiclePreloader.canStartRead(models);
			if (!enqueue && !CachedResource.canFetch(force)) {
				return null;
			}
			final CachedResource<VehicleModels> newCache = cachedVehicleResourceInitializer(carNumber, totalCars, key);
			vehicleModels = enqueue ? newCache.getWithinFrameBudget() : newCache.getData(force);
			cachedVehicleResource.put(key, newCache);
		} else {
			vehicleModels = cache.getData(force);
		}
		if (vehicleModels == null) {
			return null;
		}
		if (!force && vehicleModels.cache.getIfPresent() == null && hasFixedModels() && !VehiclePreloader.readAhead(vehicleModels.modelsToInitialize)) {
			return null;
		}
		final VehicleResourceCacheHolder holder = vehicleModels.cache.getData(force);
		return holder == null ? null : holder.getData(force);
	}

	public void queue(StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle, int carNumber, int totalCars, int light, boolean noOpenDoorways) {
		final VehicleResourceCache vehicleResourceCache = getCachedVehicleResource(carNumber, totalCars, false);
		if (vehicleResourceCache != null) {
			if (noOpenDoorways) {
				queue(vehicleResourceCache.optimizedModelsDoorsClosed, storedMatrixTransformations, vehicle, carNumber, light, true);
			} else {
				queue(vehicleResourceCache.optimizedModels, storedMatrixTransformations, vehicle, carNumber, light, false);
			}
		}
	}

	public void queueBogie(int bogieIndex, StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle, int light) {
		final VehicleResourceCache vehicleResourceCache = getCachedVehicleResource(0, 1, false);
		if (vehicleResourceCache != null && Utilities.isBetween(bogieIndex, 0, 1)) {
			queue(bogieIndex == 0 ? vehicleResourceCache.optimizedModelsBogie1 : vehicleResourceCache.optimizedModelsBogie2, storedMatrixTransformations, vehicle, -1, light, true);
		}
	}

	public String getId() {
		return id;
	}

	public MutableText getName() {
		return TextHelper.translatable(name);
	}

	public int getColor() {
		return CustomResourceTools.colorStringToInt(color);
	}

	public TransportMode getTransportMode() {
		return transportMode;
	}

	public VehicleCar toVehicleCar() {
		return new VehicleCar(id, length, width, bogie1Position, bogie2Position, couplingPadding1, couplingPadding2,
				(hornLowSoundResource.isEmpty() ? 0 : 1) | (hornHighSoundResource.isEmpty() ? 0 : 2));
	}

	public double getLength() {
		return length;
	}

	public double getWidth() {
		return width;
	}

	public double getBogie1Position() {
		return bogie1Position;
	}

	public double getBogie2Position() {
		return bogie2Position;
	}

	public double getCouplingPadding1() {
		return couplingPadding1;
	}

	public double getCouplingPadding2() {
		return couplingPadding2;
	}

	public MutableText getDescription() {
		return TextHelper.translatable(description);
	}

	public String getWikipediaArticle() {
		return wikipediaArticle;
	}

	public void iterateModels(int carNumber, int totalCars, ModelConsumer modelConsumer) {
		iterateModels(getAllModels(carNumber, totalCars), modelConsumer);
	}

	public void iterateBogieModels(int bogieIndex, ModelConsumer modelConsumer) {
		if (Utilities.isBetween(bogieIndex, 0, 1)) {
			iterateModels(bogieIndex == 0 ? bogie1Models : bogie2Models, modelConsumer);
		}
	}

	VehicleResource withHorns(String low, String high, String lowLoop, String highLoop) {
		hornLowSoundResource = low;
		hornHighSoundResource = high;
		hornLowLoop = lowLoop;
		hornHighLoop = highLoop;
		return this;
	}

	public String getHornSound(boolean high) {
		return high ? hornHighSoundResource : hornLowSoundResource;
	}

	public String getHornLoop(boolean high) {
		return high ? hornHighLoop : hornLowLoop;
	}

	public VehicleResourceWrapper toVehicleResourceWrapper() {
		final int carNumber = id.endsWith("trailer") ? 1 : id.endsWith("cab_2") ? 2 : 0;
		final int totalCars = id.endsWith("cab_3") ? 1 : 3;
		getCachedVehicleResource(carNumber, totalCars, true);
		return new VehicleResourceWrapper(
				id,
				name,
				color,
				transportMode,
				length,
				width,
				bogie1Position,
				bogie2Position,
				couplingPadding1,
				couplingPadding2,
				description,
				wikipediaArticle,
				tags,
				getAllModels(carNumber, totalCars).stream().map(VehicleModel::toVehicleModelWrapper).collect(Collectors.toCollection(ObjectArrayList::new)),
				bogie1Models.stream().map(VehicleModel::toVehicleModelWrapper).collect(Collectors.toCollection(ObjectArrayList::new)),
				bogie2Models.stream().map(VehicleModel::toVehicleModelWrapper).collect(Collectors.toCollection(ObjectArrayList::new)),
				hasGangway1,
				hasGangway2,
				hasBarrier1,
				hasBarrier2,
				legacyRiderOffset,
				bveSoundBaseResource,
				legacySpeedSoundBaseResource,
				legacySpeedSoundCount,
				legacyUseAccelerationSoundsWhenCoasting,
				legacyConstantPlaybackSpeed,
				legacyDoorSoundBaseResource,
				legacyDoorCloseSoundTime
		).withHorns(hornLowSoundResource, hornHighSoundResource, hornLowLoop, hornHighLoop);
	}

	public void writeMinecraftResource(ObjectArraySet<MinecraftModelResource> minecraftModelResources, ObjectArraySet<String> minecraftTextureResources) {
		models.forEach(vehicleModel -> {
			minecraftModelResources.add(vehicleModel.getAsMinecraftResource());
			vehicleModel.addToTextureResource(minecraftTextureResources);
		});
		bogie1Models.forEach(vehicleModel -> {
			minecraftModelResources.add(vehicleModel.getAsMinecraftResource());
			vehicleModel.addToTextureResource(minecraftTextureResources);
		});
		bogie2Models.forEach(vehicleModel -> {
			minecraftModelResources.add(vehicleModel.getAsMinecraftResource());
			vehicleModel.addToTextureResource(minecraftTextureResources);
		});
	}

	public boolean hasGangway1() {
		return hasGangway1;
	}

	public boolean hasGangway2() {
		return hasGangway2;
	}

	public boolean hasBarrier1() {
		return hasBarrier1;
	}

	public boolean hasBarrier2() {
		return hasBarrier2;
	}

	boolean hasFixedModels() {
		return extraModelsSupplier == null;
	}

	boolean hasFixedObjIn(String folder) {
		return hasFixedModels() && models.stream().anyMatch(model -> model.isObjIn(folder));
	}

	void forEachFixedModel(Consumer<VehicleModel> consumer) {
		if (hasFixedModels()) {
			models.forEach(consumer);
			bogie1Models.forEach(consumer);
			bogie2Models.forEach(consumer);
		}
	}

	void prepareModels(Executor executor, @Nullable Map<List<String>, VehicleModel> bogies) {
		models.forEach(model -> model.prepareObj(executor));
		bogie1Models.forEach(model -> model.prepareBogie(executor, bogies));
		bogie2Models.forEach(model -> model.prepareBogie(executor, bogies));
	}

	// Only fixed vehicles can share a baked result across all formations.
	boolean preload() {
		if (!hasFixedModels()) {
			return false;
		}
		preloaded = getCachedVehicleResource(0, 0, true);
		if (preloaded == null) {
			return false;
		}
		forEachFixedModel(model -> model.cachedModel.retainUntilReload());
		// The completed result owns only the uploaded meshes, floors and
		// doorways. Drop the nested suppliers that capture the source meshes.
		cachedVehicleResource.clear();
		return true;
	}

	void releasePreload() {
		preloaded = null;
	}

	private ObjectArrayList<VehicleModel> getAllModels(int carNumber, int totalCars) {
		if (extraModelsSupplier == null) {
			return models;
		} else {
			final CachedResource<VehicleModels> cache = cachedVehicleResource.get(getModelKey(carNumber, totalCars));
			final VehicleModels vehicleModels = cache == null ? null : cache.getIfPresent();
			return vehicleModels == null ? new ObjectArrayList<>() : vehicleModels.allModels;
		}
	}

	private long getModelKey(int carNumber, int totalCars) {
		return extraModelsSupplier == null ? 0 : ((long) carNumber << 32) | (totalCars & 0xFFFFFFFFL);
	}

	public static boolean matchesCondition(VehicleExtension vehicle, PartCondition partCondition, boolean noOpenDoorways) {
		return matchesCondition(vehicle, partCondition, noOpenDoorways, -1);
	}

	static boolean matchesCondition(VehicleExtension vehicle, PartCondition partCondition, boolean noOpenDoorways, int carNumber) {
		switch (partCondition) {
			case OUTER_CAR:
			case LEADING_CAB:
			case TRAILING_CAB:
			case FREE_END_1:
			case FREE_END_2:
			case COUPLED_END_1:
			case COUPLED_END_2:
				return partCondition.matchesEnd(carNumber, vehicle.vehicleExtraData.immutableVehicleCars.size(), vehicle.getIsOnRoute(), vehicle.getReversed());
			case AT_DEPOT:
				return !vehicle.getIsOnRoute();
			case ON_ROUTE_FORWARDS:
				return vehicle.getIsOnRoute() && !vehicle.getReversed();
			case ON_ROUTE_BACKWARDS:
				return vehicle.getIsOnRoute() && vehicle.getReversed();
			case DOORS_CLOSED:
				return vehicle.persistentVehicleData.getDoorValue() == 0 && noOpenDoorways;
			case DOORS_OPENED:
				return vehicle.persistentVehicleData.getDoorValue() > 0 || !noOpenDoorways;
			default:
				return getChristmasLightState(partCondition);
		}
	}

	public void collectTags(Object2ObjectAVLTreeMap<String, Object2ObjectAVLTreeMap<String, ObjectArrayList<String>>> tagMap) {
		tags.forEach(tag -> {
			final String[] tagSplit = tag.split(":");
			if (tagSplit.length == 2) {
				tagMap.computeIfAbsent(tagSplit[0], key -> new Object2ObjectAVLTreeMap<>()).computeIfAbsent(tagSplit[1], key -> new ObjectArrayList<>()).add(id);
			}
		});
	}

	private CachedResource<VehicleModels> cachedVehicleResourceInitializer(int carNumber, int totalCars, long key) {
		final int modelLifespan = shouldPreload ? Integer.MAX_VALUE : VehicleModel.MODEL_LIFESPAN;
		return new CachedResource<>(() -> {
			final ObjectArrayList<VehicleModel> allModelsList = new ObjectArrayList<>(models);

			if (extraModelsSupplier != null) {
				final long startMillis = System.currentTimeMillis();
				allModelsList.addAll(extraModelsSupplier.apply(carNumber, totalCars));
				final long endMillis = System.currentTimeMillis();
				if (endMillis - startMillis >= 100) {
					Init.LOGGER.warn("[{}] Model loading took {} ms, which is longer than usual!", id, endMillis - startMillis);
				}
			}

			final ObjectArrayList<VehicleModel> modelsToInitialize = new ObjectArrayList<>();
			modelsToInitialize.addAll(allModelsList);
			modelsToInitialize.addAll(bogie1Models);
			modelsToInitialize.addAll(bogie2Models);

			return new VehicleModels(allModelsList, modelsToInitialize, CachedResource.dependent(force -> {
				for (final VehicleModel vehicleModel : modelsToInitialize) {
					final DynamicVehicleModel dynamicVehicleModel = vehicleModel.getModel(force);
					if (dynamicVehicleModel == null) {
						return null;
					}
				}

				final ObjectArrayList<Box> floors = new ObjectArrayList<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsModel = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsModelDoorsClosed = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsBogie1Model = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsBogie2Model = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objModelsModel = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objModelsModelDoorsClosed = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objModelsBogie1Model = new Object2ObjectOpenHashMap<>();
				final Object2ObjectOpenHashMap<PartCondition, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>> objModelsBogie2Model = new Object2ObjectOpenHashMap<>();

				final ObjectArrayList<Box> doorways = new ObjectArrayList<>();
				forEachNonNull(allModelsList, dynamicVehicleModel -> dynamicVehicleModel.writeFloorsAndDoorways(floors, doorways, materialGroupsModel, materialGroupsModelDoorsClosed, objModelsModel, objModelsModelDoorsClosed), force);

				if (floors.isEmpty() && doorways.isEmpty()) {
					Init.LOGGER.info("[{}] No floors or doorways found in vehicle models", id);
					final double x1 = width / 2 + 0.25;
					final double x2 = width / 2 + 0.5;
					final double y = 1 + legacyRiderOffset;
					final double z = length / 2 - 0.5;
					floors.add(new Box(-x1, y, -z, x1, y, z));
					for (double j = -z; j <= z + 0.001; j++) {
						doorways.add(new Box(-x1, y, j, -x2, y, j + 1));
						doorways.add(new Box(x1, y, j, x2, y, j + 1));
					}
				}

				forEachNonNull(allModelsList, dynamicVehicleModel -> dynamicVehicleModel.modelProperties.iterateParts(modelPropertiesPart -> modelPropertiesPart.mapDoors(doorways)), force);
				forEachNonNull(bogie1Models, dynamicVehicleModel -> dynamicVehicleModel.writeFloorsAndDoorways(new ObjectArrayList<>(), new ObjectArrayList<>(), new Object2ObjectOpenHashMap<>(), materialGroupsBogie1Model, new Object2ObjectOpenHashMap<>(), objModelsBogie1Model), force);
				forEachNonNull(bogie2Models, dynamicVehicleModel -> dynamicVehicleModel.writeFloorsAndDoorways(new ObjectArrayList<>(), new ObjectArrayList<>(), new Object2ObjectOpenHashMap<>(), materialGroupsBogie2Model, new Object2ObjectOpenHashMap<>(), objModelsBogie2Model), force);

				final boolean incremental = hasFixedModels() && CustomResourceLoader.isPackProvider(resourceProvider) && OptimizedRenderer.hasOptimizedRendering() && !Keys.DEBUG;
				return new VehicleResourceCacheHolder(new ObjectImmutableList<>(floors), new ObjectImmutableList<>(doorways),
						new VehicleModelUpload(materialGroupsModel, objModelsModel, incremental),
						new VehicleModelUpload(materialGroupsModelDoorsClosed, objModelsModelDoorsClosed, incremental),
						new VehicleModelUpload(materialGroupsBogie1Model, objModelsBogie1Model, incremental),
						new VehicleModelUpload(materialGroupsBogie2Model, objModelsBogie2Model, incremental));
			}, modelLifespan));
		}, modelLifespan, () -> {
			cachedVehicleResource.remove(key);
			forEachFixedModel(VehicleModel::clearPreparedObj);
		});
	}

	public int getAudibleDistance() {
		return audibleDistance;
	}

	private Supplier<VehicleSoundBase> createVehicleSoundBaseInitializer() {
		if (bveSoundBaseResource.isEmpty()) {
			final LegacyVehicleSound legacyVehicleSound = new LegacyVehicleSound(
					legacySpeedSoundBaseResource,
					(int) legacySpeedSoundCount,
					legacyUseAccelerationSoundsWhenCoasting,
					legacyConstantPlaybackSpeed,
					legacyDoorSoundBaseResource,
					legacyDoorCloseSoundTime,
					resourceProvider
			);
			audibleDistance = legacyVehicleSound.getMaxAudibleDistance();
			return () -> legacyVehicleSound;
		} else {
			final BveVehicleSoundConfig bveVehicleSoundConfig = new BveVehicleSoundConfig(bveSoundBaseResource);
			audibleDistance = bveVehicleSoundConfig.config.getMaxAudibleDistance();
			if (BlendedVehicleSound.supports(bveVehicleSoundConfig)) return () -> new BlendedVehicleSound(bveVehicleSoundConfig);
			return () -> new BveVehicleSound(bveVehicleSoundConfig);
		}
	}

	private static void iterateModels(ObjectArrayList<VehicleModel> models, ModelConsumer modelConsumer) {
		for (int i = 0; i < models.size(); i++) {
			final VehicleModel vehicleModel = models.get(i);
			if (vehicleModel != null) {
				final DynamicVehicleModel dynamicVehicleModel = vehicleModel.getModel(false);
				if (dynamicVehicleModel != null) {
					modelConsumer.accept(i, dynamicVehicleModel);
				}
			}
		}
	}

	private static boolean getChristmasLightState(PartCondition partCondition) {
		final int index;
		switch (partCondition) {
			case CHRISTMAS_LIGHT_RED:
				index = 0;
				break;
			case CHRISTMAS_LIGHT_YELLOW:
				index = 1;
				break;
			case CHRISTMAS_LIGHT_GREEN:
				index = 2;
				break;
			case CHRISTMAS_LIGHT_BLUE:
				index = 3;
				break;
			default:
				return true;
		}
		return CHRISTMAS_LIGHT_STAGES[(int) ((System.currentTimeMillis() / 500) % CHRISTMAS_LIGHT_STAGES.length)][index];
	}

	private static void queue(Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModels, StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle, int carNumber, int light, boolean noOpenDoorways) {
		final ObjectIterator<Object2ObjectMap.Entry<PartCondition, OptimizedModelWrapper>> entries = optimizedModels.object2ObjectEntrySet().fastIterator();
		while (entries.hasNext()) {
			final Object2ObjectMap.Entry<PartCondition, OptimizedModelWrapper> entry = entries.next();
			final OptimizedModelWrapper optimizedModel = entry.getValue();
			// The cache also has entries for absent conditions. Preserve the
			// iteration order of real meshes without queuing empty matrix work.
			if (optimizedModel.optimizedModel != null && matchesCondition(vehicle, entry.getKey(), noOpenDoorways, carNumber)) {
				final StoredMatrixTransformations transform = storedMatrixTransformations.forPart(entry.getKey());
				MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> {
					transform.transform(graphicsHolder, offset);
					CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(optimizedModel, graphicsHolder, light);
					graphicsHolder.pop();
				});
			}
		}
	}

	private static void forEachNonNull(ObjectArrayList<VehicleModel> models, Consumer<DynamicVehicleModel> consumer, boolean force) {
		models.forEach(vehicleModel -> {
			final DynamicVehicleModel dynamicVehicleModel = vehicleModel.getModel(force);
			if (dynamicVehicleModel != null) {
				consumer.accept(dynamicVehicleModel);
			}
		});
	}

	private static final class VehicleModels {

		private final ObjectArrayList<VehicleModel> allModels;
		private final ObjectArrayList<VehicleModel> modelsToInitialize;
		private final CachedResource<VehicleResourceCacheHolder> cache;

		private VehicleModels(ObjectArrayList<VehicleModel> allModels, ObjectArrayList<VehicleModel> modelsToInitialize, CachedResource<VehicleResourceCacheHolder> cache) {
			this.allModels = allModels;
			this.modelsToInitialize = modelsToInitialize;
			this.cache = cache;
		}
	}

	private static final class VehicleResourceCacheHolder {

		@Nullable
		private CachedResource.Loader<VehicleResourceCache> pending;
		@Nullable
		private VehicleResourceCache ready;

		private VehicleResourceCacheHolder(
				ObjectImmutableList<Box> floors, ObjectImmutableList<Box> doorways,
				VehicleModelUpload open, VehicleModelUpload closed, VehicleModelUpload bogie1, VehicleModelUpload bogie2
		) {
			pending = CachedResource.defer(force -> {
				if (!open.advance(force) || !closed.advance(force) || !bogie1.advance(force) || !bogie2.advance(force)) {
					return null;
				}
				return new VehicleResourceCache(floors, doorways, open.models, closed.models, bogie1.models, bogie2.models,
						closed.contains(PartCondition.COUPLED_END_1), closed.contains(PartCondition.COUPLED_END_2));
			});
		}

		@Nullable
		private VehicleResourceCache getData(boolean force) {
			if (pending != null) {
				ready = pending.load(force);
				if (ready != null) {
					// The drawing lists no longer need their source OBJ meshes.
					pending = null;
				}
			}
			return ready;
		}
	}

	@FunctionalInterface
	public interface ModelConsumer {
		void accept(int index, DynamicVehicleModel dynamicVehicleModel);
	}

	@FunctionalInterface
	public interface LegacyVehicleSupplier<T> {
		T apply(int carNumber, int totalCars);
	}
}
