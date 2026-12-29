package org.mtr.mod.resource;

import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.ResourceManagerHelper;
import org.mtr.mod.Init;
import org.mtr.mod.Keys;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.generated.resource.VehicleModelSchema;
import org.mtr.mod.render.DynamicVehicleModel;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

public final class VehicleModel extends VehicleModelSchema {

	boolean shouldPreload = false;
	final CachedResource<DynamicVehicleModel> cachedModel;
	@Nullable
	private CompletableFuture<Object2ObjectAVLTreeMap<String, OptimizedModel.ObjModel>> preparedObj;
	@Nullable
	private CompletableFuture<Void> preparedTextures;
	@Nullable
	private VehicleModel preparedBogie;
	@Nullable
	private DynamicVehicleModel bakedBogie;
	private final boolean inlineProperties;
	private final JsonReader modelPropertiesJsonReader;
	private final JsonReader positionDefinitionsJsonReader;

	public static final int MODEL_LIFESPAN = 60000;

	public VehicleModel(ReaderBase readerBase, ResourceProvider resourceProvider) {
		super(readerBase, resourceProvider);
		updateData(readerBase);
		inlineProperties = false;
		modelPropertiesJsonReader = new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelPropertiesResource, "json"))));
		positionDefinitionsJsonReader = new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(positionDefinitionsResource, "json"))));
		cachedModel = new CachedResource<>(() -> createModel(new ModelProperties(modelPropertiesJsonReader), new PositionDefinitions(positionDefinitionsJsonReader), modelPropertiesResource), shouldPreload ? Integer.MAX_VALUE : MODEL_LIFESPAN);
	}

	public VehicleModel(ReaderBase readerBase, JsonReader modelPropertiesJsonReader, JsonReader positionDefinitionsJsonReader, String id, ResourceProvider resourceProvider) {
		super(readerBase, resourceProvider);
		updateData(readerBase);
		inlineProperties = true;
		this.modelPropertiesJsonReader = modelPropertiesJsonReader;
		this.positionDefinitionsJsonReader = positionDefinitionsJsonReader;
		cachedModel = new CachedResource<>(() -> createModel(new ModelProperties(modelPropertiesJsonReader), new PositionDefinitions(positionDefinitionsJsonReader), id), shouldPreload ? Integer.MAX_VALUE : MODEL_LIFESPAN);
	}

	VehicleModel(
			String modelResource,
			String textureResource,
			String modelPropertiesResource,
			String positionDefinitionsResource,
			boolean flipTextureV,
			ResourceProvider resourceProvider
	) {
		super(
				modelResource,
				textureResource,
				modelPropertiesResource,
				positionDefinitionsResource,
				flipTextureV,
				resourceProvider
		);
		inlineProperties = false;
		modelPropertiesJsonReader = new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelPropertiesResource, "json"))));
		positionDefinitionsJsonReader = new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(positionDefinitionsResource, "json"))));
		cachedModel = new CachedResource<>(() -> createModel(new ModelProperties(modelPropertiesJsonReader), new PositionDefinitions(positionDefinitionsJsonReader), modelPropertiesResource), shouldPreload ? Integer.MAX_VALUE : MODEL_LIFESPAN);
	}

	public MinecraftModelResource getAsMinecraftResource() {
		return new MinecraftModelResource(modelResource, modelPropertiesResource, positionDefinitionsResource);
	}

	boolean isObjIn(String folder) {
		return modelResource.startsWith(folder) && modelResource.endsWith(".obj");
	}

	public void addToTextureResource(ObjectArraySet<String> textureResources) {
		final ModelProperties modelProperties = new ModelProperties(modelPropertiesJsonReader);
		if (modelProperties.gangwayInnerSideTexture != null) {
			textureResources.add(modelProperties.gangwayInnerSideTexture.data.toString());
		}
		if (modelProperties.gangwayInnerTopTexture != null) {
			textureResources.add(modelProperties.gangwayInnerTopTexture.data.toString());
		}
		if (modelProperties.gangwayInnerBottomTexture != null) {
			textureResources.add(modelProperties.gangwayInnerBottomTexture.data.toString());
		}
		if (modelProperties.gangwayOuterSideTexture != null) {
			textureResources.add(modelProperties.gangwayOuterSideTexture.data.toString());
		}
		if (modelProperties.gangwayOuterTopTexture != null) {
			textureResources.add(modelProperties.gangwayOuterTopTexture.data.toString());
		}
		if (modelProperties.gangwayOuterBottomTexture != null) {
			textureResources.add(modelProperties.gangwayOuterBottomTexture.data.toString());
		}
		if (modelProperties.barrierInnerSideTexture != null) {
			textureResources.add(modelProperties.barrierInnerSideTexture.data.toString());
		}
		if (modelProperties.barrierInnerTopTexture != null) {
			textureResources.add(modelProperties.barrierInnerTopTexture.data.toString());
		}
		if (modelProperties.barrierInnerBottomTexture != null) {
			textureResources.add(modelProperties.barrierInnerBottomTexture.data.toString());
		}
		if (modelProperties.barrierOuterSideTexture != null) {
			textureResources.add(modelProperties.barrierOuterSideTexture.data.toString());
		}
		if (modelProperties.barrierOuterTopTexture != null) {
			textureResources.add(modelProperties.barrierOuterTopTexture.data.toString());
		}
		if (modelProperties.barrierOuterBottomTexture != null) {
			textureResources.add(modelProperties.barrierOuterBottomTexture.data.toString());
		}
		textureResources.add(textureResource);
	}

	VehicleModelWrapper toVehicleModelWrapper() {
		final ModelProperties modelProperties = new ModelProperties(modelPropertiesJsonReader);
		final PositionDefinitions positionDefinitions = new PositionDefinitions(positionDefinitionsJsonReader);
		final ObjectArrayList<ModelPropertiesPartWrapper> parts = new ObjectArrayList<>();
		modelProperties.iterateParts(modelPropertiesPart -> modelPropertiesPart.addToModelPropertiesPartWrapperMap(positionDefinitions, parts));
		return modelProperties.toVehicleModelWrapper(modelResource, textureResource, modelPropertiesResource, positionDefinitionsResource, flipTextureV, parts);
	}

	// Workers only decode independent source files. The normal provider has a
	// render-thread-only map, so use the game's resource manager directly.
	private boolean canPrepareObj() {
		return !Keys.DEBUG && modelResource.endsWith(".obj") && CustomResourceLoader.isPackProvider(resourceProvider);
	}

	void prepareObj(Executor executor) {
		if (canPrepareObj() && preparedObj == null) {
			readObj(executor, ignored -> {});
		}
	}

	private void readObj(Executor executor, Consumer<Identifier> onTexture) {
		preparedObj = CompletableFuture.supplyAsync(() -> {
			final Identifier textureId = CustomResourceTools.formatIdentifierWithDefault(textureResource, "png");
			return ModelResourceLoader.loadWithTextures(modelResource, textureId, flipTextureV, ResourceManagerHelper::readResource, onTexture);
		}, executor);
	}

	boolean canReadAhead() {
		return !inlineProperties && cachedModel.getIfPresent() == null && canPrepareObj();
	}

	void readAhead(Executor executor) {
		final Set<Identifier> textures = new LinkedHashSet<>();
		readObj(executor, textures::add);
		final CompletableFuture<?> source = preparedObj;
		// Only the client requests textures. Discard a late read after expiry
		// or pack replacement, even when the replacement has the same name.
		preparedTextures = source.thenComposeAsync(ignored -> preparedObj == source ?
				VehiclePreloader.readTextures(textures, executor) : CompletableFuture.completedFuture(null),
				task -> MinecraftClient.getInstance().execute(task));
	}

	@Nullable
	DynamicVehicleModel getModel(boolean force) {
		// A normal render can try again on the next tick. Preloading and
		// explicit editor requests still finish synchronously.
		// iterateModels can also request these parts for the dynamic pass.
		// A full read window must not make that pass parse them synchronously.
		return !force && (VehiclePreloader.waiting(this) || preparedTextures != null && !preparedTextures.isDone()) ? null : cachedModel.getData(force);
	}

	boolean isPrepared() {
		// loadObj handles an unsuccessful read on the client.
		return preparedTextures != null && preparedTextures.isDone();
	}

	void clearPreparedObj() {
		if (preparedObj != null) {
			preparedObj = null;
			preparedTextures = null;
			VehiclePreloader.finishRead(this);
		}
	}

	// Only the optimized bogie pass consumes these groups. It never maps
	// doors to a particular car's floor or changes the model's transforms.
	void prepareBogie(Executor executor, @Nullable Map<List<String>, VehicleModel> bogies) {
		if (bogies != null && !inlineProperties && canPrepareObj()) {
			final List<String> key = Arrays.asList(modelResource, textureResource, Boolean.toString(flipTextureV), modelPropertiesResource, positionDefinitionsResource);
			preparedBogie = bogies.computeIfAbsent(key, ignored -> this);
			if (preparedBogie != this) {
				return;
			}
		}
		prepareObj(executor);
	}

	void finishBaking() {
		clearPreparedObj();
		if (bakedBogie != null) {
			bakedBogie.releaseBakingData();
			bakedBogie = null;
		}
		preparedBogie = null;
	}

	private Object2ObjectAVLTreeMap<String, OptimizedModel.ObjModel> loadObj(Identifier textureId) {
		if (preparedObj != null) {
			try {
				// Transformations mutate an OBJ. Controls and other instances need
				// their own independent copy, even if the file name is identical.
				return preparedObj.join();
			} catch (CompletionException e) {
				Init.LOGGER.warn("Could not prepare {}, retrying on the client", modelResource, e);
			} finally {
				clearPreparedObj();
			}
		}
		return ModelResourceLoader.loadModel(modelResource, textureId, flipTextureV, resourceProvider);
	}

	private DynamicVehicleModel createModel(ModelProperties modelProperties, PositionDefinitions positionDefinitions, String id) {
		if (preparedBogie != null && preparedBogie.bakedBogie != null) {
			return preparedBogie.bakedBogie;
		}
		final Identifier textureId = CustomResourceTools.formatIdentifierWithDefault(textureResource, "png");
		CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.beginReload();
		try {
			if (modelResource.endsWith(".bbmodel")) {
				return new DynamicVehicleModel(
						new BlockbenchModel(new JsonReader(Utilities.parseJson(resourceProvider.get(CustomResourceTools.formatIdentifierWithDefault(modelResource, "bbmodel"))))),
						textureId,
						modelProperties,
						positionDefinitions,
						id
				);
			} else if (ModelResourceLoader.isSupportedModelResource(modelResource)) {
				final DynamicVehicleModel model = new DynamicVehicleModel(() -> loadObj(textureId), textureId, modelProperties, positionDefinitions, id);
				if (preparedBogie == this) {
					model.shareBogieDuringBake();
					bakedBogie = model;
				}
				return model;
			} else {
				Init.LOGGER.error("[{}] Invalid model!", modelResource);
				return new DynamicVehicleModel(
						new BlockbenchModel(new JsonReader(new JsonObject())),
						textureId,
						modelProperties,
						positionDefinitions,
						id
				);
			}
		} catch (Exception e) {
			Init.LOGGER.error("[{}] Invalid model!", modelResource, e);
			return new DynamicVehicleModel(
					new BlockbenchModel(new JsonReader(new JsonObject())),
					textureId,
					modelProperties,
					positionDefinitions,
					id
			);
		} finally {
			CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.finishReload();
		}
	}
}
