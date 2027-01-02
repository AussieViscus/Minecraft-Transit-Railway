package org.mtr.mod.render;

import com.logisticscraft.occlusionculling.OcclusionCullingInstance;
import com.logisticscraft.occlusionculling.util.Vec3d;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntObjectImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectBooleanImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.*;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.CabDisplayState;
import org.mtr.mod.data.HcmtTrip;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.MetroDisplay;
import org.mtr.mod.data.PersistentVehicleData;
import org.mtr.mod.data.VLineDisplayState;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.item.ItemDriverKey;
import org.mtr.mod.packet.PacketRequestData;
import org.mtr.mod.resource.Interpolation;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.resource.VehicleResourceCache;
import org.mtr.mod.servlet.ResourcePackCreatorOperationServlet;
import org.mtr.mod.sound.VehicleLoopingSoundInstance;
import org.mtr.mod.structure.VicTrainDoors;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public class RenderVehicles implements IGui {

	public static final ObjectArrayList<RidingPlayerInterpolation> RIDING_PLAYER_INTERPOLATIONS = new ObjectArrayList<>();
	private static Object seatedPlayer;

	public static boolean isSeatedModel(Object player) {
		return seatedPlayer == player;
	}

	// With mod loaders, defining these classes and their superclasses on the
	// first visible frame can be more expensive than actually drawing a train.
	// Class literals resolve the types without constructing a vehicle, running
	// its simulation, querying the world or starting any sounds.
	public static void prepareForFleet() {
		DoorwayCache.prepareScratch();
		final Class<?>[] types = {
				PositionAndRotation.class, PreviousConnectionPositions.class, PreviousGangwayMovementPositions.class, GangwayMovementPositions.class,
				RenderVehicleHelper.class, RenderVehicleHelper.DoorwayScan.class, DoorwayCache.Bounds.class, DoorwayCache.GateUpdater.class, Long2LongOpenHashMap.class,
				VehicleExtension.class, PersistentVehicleData.class, VehicleResource.ModelConsumer.class, ObjectDoubleImmutablePair.class,
				VehicleLoopingSoundInstance.class, ScrollingText.class, VLineDisplayState.class,
				MetroDisplay.class, MetroDisplay.Layout.class, MetroDisplay.Page.class, MetroDisplay.Draw.class, HcmtTrip.class, HcmtTrip.Layout.class, HcmtTrip.Page.class,
				CabDisplayState.Frame.class, NativeImage.class, Style.class,
				IGui.HorizontalAlignment.class, IGui.VerticalAlignment.class
		};
		Init.LOGGER.debug("Resolved {} vehicle rendering types", types.length);
	}

	private static boolean withinSoundRange(Vector3d camera, Vector position, int blocks) {
		final double x = camera.getXMapped() - position.x, y = camera.getYMapped() - position.y, z = camera.getZMapped() - position.z;
		return blocks > 0 && x * x + y * y + z * z < (double) blocks * blocks;
	}

	public static void render(long millisElapsed, Vector3d cameraShakeOffset) {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		final ClientPlayerEntity clientPlayerEntity = minecraftClient.getPlayerMapped();
		if (clientWorld == null || clientPlayerEntity == null || MinecraftClientData.getInstance().vehicles.isEmpty()) {
			return;
		}

		final boolean renderingShadows = MainRenderer.renderingShadows();
		final ObjectArrayList<Function<OcclusionCullingInstance, Runnable>> cullingTasks = new ObjectArrayList<>();
		final Vector3d cameraPosition = minecraftClient.getGameRendererMapped().getCamera().getPos();
		final int soundRange = CustomResourceLoader.getAudibleDistance();
		final int view = InitClient.getRenderDistanceInBlocks();
		final boolean extendedTracking = PacketRequestData.trackingRadius(view, soundRange) > view;
		final Vec3d camera = new Vec3d(cameraPosition.getXMapped(), cameraPosition.getYMapped(), cameraPosition.getZMapped());

		// When riding a moving vehicle, the client movement is always out of sync with the vehicle rendering. This produces annoying shaking effects.
		// Offsets are used to render the vehicle with respect to the player position rather than the absolute world position, eliminating shaking.

		final boolean canRide = !clientPlayerEntity.isSpectator();

		// Iterate all vehicles that the client knows about
		MinecraftClientData.getInstance().vehicles.forEach(vehicle -> {
			// Used to store gangway or barrier connection positions of the previously iterated car
			final ObjectArrayList<PreviousConnectionPositions> previousGangwayPositionsList = new ObjectArrayList<>();
			final ObjectArrayList<PreviousConnectionPositions> previousBarrierPositionsList = new ObjectArrayList<>();
			final PreviousGangwayMovementPositions previousGangwayMovementPositions = new PreviousGangwayMovementPositions();

			// Calculating vehicle transformations in advance
			final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars = vehicle.getSmoothedVehicleCarsAndPositions(millisElapsed);
			final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectObjectImmutablePair<ObjectArrayList<PositionAndRotation>, PositionAndRotation>>> vehiclePropertiesList = new ObjectArrayList<>(cars.size());
			final boolean hasPitch = vehicle.getTransportMode().hasPitchAscending || vehicle.getTransportMode().hasPitchDescending;
			cars.forEach(car -> {
				final ObjectArrayList<PositionAndRotation> bogiePositions = new ObjectArrayList<>(car.right().size());
				car.right().forEach(pair -> bogiePositions.add(new PositionAndRotation(pair.left(), pair.right(), true)));
				final PositionAndRotation carPosition = new PositionAndRotation(bogiePositions, car.left(), hasPitch);
				vehiclePropertiesList.add(new ObjectObjectImmutablePair<>(car.left(), new ObjectObjectImmutablePair<>(bogiePositions, carPosition)));
			});

			// Riding offset
			final IntObjectImmutablePair<ObjectObjectImmutablePair<Vector3d, Double>> ridingVehicleCarNumberAndOffset = VehicleRidingMovement.getRidingVehicleCarNumberAndOffset(vehicle.getId());
			final int ridingCarNumber;
			final PositionAndRotation ridingCarPositionAndRotation;
			final Vector3d offsetVector;
			final Double offsetRotation;
			if (ridingVehicleCarNumberAndOffset == null || ridingVehicleCarNumberAndOffset.leftInt() >= vehiclePropertiesList.size()) {
				ridingCarNumber = -1;
				ridingCarPositionAndRotation = null;
				offsetVector = null;
				offsetRotation = null;
			} else {
				ridingCarNumber = ridingVehicleCarNumberAndOffset.leftInt();
				ridingCarPositionAndRotation = vehiclePropertiesList.get(ridingCarNumber).right().right();
				offsetVector = ridingVehicleCarNumberAndOffset.right().left();
				final Double tempOffsetRotation = ridingVehicleCarNumberAndOffset.right().right();
				offsetRotation = tempOffsetRotation == null ? null : tempOffsetRotation + (Math.abs(Utilities.circularDifference(Math.round(EntityHelper.getYaw(new Entity(clientPlayerEntity.data))), Math.round(minecraftClient.getGameRendererMapped().getCamera().getYaw()), 360)) > 90 ? Math.PI : 0);
			}

			// A passenger can look away while boarding. Keep screen collision in
			// step with a stopped train even if the car itself has been culled.
			final VicTrainDoors fleet = VicTrainDoors.stopped(vehicle);
			final double screenSlide = fleet != null ? fleet.slide(vehicle.persistentVehicleData.getDoorValue(),
					vehicle.persistentVehicleData.getAdjustedDoorMultiplier(vehicle.vehicleExtraData) > 0) : 0;

			// Iterate all cars of a vehicle
			iterateWithIndex(vehiclePropertiesList, (carNumber, vehicleCarDetails) -> {
				final PositionAndRotation absoluteVehicleCarPositionAndRotation = vehicleCarDetails.right().right();
				final Vector position = absoluteVehicleCarPositionAndRotation.position;
				final double longestDimension = vehicle.persistentVehicleData.longestDimensions[carNumber];
				// Only the audio needs cars beyond the normal view distance.
				final boolean beyondView = extendedTracking && !VehicleRidingMovement.isRiding(vehicle.getId()) &&
						(Math.abs(cameraPosition.getXMapped() - position.x) > view + longestDimension || Math.abs(cameraPosition.getZMapped() - position.z) > view + longestDimension);
				if (!beyondView) cullingTasks.add(occlusionCullingInstance -> {
					final boolean shouldRender = occlusionCullingInstance.isAABBVisible(new Vec3d(
							vehicleCarDetails.right().right().position.x - longestDimension,
							vehicleCarDetails.right().right().position.y - 8,
							vehicleCarDetails.right().right().position.z - longestDimension
					), new Vec3d(
							vehicleCarDetails.right().right().position.x + longestDimension,
							vehicleCarDetails.right().right().position.y + 8,
							vehicleCarDetails.right().right().position.z + longestDimension
					), camera);
					return () -> vehicle.persistentVehicleData.rayTracing[carNumber] = shouldRender;
				});

				final boolean visible = !beyondView && (vehicle.persistentVehicleData.rayTracing[carNumber] || VehicleRidingMovement.isRiding(vehicle.getId()));
				final boolean checkSound = !visible && !renderingShadows && withinSoundRange(cameraPosition, position, soundRange);
				final boolean checkDoors = !beyondView && screenSlide > 0;
				if (visible || checkDoors || checkSound) {
					CustomResourceLoader.getVehicleById(vehicle.getTransportMode(), vehicleCarDetails.left().getVehicleId(), vehicleResourceDetails -> {
						final VehicleResource vehicleResource = vehicleResourceDetails.left();
						// A configured motor can be heard across an obstruction.
						// Audio-only updates don't have to load geometry or check doors.
						if (!renderingShadows && (visible || checkSound && withinSoundRange(cameraPosition, position, vehicleResource.getAudibleDistance()))) {
							vehicle.playMotorSound(vehicleResource, carNumber, position);
							if (!visible && !vehicle.isMoving()) vehicle.playDoorSound(vehicleResource, carNumber, position, true);
						}
						if (!visible && !checkDoors) return;
						final VehicleResourceCache vehicleResourceCache = vehicleResource.getCachedVehicleResource(carNumber, vehicle.vehicleExtraData.immutableVehicleCars.size(), false);
						if (!visible) {
							if (vehicleResourceCache != null) {
								for (final Box doorway : vehicleResourceCache.doorways) {
									RenderVehicleHelper.metroDoor(clientWorld, doorway, absoluteVehicleCarPositionAndRotation, screenSlide);
								}
							}
							return;
						}
						final boolean fromResourcePackCreator = vehicleResourceDetails.rightBoolean() && !vehicle.getIsOnRoute();
						final int[] scrollingDisplayIndexTracker = {0};

						// Riding offset
						final PositionAndRotation vehicleCarRenderingPositionAndRotation = getRenderPositionAndRotation(offsetVector, offsetRotation, ridingCarPositionAndRotation, absoluteVehicleCarPositionAndRotation, cameraShakeOffset);

						// Render each bogie of the car
						iterateWithIndex(vehicleCarDetails.right().left(), (bogieIndex, absoluteBogiePositionAndRotation) -> {
							final PositionAndRotation bogieRenderingPositionAndRotation = getRenderPositionAndRotation(offsetVector, offsetRotation, ridingCarPositionAndRotation, absoluteBogiePositionAndRotation, cameraShakeOffset);
							final StoredMatrixTransformations storedMatrixTransformations = getStoredMatrixTransformations(offsetVector == null, bogieRenderingPositionAndRotation, 0);
							if (OptimizedRenderer.hasOptimizedRendering()) {
								vehicleResource.queueBogie(bogieIndex, storedMatrixTransformations, vehicle, absoluteVehicleCarPositionAndRotation.light);
							} else {
								vehicleResource.iterateBogieModels(bogieIndex, (modelIndex, model) -> model.render(storedMatrixTransformations, vehicle, carNumber, scrollingDisplayIndexTracker, absoluteVehicleCarPositionAndRotation.light, new ObjectArrayList<>(), fromResourcePackCreator));
							}
						});

						// Player position relative to the car
						final Vector3d playerPosition = absoluteVehicleCarPositionAndRotation.transformBackwards(clientPlayerEntity.getPos());
						Vector3d boardingPosition = playerPosition;
						// A temporary list to store all floors and doorways for player movement
						final ObjectArrayList<ObjectBooleanImmutablePair<Box>> floorsAndDoorways = new ObjectArrayList<>();
						final ObjectArrayList<Box> openFloorsAndDoorways = new ObjectArrayList<>();
						// Extra floors to be used to define where the gangways are
						final GangwayMovementPositions gangwayMovementPositions1 = new GangwayMovementPositions(absoluteVehicleCarPositionAndRotation, false);
						final GangwayMovementPositions gangwayMovementPositions2 = new GangwayMovementPositions(absoluteVehicleCarPositionAndRotation, true);
						// Find open doorways (close to platform blocks, unlocked platform screen doors, or unlocked automatic platform gates)
						final ObjectArrayList<ObjectDoubleImmutablePair<Box>> openDoorways;
						if (vehicleResourceCache != null && fromResourcePackCreator) {
							openDoorways = vehicle.persistentVehicleData.checkCanOpenDoors() ? vehicleResourceCache.doorways.stream().map(doorway -> new ObjectDoubleImmutablePair<>(doorway, 0)).collect(Collectors.toCollection(ObjectArrayList::new)) : new ObjectArrayList<>();
							if (canRide) openDoorways.forEach(door -> openFloorsAndDoorways.add(door.left()));
							vehicle.persistentVehicleData.overrideDoorMultiplier(ResourcePackCreatorOperationServlet.getDoorMultiplier());
						} else if (vehicleResourceCache == null || !vehicle.getTransportMode().continuousMovement && vehicle.isMoving()) {
							openDoorways = new ObjectArrayList<>();
						} else {
							final ObjectArrayList<Vector3d> doorHoldingPlayerOffsetPositions = new ObjectArrayList<>();
							// Check if this player is holding doors
							if (ridingCarNumber == carNumber && offsetVector != null) {
								doorHoldingPlayerOffsetPositions.add(offsetVector);
							}
							// Check if other players are holding doors
							vehicle.vehicleExtraData.iterateRidingEntities(vehicleRidingEntity -> {
								if (vehicleRidingEntity.getRidingCar() == carNumber && !vehicleRidingEntity.uuid.equals(clientPlayerEntity.getUuid())) {
									doorHoldingPlayerOffsetPositions.add(new Vector3d(vehicleRidingEntity.getX(), vehicleRidingEntity.getY(), vehicleRidingEntity.getZ()));
								}
							});
							openDoorways = new ObjectArrayList<>();
							final DoorwayCache doorwayCache = vehicle.persistentVehicleData.getDoorwayCache(carNumber);
							RenderVehicleHelper.prepareDoorways(doorwayCache, clientWorld, vehicleResourceCache, absoluteVehicleCarPositionAndRotation);
							final DoorwayCache.GateUpdater updateGate = (x, y, z, value) -> RenderVehicleHelper.updateGate(clientWorld, new BlockPos(x, y, z), value);
							for (int doorwayIndex = 0; doorwayIndex < vehicleResourceCache.doorways.size(); doorwayIndex++) {
								final Box doorway = vehicleResourceCache.doorways.get(doorwayIndex);
								final Box passage = canRide || !doorHoldingPlayerOffsetPositions.isEmpty() ?
										RenderVehicleHelper.passage(doorway, doorwayCache.deckY(doorwayIndex), absoluteVehicleCarPositionAndRotation.position.y) : doorway;
								double doorBlockedAmount = 0;
								for (final Vector3d doorHoldingPlayerOffset : doorHoldingPlayerOffsetPositions) {
									final double thisDoorBlockedAmount = RenderVehicleHelper.getDoorBlockedAmount(passage, doorHoldingPlayerOffset.getXMapped(), doorHoldingPlayerOffset.getYMapped(), doorHoldingPlayerOffset.getZMapped());
									if (thisDoorBlockedAmount > 0 && doorHoldingPlayerOffset == offsetVector) {
										VehicleRidingMovement.overrideDoors();
									}
									if (thisDoorBlockedAmount > doorBlockedAmount) {
										doorBlockedAmount = thisDoorBlockedAmount;
									}
								}
								final boolean canOpenDoors;
								if (doorwayCache.hasMetroScreen(doorwayIndex)) {
									canOpenDoors = fleet != null && RenderVehicleHelper.metroDoor(clientWorld, doorway,
											absoluteVehicleCarPositionAndRotation, Math.max(doorBlockedAmount, screenSlide));
								} else {
									canOpenDoors = doorwayCache.apply(doorwayIndex, Math.max(doorBlockedAmount, vehicle.persistentVehicleData.getDoorValue() * 2), updateGate);
								}
								final boolean open = canOpenDoors && (doorBlockedAmount > 0 || vehicle.persistentVehicleData.checkCanOpenDoors());
								if (passage != doorway) {
									final Vector3d crossing = doorwayCache.crossedDoor(doorwayIndex, passage, playerPosition, open && canRide && ridingCarNumber < 0, InitClient.getGameMillis());
									if (crossing != null) boardingPosition = crossing;
								}
								if (open) {
									openDoorways.add(new ObjectDoubleImmutablePair<>(doorway, doorBlockedAmount));
									if (canRide) openFloorsAndDoorways.add(passage);
								}
							}
						}
						final double oscillationAmount = vehicle.persistentVehicleData.getOscillation(carNumber).getAmount() * Config.getClient().getVehicleOscillationMultiplier();

						if (canRide) {
							final int openDoorCount = openFloorsAndDoorways.size();

							if (vehicleResourceCache != null && !vehicleResourceCache.floors.isEmpty()) {
								// A car can have many floor boxes. Check the current player's
								// hands once for this car, before testing any of its floors.
								final ItemDriverKey driverKey = VehicleRidingMovement.isRiding(vehicle.getId()) ? null : VehicleRidingMovement.getValidHoldingKey(vehicle.vehicleExtraData.getDepotId());
								final boolean canBoard = driverKey != null && (driverKey.canBoardAnyVehicle || vehicle.vehicleExtraData.getIsManualAllowed());
								vehicleResourceCache.floors.forEach(floor -> {
									floorsAndDoorways.add(new ObjectBooleanImmutablePair<>(floor, true));
									if (canBoard) {
										openFloorsAndDoorways.add(floor);
									}
									RenderVehicleHelper.renderFloorOrDoorway(floor, ARGB_WHITE, playerPosition, vehicleCarRenderingPositionAndRotation, offsetVector == null);
									// Find the floors with the lowest and highest Z values to be used to define where the gangways are
									gangwayMovementPositions1.check(floor);
									gangwayMovementPositions2.check(floor);
								});
							}

							// Keep floors before doors for movement, and the model's unmodified boxes for animation.
							for (int i = 0; i < openDoorCount; i++) {
								final Box doorway = openFloorsAndDoorways.get(i);
								floorsAndDoorways.add(new ObjectBooleanImmutablePair<>(doorway, false));
								RenderVehicleHelper.renderFloorOrDoorway(doorway, 0xFFFF0000, playerPosition, vehicleCarRenderingPositionAndRotation, offsetVector == null);
							}

							// Check and mount player
							VehicleRidingMovement.startRiding(openFloorsAndDoorways, vehicle.vehicleExtraData.getDepotId(), vehicle.vehicleExtraData.getSidingId(), vehicle.getId(), carNumber, boardingPosition.getXMapped(), boardingPosition.getYMapped(), boardingPosition.getZMapped(), absoluteVehicleCarPositionAndRotation.yaw);
						}

						if (!renderingShadows && !openDoorways.isEmpty()) {
							vehicle.playDoorSound(vehicleResource, carNumber, position);
						}

						// Each car can have more than one model defined
						final StoredMatrixTransformations storedMatrixTransformations = getStoredMatrixTransformations(offsetVector == null, vehicleCarRenderingPositionAndRotation, oscillationAmount);
						if (vehicleResourceCache != null) {
							if (vehicleResourceCache.hasCoupler1 && carNumber > 0) {
								final var adjacent = vehiclePropertiesList.get(carNumber - 1);
								storedMatrixTransformations.coupler1 = couplingTransform(offsetVector == null, vehicleCarRenderingPositionAndRotation, vehicleCarDetails.left(),
										getRenderPositionAndRotation(offsetVector, offsetRotation, ridingCarPositionAndRotation, adjacent.right().right(), cameraShakeOffset), adjacent.left(), true);
							}
							if (vehicleResourceCache.hasCoupler2 && carNumber + 1 < vehiclePropertiesList.size()) {
								final var adjacent = vehiclePropertiesList.get(carNumber + 1);
								storedMatrixTransformations.coupler2 = couplingTransform(offsetVector == null, vehicleCarRenderingPositionAndRotation, vehicleCarDetails.left(),
										getRenderPositionAndRotation(offsetVector, offsetRotation, ridingCarPositionAndRotation, adjacent.right().right(), cameraShakeOffset), adjacent.left(), false);
							}
						}
						if (OptimizedRenderer.hasOptimizedRendering()) {
							vehicleResource.queue(storedMatrixTransformations, vehicle, carNumber, vehicle.vehicleExtraData.immutableVehicleCars.size(), absoluteVehicleCarPositionAndRotation.light, openDoorways.isEmpty());
						}

						vehicleResource.iterateModels(carNumber, vehicle.vehicleExtraData.immutableVehicleCars.size(), (modelIndex, model) -> {
							model.render(storedMatrixTransformations, vehicle, carNumber, scrollingDisplayIndexTracker, absoluteVehicleCarPositionAndRotation.light, openDoorways, fromResourcePackCreator);

							while (modelIndex >= previousGangwayPositionsList.size()) {
								previousGangwayPositionsList.add(new PreviousConnectionPositions());
							}

							while (modelIndex >= previousBarrierPositionsList.size()) {
								previousBarrierPositionsList.add(new PreviousConnectionPositions());
							}

							// Render gangway
							renderConnection(
									vehicleResource.hasGangway1(),
									vehicleResource.hasGangway2(),
									true,
									previousGangwayPositionsList.get(modelIndex),
									model.modelProperties.gangwayInnerSideTexture,
									model.modelProperties.gangwayInnerTopTexture,
									model.modelProperties.gangwayInnerBottomTexture,
									model.modelProperties.gangwayOuterSideTexture,
									model.modelProperties.gangwayOuterTopTexture,
									model.modelProperties.gangwayOuterBottomTexture,
									vehicleCarRenderingPositionAndRotation,
									offsetVector == null,
									vehicleCarDetails.left().getLength(),
									model.modelProperties.getGangwayWidth(),
									model.modelProperties.getGangwayHeight(),
									model.modelProperties.getGangwayYOffset(),
									model.modelProperties.getGangwayZOffset(),
									oscillationAmount,
									vehicle.getIsOnRoute()
							);

							// Render barrier
							renderConnection(
									vehicleResource.hasBarrier1(),
									vehicleResource.hasBarrier2(),
									false,
									previousBarrierPositionsList.get(modelIndex),
									model.modelProperties.barrierInnerSideTexture,
									model.modelProperties.barrierInnerTopTexture,
									model.modelProperties.barrierInnerBottomTexture,
									model.modelProperties.barrierOuterSideTexture,
									model.modelProperties.barrierOuterTopTexture,
									model.modelProperties.barrierOuterBottomTexture,
									vehicleCarRenderingPositionAndRotation,
									offsetVector == null,
									vehicleCarDetails.left().getLength(),
									model.modelProperties.getBarrierWidth(),
									model.modelProperties.getBarrierHeight(),
									model.modelProperties.getBarrierYOffset(),
									model.modelProperties.getBarrierZOffset(),
									oscillationAmount,
									vehicle.getIsOnRoute()
							);
						});

						// If the vehicle has gangways, add extra floors to define where the gangways are
						final Box gangwayConnectionFloor1 = gangwayMovementPositions1.getBox();
						if (vehicleResource.hasGangway1()) {
							RenderVehicleHelper.renderFloorOrDoorway(gangwayConnectionFloor1, 0xFF0000FF, playerPosition, vehicleCarRenderingPositionAndRotation, offsetVector == null);
							floorsAndDoorways.add(new ObjectBooleanImmutablePair<>(gangwayConnectionFloor1, true));
						}
						final Box gangwayConnectionFloor2 = gangwayMovementPositions2.getBox();
						if (vehicleResource.hasGangway2()) {
							RenderVehicleHelper.renderFloorOrDoorway(gangwayConnectionFloor2, 0xFF0000FF, playerPosition, vehicleCarRenderingPositionAndRotation, offsetVector == null);
							floorsAndDoorways.add(new ObjectBooleanImmutablePair<>(gangwayConnectionFloor2, true));
						}

						final DriverSeat driverSeat = vehicle.getTransportMode() == TransportMode.TRAIN ? DriverSeat.forCar(vehicleCarDetails.left().getVehicleId()) : null;
						// Render the current riding player
						if (ridingCarNumber == carNumber && offsetVector != null && minecraftClient.getGameRendererMapped().getCamera().isThirdPerson()) {
							renderPlayer(new Entity(clientPlayerEntity.data), -1, 0, 0, offsetVector, offsetVector, offsetRotation, absoluteVehicleCarPositionAndRotation, absoluteVehicleCarPositionAndRotation, cameraShakeOffset, VehicleRidingMovement.isSeated() ? driverSeat : null);
						}

						// Render other players on this vehicle
						vehicle.vehicleExtraData.iterateRidingEntities(vehicleRidingEntity -> {
							final boolean isOnBackGangway = vehicleRidingEntity.getIsOnGangway() && vehicleRidingEntity.getZ() < 0.5;

							if (vehicleRidingEntity.getRidingCar() - (isOnBackGangway ? 1 : 0) == carNumber && !vehicleRidingEntity.uuid.equals(clientPlayerEntity.getUuid())) {
								final PlayerEntity ridingPlayer = clientWorld.getPlayerByUuid(vehicleRidingEntity.uuid);

								if (ridingPlayer != null) {
									double playerRidingX;
									double playerRidingY;
									double playerRidingZ;

									if (vehicleRidingEntity.getIsOnGangway()) {
										if (isOnBackGangway) {
											playerRidingX = getPositionFromPercentage(vehicleRidingEntity.getX(), gangwayConnectionFloor2.getMinXMapped() + RenderVehicleHelper.HALF_PLAYER_WIDTH, gangwayConnectionFloor2.getMaxXMapped() - RenderVehicleHelper.HALF_PLAYER_WIDTH);
											playerRidingY = getPositionFromPercentage(vehicleRidingEntity.getY(), gangwayConnectionFloor2.getMinYMapped(), gangwayConnectionFloor2.getMaxYMapped());
											playerRidingZ = getPositionFromPercentage(vehicleRidingEntity.getZ(), gangwayConnectionFloor2.getMinZMapped() + (gangwayConnectionFloor2.getMaxZMapped() - gangwayConnectionFloor2.getMinZMapped()) / 2, gangwayConnectionFloor2.getMaxZMapped());
										} else {
											playerRidingX = getPositionFromPercentage(vehicleRidingEntity.getX(), gangwayConnectionFloor1.getMinXMapped() + RenderVehicleHelper.HALF_PLAYER_WIDTH, gangwayConnectionFloor1.getMaxXMapped() - RenderVehicleHelper.HALF_PLAYER_WIDTH);
											playerRidingY = getPositionFromPercentage(vehicleRidingEntity.getY(), gangwayConnectionFloor1.getMinYMapped(), gangwayConnectionFloor1.getMaxYMapped());
											playerRidingZ = getPositionFromPercentage(vehicleRidingEntity.getZ(), gangwayConnectionFloor1.getMinZMapped(), gangwayConnectionFloor1.getMaxZMapped() - (gangwayConnectionFloor1.getMaxZMapped() - gangwayConnectionFloor1.getMinZMapped()) / 2);
										}
									} else {
										playerRidingX = vehicleRidingEntity.getX();
										playerRidingY = vehicleRidingEntity.getY();
										playerRidingZ = vehicleRidingEntity.getZ();
									}

									renderPlayer(new Entity(ridingPlayer.data), carNumber, gangwayConnectionFloor1.getMinZMapped(), gangwayConnectionFloor2.getMaxZMapped(), new Vector3d(playerRidingX, playerRidingY, playerRidingZ), offsetVector, offsetRotation, absoluteVehicleCarPositionAndRotation, ridingCarPositionAndRotation, cameraShakeOffset, vehicleRidingEntity.isSeated() ? driverSeat : null);
								}
							}
						});

						if (canRide) {
							// Main logic for player movement inside the car
							VehicleRidingMovement.movePlayer(
									millisElapsed, vehicle.getId(), carNumber,
									floorsAndDoorways,
									vehicleResource.hasGangway1() ? previousGangwayMovementPositions.gangwayMovementPositions : null,
									vehicleResource.hasGangway1() ? gangwayMovementPositions1 : null,
									vehicleResource.hasGangway2() ? gangwayMovementPositions2 : null,
									absoluteVehicleCarPositionAndRotation, driverSeat
							);
						}

						previousGangwayMovementPositions.gangwayMovementPositions = gangwayMovementPositions2;
					});
				}
			});
		});

		if (!cullingTasks.isEmpty() && !renderingShadows) {
			MainRenderer.WORKER_THREAD.scheduleVehicles(occlusionCullingInstance -> {
				final ObjectArrayList<Runnable> tasks = new ObjectArrayList<>();
				cullingTasks.forEach(occlusionCullingInstanceRunnableFunction -> tasks.add(occlusionCullingInstanceRunnableFunction.apply(occlusionCullingInstance)));
				minecraftClient.execute(() -> tasks.forEach(Runnable::run));
			});
		}
	}

	/**
	 * Gets a new {@link PositionAndRotation} object, either of the absolute position or relative to the player, depending on if the player is currently riding the vehicle.
	 *
	 * @param offsetVector                 if riding, the riding position relative to the centre of the riding car
	 * @param offsetRotation               if riding, the riding rotation relative to the angle of the riding car
	 * @param ridingCarPositionAndRotation the {@link PositionAndRotation} of the car being ridden in
	 * @param renderingPositionAndRotation the {@link PositionAndRotation} of the current object to be rendered
	 * @param cameraShakeOffset            additional camera shake
	 * @return the adjusted {@link PositionAndRotation} object
	 */
	public static PositionAndRotation getRenderPositionAndRotation(@Nullable Vector3d offsetVector, @Nullable Double offsetRotation, @Nullable PositionAndRotation ridingCarPositionAndRotation, PositionAndRotation renderingPositionAndRotation, Vector3d cameraShakeOffset) {
		if (offsetVector == null || ridingCarPositionAndRotation == null) {
			// Normal absolute rendering
			return renderingPositionAndRotation;
		} else if (offsetRotation == null) {
			// Offset rendering
			return new PositionAndRotation(new Vector(-offsetVector.getXMapped(), -offsetVector.getYMapped(), -offsetVector.getZMapped()).rotateX(ridingCarPositionAndRotation.pitch).rotateY(ridingCarPositionAndRotation.yaw).add(
					cameraShakeOffset.getXMapped() + renderingPositionAndRotation.position.x - ridingCarPositionAndRotation.position.x,
					cameraShakeOffset.getYMapped() + renderingPositionAndRotation.position.y - ridingCarPositionAndRotation.position.y,
					cameraShakeOffset.getZMapped() + renderingPositionAndRotation.position.z - ridingCarPositionAndRotation.position.z
			), renderingPositionAndRotation.yaw, renderingPositionAndRotation.pitch);
		} else {
			// Offset rendering with rotation
			final double ridingRotation = offsetRotation - ridingCarPositionAndRotation.yaw - Math.toRadians(MinecraftClient.getInstance().getGameRendererMapped().getCamera().getYaw());
			return new PositionAndRotation(new Vector(-offsetVector.getXMapped(), -offsetVector.getYMapped(), -offsetVector.getZMapped()).rotateX(ridingCarPositionAndRotation.pitch).rotateY(ridingCarPositionAndRotation.yaw).add(
					renderingPositionAndRotation.position.x - ridingCarPositionAndRotation.position.x,
					renderingPositionAndRotation.position.y - ridingCarPositionAndRotation.position.y,
					renderingPositionAndRotation.position.z - ridingCarPositionAndRotation.position.z
			).rotateY(ridingRotation).add(
					cameraShakeOffset.getXMapped(),
					cameraShakeOffset.getYMapped(),
					cameraShakeOffset.getZMapped()
			), renderingPositionAndRotation.yaw + ridingRotation, renderingPositionAndRotation.pitch);
		}
	}

	private static StoredMatrixTransformations couplingTransform(boolean useOffset, PositionAndRotation car, VehicleCar model, PositionAndRotation adjacent, VehicleCar other, boolean first) {
		final double sign = first ? -1 : 1;
		final double face = sign * (model.getTotalLength(!first, first) - model.getLength() / 2);
		final double otherFace = -sign * (other.getTotalLength(first, !first) - other.getLength() / 2);
		final CouplingPose pose = new CouplingPose(car.position, car.yaw, car.pitch, face, adjacent.position, adjacent.yaw, adjacent.pitch, otherFace);
		return getStoredMatrixTransformations(useOffset, new PositionAndRotation(pose.origin, pose.yaw, pose.pitch), 0);
	}

	/**
	 * Gets the {@link StoredMatrixTransformations} after any offsets are applied.
	 *
	 * @param useOffset                    {@code true} if the vehicle is not being ridden in
	 * @param renderingPositionAndRotation the {@link PositionAndRotation} of the current object to be rendered
	 * @param oscillationAmount            any oscillation to be applied
	 * @return the adjusted {@link StoredMatrixTransformations} object
	 */
	public static StoredMatrixTransformations getStoredMatrixTransformations(boolean useOffset, PositionAndRotation renderingPositionAndRotation, double oscillationAmount) {
		final StoredMatrixTransformations storedMatrixTransformations;

		if (useOffset) {
			storedMatrixTransformations = new StoredMatrixTransformations(renderingPositionAndRotation.position.x, renderingPositionAndRotation.position.y, renderingPositionAndRotation.position.z);
		} else {
			storedMatrixTransformations = new StoredMatrixTransformations();
			storedMatrixTransformations.add(graphicsHolder -> graphicsHolder.translate(renderingPositionAndRotation.position.x, renderingPositionAndRotation.position.y, renderingPositionAndRotation.position.z));
		}

		storedMatrixTransformations.add(graphicsHolder -> {
			graphicsHolder.rotateYRadians((float) (renderingPositionAndRotation.yaw + Math.PI));
			graphicsHolder.rotateXRadians((float) (renderingPositionAndRotation.pitch + Math.PI));
			graphicsHolder.rotateZDegrees((float) oscillationAmount);
		});

		return storedMatrixTransformations;
	}

	/**
	 * Renders a player riding the vehicle.
	 *
	 * @param entity                       the entity to be rendered
	 * @param ridingCar                    the car the entity is riding in (don't interpolate if the riding car number has changed) or -1 to disable interpolation altogether
	 * @param minZ                         the min Z value of the car, used for when the entity just came from a gangway
	 * @param maxZ                         the max Z value of the car, used for when the entity just came from a gangway
	 * @param playerOffsetVector           the player offset from the centre of the player's riding car
	 * @param offsetVector                 if riding, the riding position relative to the centre of the riding car
	 * @param offsetRotation               if riding, the riding rotation relative to the angle of the riding car
	 * @param playerCarPositionAndRotation the {@link PositionAndRotation} of the car being ridden by the entity being rendered
	 * @param ridingCarPositionAndRotation the {@link PositionAndRotation} of the car being ridden in
	 * @param cameraShakeOffset            additional camera shake
	 */
	public static void renderPlayer(Entity entity, int ridingCar, double minZ, double maxZ, Vector3d playerOffsetVector, @Nullable Vector3d offsetVector, @Nullable Double offsetRotation, PositionAndRotation playerCarPositionAndRotation, @Nullable PositionAndRotation ridingCarPositionAndRotation, Vector3d cameraShakeOffset) {
		renderPlayer(entity, ridingCar, minZ, maxZ, playerOffsetVector, offsetVector, offsetRotation, playerCarPositionAndRotation, ridingCarPositionAndRotation, cameraShakeOffset, null);
	}

	private static void renderPlayer(Entity entity, int ridingCar, double minZ, double maxZ, Vector3d playerOffsetVector, @Nullable Vector3d offsetVector, @Nullable Double offsetRotation, PositionAndRotation playerCarPositionAndRotation, @Nullable PositionAndRotation ridingCarPositionAndRotation, Vector3d cameraShakeOffset, @Nullable DriverSeat seat) {
		Vector interpolatedPosition = null;

		for (final RidingPlayerInterpolation ridingPlayerInterpolation : RIDING_PLAYER_INTERPOLATIONS) {
			if (ridingPlayerInterpolation.uuid.equals(entity.getUuid())) {
				// Interpolate movement
				if (ridingCar >= 0 && ridingPlayerInterpolation.ridingCar == ridingCar) {
					ridingPlayerInterpolation.interpolationX.setValue(playerOffsetVector.getXMapped(), ridingPlayerInterpolation.previousX != playerOffsetVector.getXMapped());
					ridingPlayerInterpolation.interpolationY.setValue(playerOffsetVector.getYMapped(), ridingPlayerInterpolation.previousY != playerOffsetVector.getYMapped());
					ridingPlayerInterpolation.interpolationZ.setValue(playerOffsetVector.getZMapped(), ridingPlayerInterpolation.previousZ != playerOffsetVector.getZMapped());
				} else {
					ridingPlayerInterpolation.interpolationX.setValueDirect(playerOffsetVector.getXMapped());
					ridingPlayerInterpolation.interpolationY.setValueDirect(playerOffsetVector.getYMapped());
					if (ridingCar >= 0) {
						// Entity came from a gangway
						ridingPlayerInterpolation.interpolationZ.setValueDirect(ridingCar > ridingPlayerInterpolation.ridingCar ? minZ : maxZ);
						ridingPlayerInterpolation.interpolationZ.setValue(playerOffsetVector.getZMapped(), true);
					} else {
						ridingPlayerInterpolation.interpolationZ.setValueDirect(playerOffsetVector.getZMapped());
					}
				}
				ridingPlayerInterpolation.ridingCar = ridingCar;
				ridingPlayerInterpolation.previousX = playerOffsetVector.getXMapped();
				ridingPlayerInterpolation.previousY = playerOffsetVector.getYMapped();
				ridingPlayerInterpolation.previousZ = playerOffsetVector.getZMapped();
				interpolatedPosition = new Vector(ridingPlayerInterpolation.interpolationX.getValue(), ridingPlayerInterpolation.interpolationY.getValue(), ridingPlayerInterpolation.interpolationZ.getValue());
				break;
			}
		}

		if (interpolatedPosition == null) {
			// If the player is not found in RIDING_PLAYER_INTERPOLATIONS
			interpolatedPosition = new Vector(playerOffsetVector.getXMapped(), playerOffsetVector.getYMapped(), playerOffsetVector.getZMapped());
			final RidingPlayerInterpolation ridingPlayerInterpolation = new RidingPlayerInterpolation(entity.getUuid());
			RIDING_PLAYER_INTERPOLATIONS.add(ridingPlayerInterpolation);
			ridingPlayerInterpolation.interpolationX.setValueDirect(playerOffsetVector.getXMapped());
			ridingPlayerInterpolation.interpolationY.setValueDirect(playerOffsetVector.getYMapped());
			ridingPlayerInterpolation.interpolationZ.setValueDirect(playerOffsetVector.getZMapped());
			ridingPlayerInterpolation.ridingCar = ridingCar;
			ridingPlayerInterpolation.previousX = playerOffsetVector.getXMapped();
			ridingPlayerInterpolation.previousY = playerOffsetVector.getYMapped();
			ridingPlayerInterpolation.previousZ = playerOffsetVector.getZMapped();
		}

		// Transform position
		final PositionAndRotation playerRenderingPositionAndRotation = getRenderPositionAndRotation(
				offsetVector, offsetRotation,
				ridingCarPositionAndRotation,
				new PositionAndRotation(playerCarPositionAndRotation.position.add(interpolatedPosition.rotateX(playerCarPositionAndRotation.pitch).rotateY(playerCarPositionAndRotation.yaw)), 0, 0),
				cameraShakeOffset
		);
		final StoredMatrixTransformations storedMatrixTransformations = getStoredMatrixTransformations(offsetVector == null, playerRenderingPositionAndRotation, 0);

		// Render player
		MainRenderer.scheduleRender(QueuedRenderLayer.INTERIOR, (graphicsHolder, offset) -> {
			storedMatrixTransformations.transform(graphicsHolder, offset);
			graphicsHolder.rotateXDegrees(180);
			graphicsHolder.rotateYDegrees(180);
			if (seat == null) {
				graphicsHolder.renderEntity(entity, 0, 1000, 0, 0, 0, GraphicsHolder.getDefaultLight());
			} else {
				// Keep the legs facing the desk while the head follows the player's view.
				final PlayerEntity player = PlayerEntity.cast(entity);
				final float bodyYaw = player.getBodyYawMapped();
				final float previousYaw = player.getPrevBodyYawMapped();
				final float yaw = seat.yaw(playerCarPositionAndRotation.yaw);
				seatedPlayer = entity.data;
				try {
					player.setBodyYawMapped(yaw);
					player.setPrevBodyYawMapped(yaw);
					graphicsHolder.renderEntity(entity, 0, 1000, 0, 0, 0, GraphicsHolder.getDefaultLight());
				} finally {
					seatedPlayer = null;
					player.setBodyYawMapped(bodyYaw);
					player.setPrevBodyYawMapped(previousYaw);
				}
			}
			graphicsHolder.pop();
		});
	}

	private static void renderConnection(
			boolean shouldRender1, boolean shouldRender2, boolean canHaveLight, PreviousConnectionPositions previousConnectionPositions,
			@Nullable Identifier innerSideTexture,
			@Nullable Identifier innerTopTexture,
			@Nullable Identifier innerBottomTexture,
			@Nullable Identifier outerSideTexture,
			@Nullable Identifier outerTopTexture,
			@Nullable Identifier outerBottomTexture,
			PositionAndRotation positionAndRotation, boolean useOffset,
			double vehicleLength, double width, double height, double yOffset, double zOffset, double oscillationAmount, boolean isOnRoute
	) {
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld == null) {
			return;
		}

		final double halfLength = vehicleLength / 2;
		final double newOscillationAmount = -Math.toRadians(oscillationAmount);

		// A car can still supply the far end of the next connection even
		// when none of its own six faces have a texture.
		if (shouldRender1 && previousConnectionPositions.isValid() && (innerSideTexture != null || innerTopTexture != null || innerBottomTexture != null || outerSideTexture != null || outerTopTexture != null || outerBottomTexture != null)) {
			final Vector position1 = positionAndRotation.transformForwards(new Vector(-width / 2, yOffset + SMALL_OFFSET, zOffset - halfLength).rotateZ(newOscillationAmount));
			final Vector position2 = positionAndRotation.transformForwards(new Vector(-width / 2, height + yOffset + SMALL_OFFSET, zOffset - halfLength).rotateZ(newOscillationAmount));
			final Vector position3 = positionAndRotation.transformForwards(new Vector(width / 2, height + yOffset + SMALL_OFFSET, zOffset - halfLength).rotateZ(newOscillationAmount));
			final Vector position4 = positionAndRotation.transformForwards(new Vector(width / 2, yOffset + SMALL_OFFSET, zOffset - halfLength).rotateZ(newOscillationAmount));

			final Vector position5 = previousConnectionPositions.position1;
			final Vector position6 = previousConnectionPositions.position2;
			final Vector position7 = previousConnectionPositions.position3;
			final Vector position8 = previousConnectionPositions.position4;

			final BlockPos blockPosConnection = Init.newBlockPos(position1.x, position1.y + 1, position1.z);
			final int lightConnection = LightmapTextureManager.pack(clientWorld.getLightLevel(LightType.getBlockMapped(), blockPosConnection), clientWorld.getLightLevel(LightType.getSkyMapped(), blockPosConnection));
			final Vector3d fixedOffset = useOffset ? null : Vector3d.getZeroMapped();
			queueConnection(outerSideTexture, outerTopTexture, outerBottomTexture, fixedOffset, lightConnection,
					position1, position2, position3, position4, position5, position6, position7, position8);
			// The inner surface has the reverse winding, with the same UVs.
			queueConnection(innerSideTexture, innerTopTexture, innerBottomTexture, fixedOffset, canHaveLight && isOnRoute ? GraphicsHolder.getDefaultLight() : lightConnection,
					position8, position7, position6, position5, position4, position3, position2, position1);
		}

		if (shouldRender2) {
			previousConnectionPositions.position1 = positionAndRotation.transformForwards(new Vector(width / 2, yOffset + SMALL_OFFSET, -zOffset + halfLength).rotateZ(newOscillationAmount));
			previousConnectionPositions.position2 = positionAndRotation.transformForwards(new Vector(width / 2, height + yOffset + SMALL_OFFSET, -zOffset + halfLength).rotateZ(newOscillationAmount));
			previousConnectionPositions.position3 = positionAndRotation.transformForwards(new Vector(-width / 2, height + yOffset + SMALL_OFFSET, -zOffset + halfLength).rotateZ(newOscillationAmount));
			previousConnectionPositions.position4 = positionAndRotation.transformForwards(new Vector(-width / 2, yOffset + SMALL_OFFSET, -zOffset + halfLength).rotateZ(newOscillationAmount));
		} else {
			previousConnectionPositions.position1 = null;
			previousConnectionPositions.position2 = null;
			previousConnectionPositions.position3 = null;
			previousConnectionPositions.position4 = null;
		}
	}

	private static void queueConnection(
			@Nullable Identifier side, @Nullable Identifier top, @Nullable Identifier bottom, @Nullable Vector3d fixedOffset, int light,
			Vector p1, Vector p2, Vector p3, Vector p4, Vector p5, Vector p6, Vector p7, Vector p8
	) {
		if (side != null) {
			MainRenderer.scheduleRender(side, false, QueuedRenderLayer.EXTERIOR, (graphics, offset) -> {
				final Vector3d origin = fixedOffset == null ? offset : fixedOffset;
				drawTexture(graphics, p2, p7, p8, p1, origin, light);
				drawTexture(graphics, p6, p3, p4, p5, origin, light);
			});
		}
		if (top != null) {
			queueConnectionFace(top, fixedOffset, light, p3, p6, p7, p2);
		}
		if (bottom != null) {
			queueConnectionFace(bottom, fixedOffset, light, p1, p8, p5, p4);
		}
	}

	private static void queueConnectionFace(Identifier texture, @Nullable Vector3d fixedOffset, int light, Vector p1, Vector p2, Vector p3, Vector p4) {
		MainRenderer.scheduleRender(texture, false, QueuedRenderLayer.EXTERIOR, (graphics, offset) ->
				drawTexture(graphics, p1, p2, p3, p4, fixedOffset == null ? offset : fixedOffset, light));
	}

	private static void drawTexture(GraphicsHolder graphicsHolder, Vector position1, Vector position2, Vector position3, Vector position4, Vector3d offset, int light) {
		IDrawing.drawTexture(
				graphicsHolder,
				position1.x, position1.y, position1.z,
				position2.x, position2.y, position2.z,
				position3.x, position3.y, position3.z,
				position4.x, position4.y, position4.z,
				offset, 0, 0, 1, 1, Direction.UP, ARGB_WHITE, light
		);
	}

	private static <T> void iterateWithIndex(ObjectArrayList<T> list, IndexedConsumer<T> indexedConsumer) {
		for (int i = 0; i < list.size(); i++) {
			indexedConsumer.accept(i, list.get(i));
		}
	}

	private static double getPositionFromPercentage(double percentage, double min, double max) {
		return min + Math.max(0, max - min) * percentage;
	}

	public static class RidingPlayerInterpolation {

		private int ridingCar;
		private double previousX;
		private double previousY;
		private double previousZ;

		public final UUID uuid;
		private final Interpolation interpolationX;
		private final Interpolation interpolationY;
		private final Interpolation interpolationZ;

		public RidingPlayerInterpolation(UUID uuid) {
			this.uuid = uuid;
			interpolationX = new Interpolation(VehicleRidingMovement.SEND_UPDATE_FREQUENCY);
			interpolationY = new Interpolation(VehicleRidingMovement.SEND_UPDATE_FREQUENCY);
			interpolationZ = new Interpolation(VehicleRidingMovement.SEND_UPDATE_FREQUENCY);
		}
	}

	public static class PreviousConnectionPositions {

		private Vector position1;
		private Vector position2;
		private Vector position3;
		private Vector position4;

		private boolean isValid() {
			return position1 != null && position2 != null && position3 != null && position4 != null;
		}
	}

	private static class PreviousGangwayMovementPositions {

		private GangwayMovementPositions gangwayMovementPositions;
	}

	@FunctionalInterface
	private interface IndexedConsumer<T> {
		void accept(int index, T object);
	}
}
