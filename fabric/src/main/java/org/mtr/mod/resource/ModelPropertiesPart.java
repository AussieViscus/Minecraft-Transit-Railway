package org.mtr.mod.resource;

import org.mtr.core.data.Data;
import org.mtr.core.data.Vehicle;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.tool.EnumHelper;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.*;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.Init;
import org.mtr.mod.MutableBox;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MetroDisplayTexture;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.ScrollingText;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.CabDisplayState;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.HcmtTrip;
import org.mtr.mod.data.MetroDisplay;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.generated.resource.ModelPropertiesPartSchema;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.QueuedRenderLayer;
import org.mtr.mod.render.StoredMatrixTransformations;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.function.Supplier;

public final class ModelPropertiesPart extends ModelPropertiesPartSchema implements IGui {

	private final ObjectArrayList<PartDetails> partDetailsList = new ObjectArrayList<>();
	private final ObjectArrayList<DisplayPartDetails> displayPartDetailsList = new ObjectArrayList<>();
	private final int displayColorCjkInt;
	private final int displayColorInt;

	@Nullable
	private final MetroDisplay.Stock metroStock;
	@Nullable
	private TextLines lastLines;

	private static final int LINE_PADDING = 2;

	public ModelPropertiesPart(ReaderBase readerBase) {
		super(readerBase);
		updateData(readerBase);
		metroStock = MetroDisplay.Stock.fromOptions(displayOptions);
		displayColorInt = parseColor(displayColor, 0xFF9900);
		displayColorCjkInt = parseColor(displayColorCjk, displayColorInt);
	}

	ModelPropertiesPart(ObjectSet<String> names) {
		super(PartCondition.NORMAL, RenderStage.EXTERIOR, PartType.NORMAL, 0, 0, "", "", 0, 0, 0, DisplayType.DESTINATION, "", 0, 0, DoorAnimationType.STANDARD, 0, 0, 0, 0, 0, 0);
		this.names.addAll(names);
		positionDefinitions.add("");
		displayColorInt = 0;
		displayColorCjkInt = 0;
		metroStock = null;
	}

	ModelPropertiesPart(
			ObjectArrayList<String> names,
			ObjectArrayList<String> positionDefinitions,
			PartCondition condition,
			RenderStage renderStage,
			PartType type,
			CabControl cabControl,
			double displayXPadding,
			double displayYPadding,
			String displayColorCjk,
			String displayColor,
			double displayMaxLineHeight,
			double displayCjkSizeRatio,
			ObjectArrayList<String> displayOptions,
			double displayPadZeros,
			DisplayType displayType,
			String displayDefaultText,
			double doorXMultiplier,
			double doorZMultiplier,
			DoorAnimationType doorAnimationType,
			long renderFromOpeningDoorTime,
			long renderUntilOpeningDoorTime,
			long renderFromClosingDoorTime,
			long renderUntilClosingDoorTime,
			long flashOnTime,
			long flashOffTime
	) {
		super(
				condition,
				renderStage,
				type,
				displayXPadding,
				displayYPadding,
				displayColorCjk,
				displayColor,
				displayMaxLineHeight,
				displayCjkSizeRatio,
				displayPadZeros,
				displayType,
				displayDefaultText,
				doorXMultiplier,
				doorZMultiplier,
				doorAnimationType,
				renderFromOpeningDoorTime,
				renderUntilOpeningDoorTime,
				renderFromClosingDoorTime,
				renderUntilClosingDoorTime,
				flashOnTime,
				flashOffTime
		);
		this.names.addAll(names);
		this.positionDefinitions.addAll(positionDefinitions);
		this.cabControl = cabControl;
		this.displayOptions.addAll(displayOptions);
		metroStock = MetroDisplay.Stock.fromOptions(displayOptions);
		displayColorInt = parseColor(displayColor, 0xFF9900);
		displayColorCjkInt = parseColor(displayColorCjk, displayColorInt);
	}

	/**
	 * Maps each part name to the corresponding part and collects all floors, doors, and doorways for processing later.
	 * Writes to the collective vehicle model parts (one with doors, one without doors).
	 * If this part is a door, create an optimized model to be rendered later.
	 */
	public void writeCache(
			Identifier texture,
			Object2ObjectOpenHashMap<String, ObjectObjectImmutablePair<ModelPartExtension, MutableBox>> nameToPart,
			Object2ObjectOpenHashMap<String, ObjectArrayList<ModelDisplayPart>> nameToDisplayParts,
			PositionDefinitions positionDefinitionsObject,
			ObjectArraySet<Box> floors,
			ObjectArraySet<Box> doorways,
			Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsForPartConditionAndRenderStage,
			Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsForPartConditionAndRenderStageDoorsClosed
	) {
		final ObjectArrayList<ModelPartExtension> modelParts = new ObjectArrayList<>();
		final MutableBox mutableBox = new MutableBox();
		final ObjectArrayList<ModelDisplayPart> modelDisplayParts = new ObjectArrayList<>();
		final OptimizedModelWrapper optimizedModel;

		names.forEach(name -> {
			final ObjectObjectImmutablePair<ModelPartExtension, MutableBox> part = nameToPart.get(name);
			if (part != null) {
				modelParts.add(part.left());
				mutableBox.add(part.right());
			}

			final ObjectArrayList<ModelDisplayPart> displayParts = nameToDisplayParts.get(name);
			if (displayParts != null) {
				modelDisplayParts.addAll(displayParts);
			}
		});

		if (isDoor() || isCabControl()) {
			final OptimizedModelWrapper.MaterialGroupWrapper materialGroup = new OptimizedModelWrapper.MaterialGroupWrapper(renderStage.shaderType, texture);
			modelParts.forEach(modelPart -> materialGroup.addCube(modelPart, 0, 0, 0, false, MAX_LIGHT_INTERIOR));
			optimizedModel = OptimizedModelWrapper.fromMaterialGroups(ObjectArrayList.of(materialGroup));
		} else {
			optimizedModel = null;
		}

		positionDefinitions.forEach(positionDefinitionName -> positionDefinitionsObject.getPositionDefinition(positionDefinitionName, (positions, positionsFlipped) -> {
			switch (type) {
				case NORMAL:
					iteratePositions(positions, positionsFlipped, (x, y, z, flipped) -> {
						if (!isCabControl()) {
							if (!isDoor()) {
								addCube(texture, modelParts, materialGroupsForPartConditionAndRenderStage, x, y, z, flipped);
							}
							addCube(texture, modelParts, materialGroupsForPartConditionAndRenderStageDoorsClosed, x, y, z, flipped);
						}
						partDetailsList.add(new PartDetails(modelParts, optimizedModel, addBox(mutableBox.get(), x, y, z, flipped), x, y, z, flipped));
					});
					break;
				case DISPLAY:
				case CAB_DISPLAY:
					iteratePositions(positions, positionsFlipped, (x, y, z, flipped) -> displayPartDetailsList.add(new DisplayPartDetails(modelDisplayParts, x, y, z, flipped)));
					break;
				case FLOOR:
					iteratePositions(positions, positionsFlipped, (x, y, z, flipped) -> mutableBox.getAll().forEach(box -> floors.add(addBox(box, x, y, z, flipped))));
					break;
				case DOORWAY:
					iteratePositions(positions, positionsFlipped, (x, y, z, flipped) -> mutableBox.getAll().forEach(box -> doorways.add(addBox(box, x, y, z, flipped))));
					break;
			}
		}));
	}

	public void writeCache(
			Map<String, OptimizedModel.ObjModel> nameToObjModels,
			PositionDefinitions positionDefinitionsObject,
			Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>>> objModelsForPartConditionAndRenderStage,
			Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>>> objModelsForPartConditionAndRenderStageDoorsClosed,
			double modelYOffset
	) {
		final ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper> objModels = new ObjectArrayList<>();
		final MutableBox mutableBox = new MutableBox();
		final Supplier<OptimizedModelWrapper> optimizedModel;

		names.forEach(name -> {
			final OptimizedModel.ObjModel objModel = nameToObjModels.get(name);
			if (objModel != null) {
				objModels.add(new OptimizedModelWrapper.ObjModelWrapper(objModel));
				mutableBox.add(new Box(-objModel.getMinX(), -objModel.getMinY(), -objModel.getMinZ(), -objModel.getMaxX(), -objModel.getMaxY(), -objModel.getMaxZ()));
			}
		});

		if (isCabControl()) {
			// Upload a single instance at its pivot. Neither the closed car nor an
			// opening door may bake the control in an additional, stationary pose.
			objModels.forEach(model -> model.addTransformation(renderStage.shaderType, 0, 0, 0, false));
			final OptimizedModelWrapper control = OptimizedModelWrapper.fromObjModels(objModels);
			positionDefinitions.forEach(name -> positionDefinitionsObject.getPositionDefinition(name, (positions, flippedPositions) ->
					iteratePositions(positions, flippedPositions, (x, y, z, flipped) -> partDetailsList.add(new PartDetails(
							new ObjectArrayList<>(), control, mutableBox.get(), flipped ? -x : x, y - modelYOffset * 16, flipped ? -z : z, flipped
					)))
			));
			return;
		}

		optimizedModel = () -> isDoor() ? OptimizedModelWrapper.fromObjModels(objModels) : null;

		positionDefinitions.forEach(positionDefinitionName -> positionDefinitionsObject.getPositionDefinition(positionDefinitionName, (positions, positionsFlipped) -> {
			if (type == PartType.NORMAL) {
				iteratePositions(positions, positionsFlipped, (x, y, z, flipped) -> {
					// Both visibility lists refer to the same OBJ instance. Append each
					// transformation once, even if both lists draw the part.
					final double offsetX = (x + doorAnimationType.getDoorAnimationX(doorXMultiplier, flipped, 0)) / 16;
					final double offsetZ = (z + doorAnimationType.getDoorAnimationZ(doorZMultiplier, flipped, 0, false)) / 16;
					objModels.forEach(model -> model.addTransformation(renderStage.shaderType, offsetX, y / 16 - modelYOffset, offsetZ, flipped));
					if (!isDoor()) {
						addObjModels(objModels, objModelsForPartConditionAndRenderStage);
					}
					addObjModels(objModels, objModelsForPartConditionAndRenderStageDoorsClosed);
					partDetailsList.add(new PartDetails(new ObjectArrayList<>(), optimizedModel.get(), addBox(mutableBox.get(), x, y, z, flipped), x, y, z, flipped));
				});
			}
		}));
	}

	public void render(Identifier texture, StoredMatrixTransformations storedMatrixTransformations, @Nullable VehicleExtension vehicle, int carNumber, int[] scrollingDisplayIndexTracker, int light, ObjectArrayList<ObjectDoubleImmutablePair<Box>> openDoorways, boolean fromResourcePackCreator) {
		if (vehicle == null || VehicleResource.matchesCondition(vehicle, condition, openDoorways.isEmpty(), carNumber)) {
			switch (type) {
				case NORMAL:
					final boolean optimized = OptimizedRenderer.hasOptimizedRendering();
					if (optimized && !isCabControl() && (openDoorways.isEmpty() || !isDoor())) {
						return; // Static geometry is baked in both meshes. Only opening doors move separately.
					}
					if (optimized) {
						// The uploaded material handles its own lighting and render layer.
						MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> renderNormal(storedMatrixTransformations, vehicle, carNumber, openDoorways, light, graphicsHolder, offset));
					} else {
						final ObjectIntImmutablePair<QueuedRenderLayer> renderProperties = getRenderProperties(renderStage, light, vehicle);
						final int partLight = renderProperties.rightInt();
						MainRenderer.scheduleRender(texture, false, renderProperties.left(), (graphicsHolder, offset) -> renderNormal(storedMatrixTransformations, vehicle, carNumber, openDoorways, partLight, graphicsHolder, offset));
					}
					break;
				case DISPLAY:
				case CAB_DISPLAY:
					if (vehicle != null) {
						if (displayOptions.contains(DisplayOption.HCMT_TRIP.toString()) || displayOptions.contains(DisplayOption.HCMT_CEILING.toString())) {
							renderHcmtTrip(storedMatrixTransformations, vehicle, openDoorways);
						} else if (metroStock != null && (displayType == DisplayType.DESTINATION || displayType == DisplayType.NEXT_STATION)) {
							renderMetroDisplay(storedMatrixTransformations, vehicle, metroStock);
						} else if (displayType == DisplayType.ROUTE_COLOR || displayType == DisplayType.ROUTE_COLOR_ROUNDED) {
							renderLineColor(storedMatrixTransformations, vehicle, fromResourcePackCreator);
						} else {
							if (displayType == DisplayType.NEXT_STATION_VLINE) {
								renderScrollingDisplay(storedMatrixTransformations, vehicle, carNumber, scrollingDisplayIndexTracker);
							} else if (displayOptions.contains(DisplayOption.SEVEN_SEGMENT.toString())) {
								renderSevenSegmentDisplay(storedMatrixTransformations, vehicle);
							} else if (displayOptions.contains(DisplayOption.SCROLL_NORMAL.toString()) || displayOptions.contains(DisplayOption.SCROLL_LIGHT_RAIL.toString())) {
								renderScrollingDisplay(storedMatrixTransformations, vehicle, carNumber, scrollingDisplayIndexTracker);
							} else {
								renderDisplay(storedMatrixTransformations, vehicle);
							}
						}
					}
					break;
			}
		}
	}

	public void getOpenDoorBounds(ObjectArrayList<Box> boxes, double time) {
		if (isDoor()) {
			partDetailsList.forEach(partDetails -> {
				final double x = doorAnimationType.getDoorAnimationX(doorXMultiplier, partDetails.flipped, time) / 16;
				final double z = doorAnimationType.getDoorAnimationZ(doorZMultiplier, partDetails.flipped, time, true) / 16;
				final Box box = partDetails.box;
				final float xOffset = box.getMinXMapped() == box.getMaxXMapped() ? 0.1F : 0;
				final float yOffset = box.getMinYMapped() == box.getMaxYMapped() ? 0.1F : 0;
				final float zOffset = box.getMinZMapped() == box.getMaxZMapped() ? 0.1F : 0;
				boxes.add(new Box(
						box.getMinXMapped() - xOffset + x,
						box.getMinYMapped() - yOffset,
						box.getMinZMapped() - zOffset + z,
						box.getMaxXMapped() + xOffset + x,
						box.getMaxYMapped() + yOffset,
						box.getMaxZMapped() + zOffset + z
				));
			});
		}
	}

	void addToModelPropertiesPartWrapperMap(PositionDefinitions actualPositionDefinitions, ObjectArrayList<ModelPropertiesPartWrapper> parts) {
		names.forEach(modelPartName -> positionDefinitions.forEach(positionDefinitionName -> actualPositionDefinitions.getPositionDefinition(positionDefinitionName, (positions, positionsFlipped) -> parts.add(new ModelPropertiesPartWrapper(
				new PositionDefinition(modelPartName, positions, positionsFlipped),
				condition,
				renderStage,
				type,
				cabControl,
				displayXPadding,
				displayYPadding,
				displayColorCjk,
				displayColor,
				displayMaxLineHeight,
				displayCjkSizeRatio,
				displayOptions,
				displayPadZeros,
				displayType,
				displayDefaultText,
				doorXMultiplier,
				doorZMultiplier,
				doorAnimationType,
				renderFromOpeningDoorTime,
				renderUntilOpeningDoorTime,
				renderFromClosingDoorTime,
				renderUntilClosingDoorTime,
				flashOnTime,
				flashOffTime
		)))));
	}

	/**
	 * If this part is a door, find the closest doorway.
	 */
	void mapDoors(ObjectArrayList<Box> doorways) {
		if (isDoor()) {
			partDetailsList.forEach(partDetails -> doorways.stream().min(Comparator.comparingDouble(checkDoorway -> getClosestDistance(
					partDetails.box.getMinXMapped(),
					partDetails.box.getMaxXMapped(),
					checkDoorway.getMinXMapped(),
					checkDoorway.getMaxXMapped()
			) + getClosestDistance(
					partDetails.box.getMinYMapped(),
					partDetails.box.getMaxYMapped(),
					checkDoorway.getMinYMapped(),
					checkDoorway.getMaxYMapped()
			) + getClosestDistance(
					partDetails.box.getMinZMapped(),
					partDetails.box.getMaxZMapped(),
					checkDoorway.getMinZMapped(),
					checkDoorway.getMaxZMapped()
			))).ifPresent(closestDoorway -> partDetails.doorway = closestDoorway));
		}
	}

	public boolean isCabControl() {
		return type == PartType.NORMAL && cabControl != CabControl.NONE;
	}

	/** Floors and door bounds participate in movement, never in the draw list. */
	public boolean needsRenderPass(boolean optimized) {
		return type == PartType.DISPLAY || type == PartType.CAB_DISPLAY || type == PartType.NORMAL && (!optimized || isDoor() || isCabControl());
	}

	void countGroups(ObjectSet<String> used, ObjectSet<String> repeated) {
		for (final String name : names) {
			if (!used.add(name)) {
				repeated.add(name);
			}
		}
	}

	boolean needsSeparateGroups(ObjectSet<String> repeated) {
		return isCabControl() && names.stream().anyMatch(repeated::contains);
	}

	private boolean isDoor() {
		return !isCabControl() && (doorXMultiplier != 0 || doorZMultiplier != 0);
	}

	private void renderNormal(StoredMatrixTransformations storedMatrixTransformations, @Nullable VehicleExtension vehicle, int carNumber, ObjectArrayList<ObjectDoubleImmutablePair<Box>> openDoorways, int light, GraphicsHolder graphicsHolder, Vector3d offset) {
		storedMatrixTransformations.forPart(condition).transform(graphicsHolder, offset);
		if (isCabControl()) {
			final int notch = vehicle != null && vehicle.getIsOnRoute() && carNumber == (vehicle.getReversed() ? vehicle.vehicleExtraData.immutableVehicleCars.size() - 1 : 0) ? vehicle.vehicleExtraData.getPowerLevel() : 0;
			for (int i = 0; i < partDetailsList.size(); i++) {
				final PartDetails part = partDetailsList.get(i);
				graphicsHolder.push();
				graphicsHolder.translate(part.x / 16, part.y / 16, part.z / 16);
				if (part.flipped) {
					graphicsHolder.rotateYDegrees(180);
				}
				cabControl.apply(graphicsHolder, notch, vehicle == null ? 0 : vehicle.getSpeed() * 3600);
				if (OptimizedRenderer.hasOptimizedRendering()) {
					CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(part.optimizedModel, graphicsHolder, light);
				} else {
					part.modelParts.forEach(model -> model.render(graphicsHolder, 0, 0, 0, 0, light, OverlayTexture.getDefaultUvMapped()));
				}
				graphicsHolder.pop();
			}
			graphicsHolder.pop();
			return;
		}
		final boolean flashOn = flashOnTime + flashOffTime == 0 || (System.currentTimeMillis() % (flashOnTime + flashOffTime)) > flashOffTime;
		for (int i = 0; i < partDetailsList.size(); i++) {
			final PartDetails partDetails = partDetailsList.get(i);
			final float x;
			final float y = flashOn ? (float) partDetails.y : Integer.MAX_VALUE;
			final float z;

			if (vehicle == null) {
				x = (float) partDetails.x;
				z = (float) partDetails.z;
			} else {
				double doorOverrideValue = 0;
				boolean canOpen = false;
				for (int j = 0; j < openDoorways.size(); j++) {
					final ObjectDoubleImmutablePair<Box> openDoorway = openDoorways.get(j);
					if (openDoorway.left().equals(partDetails.doorway)) {
						doorOverrideValue = openDoorway.rightDouble();
						canOpen = true;
						break;
					}
				}

				final double doorValue = canOpen ? vehicle.persistentVehicleData.getDoorValue() : 0;
				final boolean opening = vehicle.persistentVehicleData.getAdjustedDoorMultiplier(vehicle.vehicleExtraData) > 0;
				final boolean shouldRender;

				if (opening) {
					shouldRender = renderFromOpeningDoorTime == 0 && renderUntilOpeningDoorTime == 0 || Utilities.isBetween(Math.abs(doorValue) * Vehicle.DOOR_MOVE_TIME, renderFromOpeningDoorTime, renderUntilOpeningDoorTime);
				} else {
					shouldRender = renderFromClosingDoorTime == 0 && renderUntilClosingDoorTime == 0 || Utilities.isBetween(Math.abs(doorValue) * Vehicle.DOOR_MOVE_TIME, renderFromClosingDoorTime, renderUntilClosingDoorTime);
				}

				x = shouldRender ? (float) (partDetails.x + doorAnimationType.getDoorAnimationX(doorXMultiplier, partDetails.flipped, Math.max(doorValue, doorOverrideValue))) : Integer.MAX_VALUE;
				z = shouldRender ? (float) (partDetails.z + (canOpen ? vehicle.persistentVehicleData.getInterpolatedDoorValue(doorAnimationType, doorZMultiplier, partDetails.flipped, doorOverrideValue, opening) : 0)) : Integer.MAX_VALUE;
			}

			if (OptimizedRenderer.hasOptimizedRendering()) {
				// If doors are open, only render the optimized door parts
				// Otherwise, the main model already includes closed doors
				if (!openDoorways.isEmpty() && partDetails.optimizedModel != null) {
					graphicsHolder.push();
					graphicsHolder.translate(x / 16, y / 16, z / 16);
					if (partDetails.flipped) {
						graphicsHolder.rotateYDegrees(180);
					}
					CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.queue(partDetails.optimizedModel, graphicsHolder, light);
					graphicsHolder.pop();
				}
			} else {
				partDetails.modelParts.forEach(modelPart -> modelPart.render(graphicsHolder, x, y, z, partDetails.flipped ? (float) Math.PI : 0, light, OverlayTexture.getDefaultUvMapped()));
			}
		}
		graphicsHolder.pop();
	}

	private void renderLineColor(StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle, boolean fromResourcePackCreator) {
		final int color;
		if (fromResourcePackCreator) {
			color = ARGB_BLACK | rainbowColor();
		} else {
			color = getOrDefault(ARGB_BLACK | vehicle.vehicleExtraData.getThisRouteColor(), ARGB_BLACK | vehicle.vehicleExtraData.getNextRouteColor(), ARGB_BLACK | vehicle.vehicleExtraData.getPreviousRouteColor(), 0, vehicle);
		}

		MainRenderer.scheduleRender(new Identifier(Init.MOD_ID, String.format("textures/block/%s.png", displayType == DisplayType.ROUTE_COLOR ? "white" : "sign/circle")), true, QueuedRenderLayer.LIGHT_2, (graphicsHolder, offset) -> {
			storedMatrixTransformations.transform(graphicsHolder, offset);

			for (final DisplayPartDetails displayPartDetails : displayPartDetailsList) {
				graphicsHolder.push();
				graphicsHolder.translate(displayPartDetails.x, displayPartDetails.y, displayPartDetails.z);
				graphicsHolder.rotateYDegrees(displayPartDetails.flipped ? 180 : 0);

				for (final ModelDisplayPart displayPart : displayPartDetails.modelDisplayParts) {
					displayPart.storedMatrixTransformations.transform(graphicsHolder, Vector3d.getZeroMapped());
					graphicsHolder.translate(displayXPadding / 16, displayYPadding / 16, -SMALL_OFFSET);
					IDrawing.drawTexture(
							graphicsHolder,
							0,
							0,
							(displayPart.width - (float) displayXPadding * 2) / 16,
							(displayPart.height - (float) displayYPadding * 2) / 16,
							0, 0, 1, 1, Direction.UP,
							color, GraphicsHolder.getDefaultLight()
					);
					graphicsHolder.pop();
				}

				graphicsHolder.pop();
			}

			graphicsHolder.pop();
		});
	}

	private void renderHcmtTrip(StoredMatrixTransformations transformations, VehicleExtension vehicle, ObjectArrayList<ObjectDoubleImmutablePair<Box>> openDoorways) {
		final long now = MainRenderer.getTimerMillis();
		final boolean onRoute = vehicle.getIsOnRoute();
		final boolean map = displayOptions.contains(DisplayOption.HCMT_TRIP.toString());
		final boolean opposite = displayOptions.contains(DisplayOption.HCMT_OPPOSITE.toString());
		final HcmtTrip trip = metroStock == MetroDisplay.Stock.XTRAPOLIS_200 ? vehicle.persistentVehicleData.getXt2Trip() : vehicle.persistentVehicleData.getHcmtTrip();
		final long elapsed = vehicle.persistentVehicleData.cabDisplayState.elapsedMillis(vehicle.vehicleExtraData, onRoute, now);
		trip.update(vehicle.vehicleExtraData, onRoute, vehicle.vehicleExtraData.getDoorMultiplier() > 0 || vehicle.persistentVehicleData.getDoorValue() > 0,
				vehicle.persistentVehicleData.vLineDisplayState.getStoppedPlatformId(),
				MinecraftClientData.getInstance().simplifiedRouteIdMap.get(vehicle.vehicleExtraData.getCabRouteId()), now, elapsed);

		trip.checkExpress(vehicle.vehicleExtraData, vehicle.getRailProgress(), MinecraftClientData.getInstance(), now);

		// A reversed model flips both screens. Only the longitudinal map also
		// changes direction when driving back from the other end of the train.
		int doors = 0;
		if (!map) {
			for (final ObjectDoubleImmutablePair<Box> doorway : openDoorways) {
				doors |= doorway.left().getMaxXMapped() + doorway.left().getMinXMapped() < 0 ? HcmtTrip.RIGHT : HcmtTrip.LEFT;
			}
		}
		final boolean flipped = !displayPartDetailsList.isEmpty() && displayPartDetailsList.get(0).flipped;
		final boolean reverse = opposite ^ flipped ^ (map && vehicle.getReversed());
		final Identifier texture = DynamicTextureCache.instance.getHcmtDisplay(trip, map, reverse, doors, now).identifier;
		renderMetroSlice(transformations, texture, 0, 1, 0, 0, 1, 1);
	}

	private void renderMetroDisplay(StoredMatrixTransformations transformations, VehicleExtension vehicle, MetroDisplay.Stock stock) {
		final long now = MainRenderer.getTimerMillis();
		final boolean onRoute = vehicle.getIsOnRoute();
		final boolean cab = displayType == DisplayType.DESTINATION;
		final MetroDisplay display = vehicle.persistentVehicleData.getMetroDisplay(stock);
		final long elapsed = vehicle.persistentVehicleData.cabDisplayState.elapsedMillis(vehicle.vehicleExtraData, onRoute, now);
		display.update(vehicle.vehicleExtraData, onRoute, vehicle.vehicleExtraData.getDoorMultiplier() > 0 || vehicle.persistentVehicleData.getDoorValue() > 0,
				vehicle.persistentVehicleData.vLineDisplayState.getStoppedPlatformId(),
				MinecraftClientData.getInstance().simplifiedRouteIdMap.get(vehicle.vehicleExtraData.getCabRouteId()), now, elapsed);

		// Warm a newly entering message on the texture worker before its first column is visible.
		display.render(cab, now + 500, (page, left, source, width) -> DynamicTextureCache.instance.getMetroDisplay(page));
		display.render(cab, now, (page, left, source, width) -> {
			final DynamicTextureCache.DynamicResource image = DynamicTextureCache.instance.getMetroDisplay(page);
			if (page.window == 0) {
				renderMetroSlice(transformations, image.identifier, 0, 1, 0, 0, 1, 1);
			} else {
				final int columns = Math.min(MetroDisplayTexture.ROW_COLUMNS, page.width);
				final float rows = (page.width + columns - 1) / columns;
				for (int offset = 0; offset < width; ) {
					final int row = (source + offset) / columns;
					final int start = (source + offset) % columns;
					final int count = Math.min(width - offset, columns - start);
					renderMetroSlice(transformations, image.identifier, (left + offset) / (float) page.window, count / (float) page.window,
							start / (float) columns, row / rows, (start + count) / (float) columns, (row + 1) / rows);
					offset += count;
				}
			}
		});
	}

	private void renderMetroSlice(StoredMatrixTransformations transformations, Identifier texture, float left, float span, float u1, float v1, float u2, float v2) {
		MainRenderer.scheduleRender(texture, true, QueuedRenderLayer.LIGHT_2, (graphicsHolder, offset) -> {
			transformations.transform(graphicsHolder, offset);
			for (final DisplayPartDetails details : displayPartDetailsList) {
				graphicsHolder.push();
				graphicsHolder.translate(details.x, details.y, details.z);
				graphicsHolder.rotateYDegrees(details.flipped ? 180 : 0);
				for (final ModelDisplayPart part : details.modelDisplayParts) {
					part.storedMatrixTransformations.transform(graphicsHolder, Vector3d.getZeroMapped());
					graphicsHolder.translate(displayXPadding / 16, displayYPadding / 16, -SMALL_OFFSET);
					final float width = (part.width - (float) displayXPadding * 2) / 16;
					IDrawing.drawTexture(graphicsHolder, left * width, 0, span * width, (part.height - (float) displayYPadding * 2) / 16,
							u1, v1, u2, v2, Direction.UP, ARGB_WHITE, GraphicsHolder.getDefaultLight());
					graphicsHolder.pop();
				}
				graphicsHolder.pop();
			}
			graphicsHolder.pop();
		});
	}

	private void renderSevenSegmentDisplay(StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle) {
		final String text = formatText(vehicle);
		final HorizontalAlignment horizontalAlignment = getHorizontalAlignment(false);

		MainRenderer.scheduleRender(new Identifier(Init.MOD_ID, "textures/overlay/seven_segment.png"), true, QueuedRenderLayer.LIGHT_2, (graphicsHolder, offset) -> {
			storedMatrixTransformations.transform(graphicsHolder, offset);

			for (final DisplayPartDetails displayPartDetails : displayPartDetailsList) {
				graphicsHolder.push();
				graphicsHolder.translate(displayPartDetails.x, displayPartDetails.y, displayPartDetails.z);
				graphicsHolder.rotateYDegrees(displayPartDetails.flipped ? 180 : 0);

				for (final ModelDisplayPart displayPart : displayPartDetails.modelDisplayParts) {
					displayPart.storedMatrixTransformations.transform(graphicsHolder, Vector3d.getZeroMapped());
					graphicsHolder.translate(0, displayYPadding / 16, -SMALL_OFFSET);
					IDrawing.drawSevenSegment(
							graphicsHolder,
							text,
							(displayPart.width - (float) displayXPadding * 2) / 16,
							0, 0,
							(displayPart.height - (float) displayYPadding * 2) / 16,
							horizontalAlignment,
							ARGB_BLACK | displayColorInt, GraphicsHolder.getDefaultLight()
					);
					graphicsHolder.pop();
				}

				graphicsHolder.pop();
			}

			graphicsHolder.pop();
		});
	}

	private void renderScrollingDisplay(StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle, int carNumber, int[] scrollingDisplayIndexTracker) {
		final String text = formatText(vehicle);
		final boolean scrolling = displayType != DisplayType.NEXT_STATION_VLINE || vehicle.persistentVehicleData.vLineDisplayState.shouldScroll();
		final ObjectArrayList<ScrollingText> scrollingTexts = vehicle.persistentVehicleData.getScrollingText(carNumber);

		for (final DisplayPartDetails displayPartDetails : displayPartDetailsList) {
			final StoredMatrixTransformations storedMatrixTransformations1 = storedMatrixTransformations.copy();
			storedMatrixTransformations1.add(graphicsHolder -> {
				graphicsHolder.translate(displayPartDetails.x, displayPartDetails.y, displayPartDetails.z);
				graphicsHolder.rotateYDegrees(displayPartDetails.flipped ? 180 : 0);
			});

			for (final ModelDisplayPart displayPart : displayPartDetails.modelDisplayParts) {
				final StoredMatrixTransformations storedMatrixTransformations2 = storedMatrixTransformations1.copy();
				storedMatrixTransformations2.add(displayPart.storedMatrixTransformations);
				storedMatrixTransformations2.add(graphicsHolder -> graphicsHolder.translate(displayXPadding / 16, displayYPadding / 16, -SMALL_OFFSET));
				final double width = (displayPart.width - displayXPadding * 2) / 16F;
				final double height = (displayPart.height - displayYPadding * 2) / 16F;

				while (scrollingTexts.size() <= scrollingDisplayIndexTracker[0]) {
					scrollingTexts.add(new ScrollingText(width, height, 4, height < 0.1));
				}

				scrollingTexts.get(scrollingDisplayIndexTracker[0]).changeImage(text.isEmpty() ? null : DynamicTextureCache.instance.getPixelatedText(text, ARGB_BLACK | displayColorInt, Integer.MAX_VALUE, displayCjkSizeRatio, height < 0.1));
				// Static V/Line boards retain their slot so subsequent boards do not
				// inherit another board's dimensions or scrolling offset at a stop.
				if (scrolling) {
					scrollingTexts.get(scrollingDisplayIndexTracker[0]).scrollText(storedMatrixTransformations2);
				} else {
					scrollingTexts.get(scrollingDisplayIndexTracker[0]).drawStaticText(storedMatrixTransformations2);
				}
				scrollingDisplayIndexTracker[0]++;
			}
		}
	}

	private void renderDisplay(StoredMatrixTransformations storedMatrixTransformations, VehicleExtension vehicle) {
		final String text;
		final int color;
		final int colorCjk;
		if (displayType == DisplayType.DESTINATION && displayOptions.contains(DisplayOption.ALTERNATE_ROUTE_TEXT.toString())) {
			final CabDisplayState.Frame frame = vehicle.persistentVehicleData.cabDisplayState.sample(vehicle.vehicleExtraData, vehicle.getIsOnRoute(), displayDefaultText, MainRenderer.getTimerMillis());
			if (frame.alpha == 0) {
				return;
			}
			text = applyDisplayOptions(frame.text);
			color = frame.ledColor(displayColorInt);
			colorCjk = frame.ledColor(displayColorCjkInt);
		} else {
			text = formatText(vehicle);
			color = displayColorInt;
			colorCjk = displayColorCjkInt;
		}
		// Reuse the lines of an unchanged sign. Sample the current text,
		// colour and font metrics as usual on each draw.
		if (lastLines == null || !lastLines.text.equals(text)) {
			lastLines = new TextLines(text, displayCjkSizeRatio);
		}
		final TextLines lines = lastLines;

		MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> {
			storedMatrixTransformations.transform(graphicsHolder, offset);

			for (final DisplayPartDetails displayPartDetails : displayPartDetailsList) {
				graphicsHolder.push();
				graphicsHolder.translate(displayPartDetails.x, displayPartDetails.y, displayPartDetails.z);
				graphicsHolder.rotateYDegrees(displayPartDetails.flipped ? 180 : 0);

				for (final ModelDisplayPart displayPart : displayPartDetails.modelDisplayParts) {
					displayPart.storedMatrixTransformations.transform(graphicsHolder, Vector3d.getZeroMapped());
					final double totalTextHeight = Math.min(displayPart.height - displayYPadding * 2, displayMaxLineHeight <= 0 ? Double.MAX_VALUE : displayMaxLineHeight * lines.totalHeight) / 16;
					final double textScale = totalTextHeight / lines.totalHeight / (TEXT_HEIGHT + LINE_PADDING);
					graphicsHolder.translate(displayXPadding / 16, displayYPadding / 16 + Math.max(0, getVerticalAlignment().getOffset(0, (float) (totalTextHeight - (displayPart.height - displayYPadding * 2) / 16))), -SMALL_OFFSET);

					for (int i = 0; i < lines.values.length; i++) {
						final double availableTextWidth = (displayPart.width - displayXPadding * 2) / 16;
						final double newTextScale = lines.scales[i] * textScale;
						final MutableText mutableText = lines.literal(i);
						final double textWidth = GraphicsHolder.getTextWidth(mutableText) * newTextScale;
						final HorizontalAlignment horizontalAlignment = getHorizontalAlignment(lines.cjk[i]);
						graphicsHolder.push();
						graphicsHolder.translate(Math.max(0, horizontalAlignment.getOffset(0, (float) (textWidth - availableTextWidth))), 0, 0);
						graphicsHolder.scale((float) (Math.min(1, availableTextWidth / textWidth) * newTextScale), (float) newTextScale, 1);
						graphicsHolder.drawText(mutableText, 0, 0, lines.cjk[i] ? colorCjk : color, false, GraphicsHolder.getDefaultLight());
						graphicsHolder.pop();
						graphicsHolder.translate(0, newTextScale * (TEXT_HEIGHT + LINE_PADDING), 0);
					}

					graphicsHolder.pop();
				}

				graphicsHolder.pop();
			}

			graphicsHolder.pop();
		});
	}

	private void addCube(Identifier texture, ObjectArrayList<ModelPartExtension> modelParts, Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, OptimizedModelWrapper.MaterialGroupWrapper>> materialGroupsForPartConditionAndRenderStage, double x, double y, double z, boolean flipped) {
		modelParts.forEach(modelPart -> Data.put(materialGroupsForPartConditionAndRenderStage, condition, renderStage, oldValue -> {
			final OptimizedModelWrapper.MaterialGroupWrapper materialGroup = oldValue == null ? new OptimizedModelWrapper.MaterialGroupWrapper(renderStage.shaderType, texture) : oldValue;
			materialGroup.addCube(modelPart, (x + doorAnimationType.getDoorAnimationX(doorXMultiplier, flipped, 0)) / 16, y / 16, (z + doorAnimationType.getDoorAnimationZ(doorZMultiplier, flipped, 0, false)) / 16, flipped, MAX_LIGHT_INTERIOR);
			return materialGroup;
		}, Object2ObjectOpenHashMap::new));
	}

	private void addObjModels(
			ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper> objModels,
			Object2ObjectOpenHashMap<PartCondition, Object2ObjectOpenHashMap<RenderStage, ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper>>> objModelsForPartConditionAndRenderStage
	) {
		Data.put(objModelsForPartConditionAndRenderStage, condition, renderStage, oldValue -> {
			final ObjectArrayList<OptimizedModelWrapper.ObjModelWrapper> newObjModels = oldValue == null ? new ObjectArrayList<>() : oldValue;
			newObjModels.addAll(objModels);
			return newObjModels;
		}, Object2ObjectOpenHashMap::new);
	}

	private String formatText(VehicleExtension vehicle) {
		if (displayType == DisplayType.SPEED_KMH) {
			return String.valueOf(Utilities.round(vehicle.getSpeed() * 3600, 1));
		}
		if (displayType == DisplayType.ACCELERATION_MPS2) {
			return String.valueOf(Utilities.round(vehicle.getLongitudinalAcceleration(), 2));
		}
		final String thisStation = getOrDefault(vehicle.vehicleExtraData.getThisStationName(), vehicle.vehicleExtraData.getPreviousStationName());
		final String nextStation = getOrDefault(vehicle.vehicleExtraData.getNextStationName(), vehicle.vehicleExtraData.getThisStationName(), vehicle.vehicleExtraData.getThisStationName());
		final boolean doorsOpen = vehicle.vehicleExtraData.getDoorMultiplier() > 0;

		final String text;
		switch (displayType) {
			case DESTINATION:
				text = displayOptions.contains(DisplayOption.ROUTE_TERMINUS.toString())
						? CabDisplayState.steadyDestination(vehicle.vehicleExtraData, vehicle.getIsOnRoute(), displayDefaultText)
						: vehicle.getIsOnRoute() ? destination(vehicle) : displayDefaultText;
				break;
			case CURRENT_ROUTE_DESTINATION:
				text = DisplayType.getCurrentRouteDestination(vehicle.vehicleExtraData, vehicle.getIsOnRoute(), displayDefaultText);
				break;
			case ROUTE_NUMBER:
				text = vehicle.getIsOnRoute() ? routeNumber(vehicle) : displayDefaultText;
				break;
			case DEPARTURE_INDEX:
				if (vehicle.getIsOnRoute()) {
					final StringBuilder stringBuilder = new StringBuilder(String.valueOf(vehicle.getDepartureIndex() + 1));
					final int startLength = stringBuilder.length();
					for (int i = startLength; i < displayPadZeros; i++) {
						stringBuilder.insert(0, "0");
					}
					text = stringBuilder.toString();
				} else {
					text = displayDefaultText;
				}
				break;
			case NEXT_STATION:
				text = vehicle.getIsOnRoute() ? doorsOpen ? thisStation : nextStation : displayDefaultText;
				break;
			case NEXT_STATION_KCR:
				text = vehicle.getIsOnRoute() ? DisplayType.getHongKongNextStationString(thisStation, nextStation, doorsOpen, true) : displayDefaultText;
				break;
			case NEXT_STATION_MTR:
				text = vehicle.getIsOnRoute() ? DisplayType.getHongKongNextStationString(thisStation, nextStation, doorsOpen, false) : displayDefaultText;
				break;
			case NEXT_STATION_UK:
				final String routeNumber = routeNumber(vehicle);
				final String routeName = getOrDefault(routeNumber + " ", routeNumber, "") + getOrDefault(vehicle.vehicleExtraData.getThisRouteName(), vehicle.vehicleExtraData.getNextRouteName(), vehicle.vehicleExtraData.getPreviousRouteName(), displayDefaultText, vehicle);
				text = vehicle.getIsOnRoute() ? DisplayType.getLondonNextStationString(routeName, thisStation, nextStation, vehicle.vehicleExtraData::iterateInterchanges, destination(vehicle), doorsOpen, vehicle.vehicleExtraData.getIsTerminating()) : displayDefaultText;
				break;
			case NEXT_STATION_VLINE:
				text = vehicle.persistentVehicleData.vLineDisplayState.getText(displayDefaultText);
				break;
			default:
				text = "";
				break;
		}

		return applyDisplayOptions(text);
	}

	private String destination(VehicleExtension vehicle) {
		return getOrDefault(vehicle.vehicleExtraData.getThisRouteDestination(), vehicle.vehicleExtraData.getNextRouteDestination(), vehicle.vehicleExtraData.getPreviousRouteDestination(), displayDefaultText, vehicle);
	}

	private String routeNumber(VehicleExtension vehicle) {
		return getOrDefault(vehicle.vehicleExtraData.getThisRouteNumber(), vehicle.vehicleExtraData.getNextRouteNumber(), vehicle.vehicleExtraData.getPreviousRouteNumber(), displayDefaultText, vehicle);
	}

	private String applyDisplayOptions(String text) {
		String newText = text;
		for (final String displayOption : displayOptions) {
			newText = EnumHelper.valueOf(DisplayOption.NONE, displayOption).format(newText);
		}
		return newText;
	}

	private HorizontalAlignment getHorizontalAlignment(boolean isCjk) {
		if (isCjk) {
			if (displayOptions.contains(DisplayOption.ALIGN_LEFT_CJK.toString())) {
				return HorizontalAlignment.LEFT;
			} else if (displayOptions.contains(DisplayOption.ALIGN_RIGHT_CJK.toString())) {
				return HorizontalAlignment.RIGHT;
			} else {
				return HorizontalAlignment.CENTER;
			}
		} else {
			if (displayOptions.contains(DisplayOption.ALIGN_LEFT.toString())) {
				return HorizontalAlignment.LEFT;
			} else if (displayOptions.contains(DisplayOption.ALIGN_RIGHT.toString())) {
				return HorizontalAlignment.RIGHT;
			} else {
				return HorizontalAlignment.CENTER;
			}
		}
	}

	private VerticalAlignment getVerticalAlignment() {
		if (displayOptions.contains(DisplayOption.ALIGN_TOP.toString())) {
			return VerticalAlignment.TOP;
		} else if (displayOptions.contains(DisplayOption.ALIGN_BOTTOM.toString())) {
			return VerticalAlignment.BOTTOM;
		} else {
			return VerticalAlignment.CENTER;
		}
	}

	private static ObjectIntImmutablePair<QueuedRenderLayer> getRenderProperties(RenderStage renderStage, int light, @Nullable VehicleExtension vehicle) {
		if (renderStage == RenderStage.ALWAYS_ON_LIGHT) {
			return new ObjectIntImmutablePair<>(QueuedRenderLayer.LIGHT_2, GraphicsHolder.getDefaultLight());
		} else if (vehicle != null) {
			if (vehicle.getIsOnRoute()) {
				switch (renderStage) {
					case LIGHT:
						return new ObjectIntImmutablePair<>(QueuedRenderLayer.LIGHT, GraphicsHolder.getDefaultLight());
					case INTERIOR:
						return new ObjectIntImmutablePair<>(QueuedRenderLayer.INTERIOR, MAX_LIGHT_INTERIOR);
					case INTERIOR_TRANSLUCENT:
						return new ObjectIntImmutablePair<>(QueuedRenderLayer.INTERIOR_TRANSLUCENT, MAX_LIGHT_INTERIOR);
				}
			} else {
				if (renderStage == RenderStage.INTERIOR_TRANSLUCENT) {
					return new ObjectIntImmutablePair<>(QueuedRenderLayer.EXTERIOR_TRANSLUCENT, light);
				}
			}
		}

		return new ObjectIntImmutablePair<>(QueuedRenderLayer.EXTERIOR, light);
	}

	private static Box addBox(Box box, double x, double y, double z, boolean flipped) {
		return new Box(
				(flipped ? -1 : 1) * box.getMinXMapped() + x / 16, box.getMinYMapped() + y / 16, (flipped ? 1 : -1) * box.getMinZMapped() + z / 16,
				(flipped ? -1 : 1) * box.getMaxXMapped() + x / 16, box.getMaxYMapped() + y / 16, (flipped ? 1 : -1) * box.getMaxZMapped() + z / 16
		);
	}

	private static void iteratePositions(ObjectArrayList<PartPosition> positions, ObjectArrayList<PartPosition> positionsFlipped, PositionCallback positionCallback) {
		positions.forEach(position -> positionCallback.accept(position.getX(), position.getY(), position.getZ(), false));
		positionsFlipped.forEach(position -> positionCallback.accept(-position.getX(), position.getY(), position.getZ(), true));
	}

	private static double getClosestDistance(double a1, double a2, double b1, double b2) {
		return Math.min(Math.min(Math.abs(b1 - a1), Math.abs(b1 - a2)), Math.min(Math.abs(b2 - a1), Math.abs(b2 - a2)));
	}

	private static int parseColor(String colorString, int defaultColor) {
		try {
			return Integer.parseInt(colorString, 16);
		} catch (Exception ignored) {
			return defaultColor;
		}
	}

	private static int rainbowColor() {
		final long timeR = System.currentTimeMillis() % 3000;
		final long timeG = (timeR + 1000) % 3000;
		final long timeB = (timeR + 2000) % 3000;
		int r = timeR < 2000 ? (int) Math.round(Math.sin(timeR * Math.PI / 2000) * 0xFF) : 0;
		int g = timeG < 2000 ? (int) Math.round(Math.sin(timeG * Math.PI / 2000) * 0xFF) : 0;
		int b = timeB < 2000 ? (int) Math.round(Math.sin(timeB * Math.PI / 2000) * 0xFF) : 0;
		return (r << 16) + (g << 8) + b;
	}

	private static String getOrDefault(String checkText, String defaultText) {
		return getOrDefault(checkText, checkText, defaultText);
	}

	private static <T> T getOrDefault(T outputValue, String checkText, T defaultValue) {
		return checkText.isEmpty() ? defaultValue : outputValue;
	}

	private static <T> T getOrDefault(T thisRouteData, T nextRouteData, T previousRouteData, T defaultValue, Vehicle vehicle) {
		if (vehicle.vehicleExtraData.getThisRouteId() != 0) {
			return thisRouteData;
		} else if (vehicle.vehicleExtraData.getNextRouteId() != 0) {
			return nextRouteData;
		} else if (vehicle.vehicleExtraData.getPreviousRouteId() != 0) {
			return previousRouteData;
		} else {
			return defaultValue;
		}
	}

	private static final class TextLines {
		private final String text;
		private final String[] values;
		private final MutableText[] literals;
		private final boolean[] cjk;
		private final double[] scales;
		private final double totalHeight;
		private boolean useMTRFont;
		private long generation;

		private TextLines(String text, double cjkSizeRatio) {
			this.text = text;
			values = text.split("\\|");
			literals = new MutableText[values.length];
			useMTRFont = Config.getClient().getUseMTRFont();
			generation = CustomResourceLoader.getResourceGeneration();
			cjk = new boolean[values.length];
			scales = new double[values.length];
			double height = 0;
			for (int i = 0; i < values.length; i++) {
				cjk[i] = IGui.isCjk(values[i]);
				scales[i] = !cjk[i] || cjkSizeRatio <= 0 ? 1 : cjkSizeRatio;
				height += scales[i];
			}
			totalHeight = height;
		}

		// These private literals are only passed to the text renderer. Style
		// them once while the font setting and resource pack stay the same.
		private MutableText literal(int index) {
			final boolean useFont = Config.getClient().getUseMTRFont();
			final long current = CustomResourceLoader.getResourceGeneration();
			if (useMTRFont != useFont || generation != current) {
				useMTRFont = useFont;
				generation = current;
				Arrays.fill(literals, null);
			}
			if (literals[index] == null) {
				literals[index] = IDrawing.withMTRFont(TextHelper.literal(values[index]));
			}
			return literals[index];
		}
	}

	private static class PartDetails {

		@Nullable
		private Box doorway;
		private final ObjectArrayList<ModelPartExtension> modelParts;
		private final OptimizedModelWrapper optimizedModel;
		private final Box box;
		private final double x;
		private final double y;
		private final double z;
		private final boolean flipped;

		private PartDetails(ObjectArrayList<ModelPartExtension> modelParts, @Nullable OptimizedModelWrapper optimizedModel, Box box, double x, double y, double z, boolean flipped) {
			this.modelParts = OptimizedRenderer.hasOptimizedRendering() ? new ObjectArrayList<>() : modelParts;
			this.optimizedModel = optimizedModel;
			this.box = box;
			this.x = x;
			this.y = y;
			this.z = z;
			this.flipped = flipped;
		}
	}

	private static class DisplayPartDetails {

		private final ObjectArrayList<ModelDisplayPart> modelDisplayParts;
		private final double x;
		private final double y;
		private final double z;
		private final boolean flipped;

		private DisplayPartDetails(ObjectArrayList<ModelDisplayPart> modelDisplayParts, double x, double y, double z, boolean flipped) {
			this.modelDisplayParts = modelDisplayParts;
			this.x = x / 16;
			this.y = y / 16;
			this.z = z / 16;
			this.flipped = flipped;
		}
	}

	@FunctionalInterface
	private interface PositionCallback {
		void accept(double x, double y, double z, boolean flipped);
	}
}
