package org.mtr.mod.render;

import com.logisticscraft.occlusionculling.OcclusionCullingInstance;
import com.logisticscraft.occlusionculling.util.Vec3d;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.Items;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockSignalLightBase;
import org.mtr.mod.block.BlockSignalSemaphoreBase;
import org.mtr.mod.block.PlatformHelper;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.MinecraftClientData.RailWrapper;
import org.mtr.mod.client.RailNodeChunk;
import org.mtr.mod.client.RailNodeIndex;
import org.mtr.mod.config.Config;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.RailType;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemBlockClickingBase;
import org.mtr.mod.item.ItemBrush;
import org.mtr.mod.item.ItemOverheadConnector;
import org.mtr.mod.item.ItemStructureTool;
import org.mtr.mod.item.ItemNodeModifierBase;
import org.mtr.mod.item.ItemRailModifier;
import org.mtr.mod.model.ModelSmallCube;
import org.mtr.mod.packet.PacketUpdateLastRailStyles;
import org.mtr.mod.resource.RailResource;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

public class RenderRails implements IGui {

	private static final Identifier IRON_BLOCK_TEXTURE = new Identifier("textures/block/iron_block.png");
	private static final Identifier METAL_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/metal.png");
	private static final Identifier RAIL_PREVIEW_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/rail_preview.png");
	private static final Identifier RAIL_TEXTURE = new Identifier("textures/block/rail.png");
	private static final Identifier WOOL_TEXTURE = new Identifier("textures/block/white_wool.png");
	private static final Identifier ONE_WAY_RAIL_ARROW_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/one_way_rail_arrow.png");
	private static final int INVALID_NODE_CHECK_RADIUS = 16;
	private static final ModelSmallCube MODEL_SMALL_CUBE = new ModelSmallCube(new Identifier(Init.MOD_ID, "textures/block/white.png"));
	private static RailRenderPass activePass;

	public static void render() {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		final ClientPlayerEntity clientPlayerEntity = minecraftClient.getPlayerMapped();

		if (clientWorld == null || clientPlayerEntity == null) {
			return;
		}

		final ObjectArrayList<Function<OcclusionCullingInstance, Runnable>> cullingTasks = new ObjectArrayList<>();
		final Camera renderCamera = minecraftClient.getGameRendererMapped().getCamera();
		final Vector3d cameraPosition = renderCamera.getPos();
		final Vec3d camera = new Vec3d(cameraPosition.getXMapped(), cameraPosition.getYMapped(), cameraPosition.getZMapped());
		final RailRenderGeometry.View view = new RailRenderGeometry.View(cameraPosition.getXMapped(), cameraPosition.getYMapped(), cameraPosition.getZMapped(), renderCamera.getYaw(), renderCamera.getPitch(), InitClient.getRenderDistanceInBlocks());
		final boolean holdingRailRelated = isHoldingRailRelated(clientPlayerEntity);
		SignalHighlight.render(clientWorld, view);

		// Finding visible rails
		final ObjectArrayList<RailWrapper> railsToRender = new ObjectArrayList<>();
		MinecraftClientData.getInstance().railWrapperList.values().forEach(railWrapper -> {
			cullingTasks.add(occlusionCullingInstance -> {
				final boolean shouldRender = occlusionCullingInstance.isAABBVisible(railWrapper.startVector, railWrapper.endVector, camera);
				return () -> railWrapper.shouldRender = shouldRender;
			});
			if (railWrapper.shouldRender) {
				railsToRender.add(railWrapper);
			}
		});

		// Ghost rails (when holding brush)
		final ObjectArraySet<Rail> hoverRails = new ObjectArraySet<>();
		if (clientPlayerEntity.isHolding(Items.BRUSH.get())) {
			final ObjectObjectImmutablePair<Rail, BlockPos> railAndBlockPos = MinecraftClientData.getInstance().getFacingRailAndBlockPos(false);
			if (railAndBlockPos != null) {
				final Rail rail = railAndBlockPos.left();
				final BlockPos blockPos = railAndBlockPos.right();
				if (clientPlayerEntity.isSneaking()) {
					if (PacketUpdateLastRailStyles.CLIENT_CACHE.canApplyStylesToRail(clientPlayerEntity.getUuid(), rail, false)) {
						final Rail newRail = PacketUpdateLastRailStyles.CLIENT_CACHE.getRailWithLastStyles(clientPlayerEntity.getUuid(), rail);
						hoverRails.add(newRail);
						railsToRender.remove(MinecraftClientData.getInstance().railWrapperList.get(rail.getHexId()));
						railsToRender.add(RailWrapper.preview(newRail));
						final DoubleDoubleImmutablePair railRadii = newRail.railMath.getHorizontalRadii();
						renderRailStats(blockPos, null, newRail.railMath.getLength(), railRadii.leftDouble(), railRadii.rightDouble());
					}
				} else {
					hoverRails.add(rail);
					final DoubleDoubleImmutablePair railRadii = rail.railMath.getHorizontalRadii();
					renderRailStats(blockPos, null, rail.railMath.getLength(), railRadii.leftDouble(), railRadii.rightDouble());
				}
			}
		}

		// Ghost rail (when building rail)
		final ItemStack itemStack = getStackInHand();
		final Item item = itemStack.getItem();
		if (item.data instanceof ItemRailModifier) {
			final HitResult hitResult = minecraftClient.getCrosshairTargetMapped();
			if (hitResult != null) {
				final Vector3d hitPos = hitResult.getPos();
				final BlockPos posStart = Init.newBlockPos(hitPos.getXMapped(), hitPos.getYMapped(), hitPos.getZMapped());
				final CompoundTag compoundTag = itemStack.getOrCreateTag();

				if (compoundTag.contains(ItemBlockClickingBase.TAG_POS)) {
					final BlockPos posEnd = BlockPos.fromLong(compoundTag.getLong(ItemBlockClickingBase.TAG_POS));
					final BlockState blockStateEnd = clientWorld.getBlockState(posEnd);

					if (blockStateEnd.getBlock().data instanceof BlockNode) {
						final BlockState blockStateStart = clientWorld.getBlockState(posStart);
						final float angleEnd = BlockNode.getAngle(blockStateEnd);
						final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(
								Init.blockPosToPosition(posStart), blockStateStart.getBlock().data instanceof BlockNode ? BlockNode.getAngle(blockStateStart) : blockStateEnd.getBlock().data instanceof BlockNode.BlockContinuousMovementNode ? angleEnd : EntityHelper.getYaw(new Entity(clientPlayerEntity.data)) + 90,
								Init.blockPosToPosition(posEnd), angleEnd
						);

						final Rail rail = ((ItemRailModifier) item.data).createRail(clientPlayerEntity.getUuid(), ItemNodeModifierBase.getTransportMode(compoundTag), blockStateStart, blockStateEnd, posStart, posEnd, angles.left(), angles.right());
						if (rail != null) {
							final Rail newRail = PacketUpdateLastRailStyles.CLIENT_CACHE.getRailWithLastStyles(clientPlayerEntity.getUuid(), rail);
							railsToRender.add(RailWrapper.preview(newRail));
							hoverRails.add(newRail);
							final double railLength = newRail.railMath.getLength();
							final DoubleDoubleImmutablePair railRadii = newRail.railMath.getHorizontalRadii();
							renderRailStats(posStart, posEnd, railLength, railRadii.leftDouble(), railRadii.rightDouble());
							renderRailStats(posEnd, posStart, railLength, railRadii.rightDouble(), railRadii.leftDouble());
						}
					}
				}
			}
		}

		// The render thread supplies the geometry for the original add-on injection points.
		final RailRenderPass previousPass = activePass;
		final RailRenderPass pass = new RailRenderPass(clientWorld, view);
		try {
			activePass = pass;
			for (final RailWrapper wrapper : railsToRender) {
				pass.geometry = wrapper.geometry;
				final Rail rail = wrapper.getRail();
				final RenderState renderState = holdingRailRelated ? hoverRails.contains(rail) ? RenderState.FLASHING : RenderState.COLORED : RenderState.NORMAL;
				renderRail(clientWorld, rail, renderState);
			}
		} finally {
			activePass = previousPass;
			pass.geometry = null;
			pass.modelTransform = null;
		}

		if (holdingRailRelated) {
			// Render nodes
			MinecraftClientData.getInstance().positionsToRail.keySet().forEach(position -> {
				final BlockPos blockPos = Init.positionToBlockPos(position);
				final BlockState state = clientWorld.getBlockState(blockPos);
				if (state.getBlock().data instanceof BlockNode) {
					renderNode(state, blockPos, GraphicsHolder.getDefaultLight());
				}
			});

			// Flash nodes that say they are connected but have no rail in the client graph.
			final BlockPos center = clientPlayerEntity.getBlockPos();
			final ClientChunkManager chunks = clientWorld.getChunkManager();
			final int flashingLight = MainRenderer.getFlashingLight();
			RailNodeIndex.forEachNearby(center.getX(), center.getY(), center.getZ(), INVALID_NODE_CHECK_RADIUS, (chunkX, chunkZ) -> {
				final WorldChunk chunk = chunks.getWorldChunk(chunkX, chunkZ, false);
				return chunk == null ? null : (RailNodeChunk) chunk.data;
			}, (x, y, z) -> {
				final BlockPos blockPos = new BlockPos(x, y, z);
				if (!MinecraftClientData.getInstance().positionsToRail.containsKey(Init.blockPosToPosition(blockPos))) {
					final BlockState state = clientWorld.getBlockState(blockPos);
					if (state.getBlock().data instanceof BlockNode && state.get(new Property<>(BlockNode.IS_CONNECTED.data))) {
						renderNode(state, blockPos, flashingLight);
					}
				}
			});
		}

		if (!OptimizedRenderer.renderingShadows()) {
			MainRenderer.WORKER_THREAD.scheduleMTRRails(occlusionCullingInstance -> {
				final ObjectArrayList<Runnable> tasks = new ObjectArrayList<>();
				cullingTasks.forEach(occlusionCullingInstanceRunnableFunction -> tasks.add(occlusionCullingInstanceRunnableFunction.apply(occlusionCullingInstance)));
				minecraftClient.execute(() -> tasks.forEach(Runnable::run));
			});
		}
	}

	private static void renderRail(ClientWorld clientWorld, Rail rail, RenderState renderState) {
		final RailRenderGeometry.View view = activePass.view;
		switch (rail.getTransportMode()) {
			case TRAIN:
				renderRailStandard(clientWorld, rail, renderState, 1);
				if (renderState.hasColor) {
					renderRailOneWayArrows(rail, 0.25F);
					renderSignalsStandard(clientWorld, rail);
				}
				break;
			case BOAT:
				renderRailStandard(clientWorld, rail, renderState, 0.5F);
				if (renderState.hasColor) {
					renderRailOneWayArrows(rail, 0.25F);
					renderSignalsStandard(clientWorld, rail);
				}
				break;
			case CABLE_CAR:
				if (rail.isPlatform() || rail.isSiding() || rail.getSpeedLimitKilometersPerHour(false) == RailType.CABLE_CAR_STATION.speedLimit || rail.getSpeedLimitKilometersPerHour(true) == RailType.CABLE_CAR_STATION.speedLimit) {
					renderRailStandard(clientWorld, rail, 0.25F + SMALL_OFFSET, renderState, 0.25F, METAL_TEXTURE, 0.25F, 0, 0.75F, 1);
				}
				if (renderState.hasColor && !rail.isPlatform() && !rail.isSiding()) {
					renderRailOneWayArrows(rail, 0.5F + SMALL_OFFSET);
				}
				final RailRenderGeometry.Samples cable = activePass.geometry.samples(0.5, 0, 0);
				MainRenderer.scheduleRender(QueuedRenderLayer.LINES, (graphicsHolder, offset) -> cable.forEachVisible(view, segment -> graphicsHolder.drawLineInWorld(
						(float) (segment.x1 - offset.getXMapped()),
						(float) (segment.y1 - offset.getYMapped() + 0.5),
						(float) (segment.z1 - offset.getZMapped()),
						(float) (segment.x3 - offset.getXMapped()),
						(float) (segment.y2 - offset.getYMapped() + 0.5),
						(float) (segment.z3 - offset.getZMapped()),
						renderState.hasColor ? RailType.getRailColor(rail) : ARGB_BLACK
				)));
				break;
			case AIRPLANE:
				renderRailStandard(clientWorld, rail, 0.0625F + SMALL_OFFSET, renderState, 0.25F, IRON_BLOCK_TEXTURE, 0.25F, 0, 0.75F, 1);
				if (renderState.hasColor) {
					renderRailOneWayArrows(rail, 0.25F);
					renderSignalsStandard(clientWorld, rail);
				}
				break;
		}
	}

	public static boolean isHoldingRailRelated(ClientPlayerEntity clientPlayerEntity) {
		return PlayerHelper.isHolding(new PlayerEntity(clientPlayerEntity.data),
				item -> item.data instanceof ItemNodeModifierBase || item.data instanceof ItemBrush || item.data instanceof ItemOverheadConnector || item.data instanceof ItemStructureTool ||
						Block.getBlockFromItem(item).data instanceof BlockSignalLightBase ||
						Block.getBlockFromItem(item).data instanceof BlockNode ||
						Block.getBlockFromItem(item).data instanceof BlockSignalSemaphoreBase ||
						Block.getBlockFromItem(item).data instanceof PlatformHelper
		);
	}

	private static void renderRailOneWayArrows(Rail rail, float yOffset) {
		final long speedLimit1 = rail.getSpeedLimitKilometersPerHour(false);
		final long speedLimit2 = rail.getSpeedLimitKilometersPerHour(true);

		// Render one-way rail arrows
		if (speedLimit1 == 0 || speedLimit2 == 0) {
			final List<RailRenderGeometry.Segment> visible = activePass.geometry.samples(1, -1, 1).visibleSegments(activePass.view);
			if (visible.isEmpty()) {
				return;
			}
			MainRenderer.scheduleRender(ONE_WAY_RAIL_ARROW_TEXTURE, false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> visible.forEach(segment -> {
				IDrawing.drawTexture(graphicsHolder, segment.x1, segment.y1 + yOffset + 0.125, segment.z1, segment.x2, segment.y1 + yOffset + 0.125 + SMALL_OFFSET, segment.z2, segment.x3, segment.y2 + yOffset + 0.125, segment.z3, segment.x4, segment.y2 + yOffset + 0.125 + SMALL_OFFSET, segment.z4, offset, 0, speedLimit1 == 0 ? 0.25F : 0.75F, 1, speedLimit1 == 0 ? 0.75F : 0.25F, Direction.UP, ARGB_WHITE, GraphicsHolder.getDefaultLight());
				IDrawing.drawTexture(graphicsHolder, segment.x2, segment.y1 + yOffset + 0.125 + SMALL_OFFSET, segment.z2, segment.x1, segment.y1 + yOffset + 0.125, segment.z1, segment.x4, segment.y2 + yOffset + 0.125 + SMALL_OFFSET, segment.z4, segment.x3, segment.y2 + yOffset + 0.125, segment.z3, offset, 0, speedLimit1 == 0 ? 0.25F : 0.75F, 1, speedLimit1 == 0 ? 0.75F : 0.25F, Direction.UP, ARGB_WHITE, GraphicsHolder.getDefaultLight());
			}));
		}
	}

	private static void renderRailStandard(ClientWorld clientWorld, Rail rail, RenderState renderState, float railWidth) {
		renderRailStandard(clientWorld, rail, 0.065625F, renderState, railWidth, renderState.hasColor ? RAIL_PREVIEW_TEXTURE : RAIL_TEXTURE, -1, -1, -1, -1);
	}

	private static void renderRailStandard(ClientWorld clientWorld, Rail rail, float yOffset, RenderState renderState, float railWidth, Identifier defaultTexture, float u1, float v1, float u2, float v2) {
		final RailRenderPass pass = activePass;
		// Render rail models
		final boolean[] renderType = {false, false}; // render default rail, rendered something
		for (final String style : rail.getStyles()) {
			final String newStyle;
			if (OptimizedRenderer.hasOptimizedRendering() && Config.getClient().getDefaultRail3D() && rail.getTransportMode() == TransportMode.TRAIN) {
				newStyle = style.equals(CustomResourceLoader.DEFAULT_RAIL_ID) ? rail.isSiding() ? CustomResourceLoader.DEFAULT_RAIL_3D_SIDING_ID : CustomResourceLoader.DEFAULT_RAIL_3D_ID : style;
			} else {
				newStyle = style;
			}

			if (newStyle.equals(CustomResourceLoader.DEFAULT_RAIL_ID)) {
				renderType[0] = true;
			} else {
				final boolean flip = newStyle.endsWith("_2");
				CustomResourceLoader.getRailById(RailResource.getIdWithoutDirection(newStyle), railResource -> {
					final RailRenderGeometry.Samples samples = pass.geometry.samples(railResource.getRepeatInterval(), 0, 0);
					railResource.batchPlacements(() -> samples.forEachVisibleModel(pass.view, railResource.getModelYOffset(), flip, (segment, transform) -> {
						pass.modelTransform = transform;
						lambda$renderRailStandard$16(clientWorld, railResource, flip, renderType, segment.lightPosition(),
								segment.x1, segment.z1, segment.x2, segment.z2, segment.x3, segment.z3, segment.x4, segment.z4, segment.y1, segment.y2);
					}));
				});
			}
		}

		// Render default rail or coloured rail
		if (renderType[0] || renderState.hasColor) {
			final int color = renderState.hasColor ? renderState == RenderState.FLASHING ? MainRenderer.getFlashingColor(RailType.getRailColor(rail), 1) : RailType.getRailColor(rail) : ARGB_WHITE;

			final Identifier texture = renderType[1] && !renderType[0] ? IRON_BLOCK_TEXTURE : defaultTexture;
			final List<RailRenderGeometry.Segment> visible = pass.geometry.samples(0.5, -railWidth, railWidth).visibleSegments(pass.view);
			if (visible.isEmpty()) {
				return;
			}
			MainRenderer.scheduleRender(texture, false, QueuedRenderLayer.EXTERIOR, (graphicsHolder, offset) -> visible.forEach(segment -> {
				final float textureOffset = (((int) (segment.x1 + segment.z1)) % 4) * 0.25F;
				final int light = renderState.hasColor ? GraphicsHolder.getDefaultLight() : pass.getLight(segment.lightPosition());
				IDrawing.drawTexture(graphicsHolder, segment.x1, segment.y1 + yOffset, segment.z1, segment.x2, segment.y1 + yOffset + SMALL_OFFSET, segment.z2, segment.x3, segment.y2 + yOffset, segment.z3, segment.x4, segment.y2 + yOffset + SMALL_OFFSET, segment.z4, offset, u1 < 0 ? 0 : u1, v1 < 0 ? 0.1875F + textureOffset : v1, u2 < 0 ? 1 : u2, v2 < 0 ? 0.3125F + textureOffset : v2, Direction.UP, color, light);
				IDrawing.drawTexture(graphicsHolder, segment.x2, segment.y1 + yOffset + SMALL_OFFSET, segment.z2, segment.x1, segment.y1 + yOffset, segment.z1, segment.x4, segment.y2 + yOffset + SMALL_OFFSET, segment.z4, segment.x3, segment.y2 + yOffset, segment.z3, offset, u1 < 0 ? 0 : u1, v1 < 0 ? 0.1875F + textureOffset : v1, u2 < 0 ? 1 : u2, v2 < 0 ? 0.3125F + textureOffset : v2, Direction.UP, color, light);
			}));
		}
	}

	// Rail-banking add-ons redirect this model submission and use the original segment coordinates.
	// Keep the historical compiler-generated name and descriptor stable across compiler versions.
	private static void lambda$renderRailStandard$16(ClientWorld clientWorld, RailResource railResource, boolean flip, boolean[] renderType, BlockPos blockPos, double x1, double z1, double x2, double z2, double x3, double z3, double x4, double z4, double y1, double y2) {
		railResource.render(activePass.modelTransform, activePass.getLight(blockPos));
		renderType[1] = true;
	}

	private static void renderSignalsStandard(ClientWorld clientWorld, Rail rail) {
		final RailRenderPass pass = activePass;
		final IntArrayList colors = new IntArrayList(rail.getSignalColors());
		Collections.sort(colors);
		final float width = 1F / 16;
		final LongArrayList preBlockedSignalColors = MinecraftClientData.getInstance().railIdToPreBlockedSignalColors.getOrDefault(rail.getHexId(), new LongArrayList());
		final LongArrayList currentlyBlockedSignalColors = MinecraftClientData.getInstance().railIdToCurrentlyBlockedSignalColors.getOrDefault(rail.getHexId(), new LongArrayList());

		for (int i = 0; i < colors.size(); i++) {
			final int rawColor = colors.getInt(i);
			final boolean preBlocked = preBlockedSignalColors.contains(rawColor);
			final boolean currentlyBlocked = currentlyBlockedSignalColors.contains(rawColor);
			final boolean shouldFlash = preBlocked || currentlyBlocked;
			final int color = shouldFlash ? MainRenderer.getFlashingColor(rawColor, currentlyBlocked ? 1 : 4) : ARGB_BLACK | rawColor;
			final float u1 = width * i + 1 - width * colors.size() / 2;
			final float u2 = u1 + width;

			final List<RailRenderGeometry.Segment> visible = pass.geometry.samples(1, u1 - 1, u2 - 1).visibleSegments(pass.view);
			if (visible.isEmpty()) {
				continue;
			}
			MainRenderer.scheduleRender(WOOL_TEXTURE, false, shouldFlash ? QueuedRenderLayer.EXTERIOR : QueuedRenderLayer.LIGHT, (graphicsHolder, offset) -> visible.forEach(segment -> {
				final int light = shouldFlash ? GraphicsHolder.getDefaultLight() : pass.getLight(segment.lightPosition());
				IDrawing.drawTexture(graphicsHolder, segment.x1, segment.y1 + 0.125, segment.z1, segment.x2, segment.y1 + 0.125 + SMALL_OFFSET, segment.z2, segment.x3, segment.y2 + 0.125, segment.z3, segment.x4, segment.y2 + 0.125 + SMALL_OFFSET, segment.z4, offset, u1, 0, u2, 1, Direction.UP, color, light);
				IDrawing.drawTexture(graphicsHolder, segment.x4, segment.y2 + 0.125 + SMALL_OFFSET, segment.z4, segment.x3, segment.y2 + 0.125, segment.z3, segment.x2, segment.y1 + 0.125 + SMALL_OFFSET, segment.z2, segment.x1, segment.y1 + 0.125, segment.z1, offset, u1, 0, u2, 1, Direction.UP, color, light);
			}));
		}
	}

	private static final class RailRenderPass {

		private final ClientWorld world;
		private final RailRenderGeometry.View view;
		private RailRenderGeometry geometry;
		private StoredMatrixTransformations modelTransform;
		private BlockPos previous;
		private int light;

		private RailRenderPass(ClientWorld world, RailRenderGeometry.View view) {
			this.world = world;
			this.view = view;
		}

		private int getLight(BlockPos position) {
			if (previous == null || !position.data.equals(previous.data)) {
				light = LightmapTextureManager.pack(world.getLightLevel(LightType.getBlockMapped(), position), world.getLightLevel(LightType.getSkyMapped(), position));
				previous = position;
			}
			return light;
		}
	}

	private static void renderNode(BlockState blockState, BlockPos blockPos, int light) {
		final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations(blockPos.getX() + 0.5, blockPos.getY(), blockPos.getZ() + 0.5);
		storedMatrixTransformations.add(graphicsHolder -> {
			graphicsHolder.rotateYDegrees((blockState.get(new Property<>(BlockNode.FACING.data)) ? -90 : 0) + (blockState.get(new Property<>(BlockNode.IS_45.data)) ? -45 : 0) + (blockState.get(new Property<>(BlockNode.IS_22_5.data)) ? -22.5F : 0));
			graphicsHolder.scale(4, 0.5F, 0.5F);
			graphicsHolder.translate(-0.5, 0, -0.5);
		});
		MODEL_SMALL_CUBE.render(storedMatrixTransformations, light);
	}

	private static void renderRailStats(BlockPos renderPos, @Nullable BlockPos otherPos, double railLength, double closerRadius, double otherRadius) {
		if (railLength > 0) {
			final String textXYZOffsetLabel = otherPos == null ? null : TranslationProvider.GUI_MTR_RAIL_XYZ_OFFSET.getString();
			final String textXYZOffset = otherPos == null ? null : String.format("(%s, %s, %s)", renderPos.getX() - otherPos.getX(), renderPos.getY() - otherPos.getY(), renderPos.getZ() - otherPos.getZ());

			final String textXZRadiusLabel;
			final String textXZRadius;
			final double roundedCloserRadius = Utilities.round(closerRadius, 3);
			final double roundedOtherRadius = Utilities.round(otherRadius, 3);
			if (roundedCloserRadius == 0 || roundedOtherRadius == 0 || roundedCloserRadius == roundedOtherRadius) {
				if (roundedCloserRadius == 0 && roundedOtherRadius == 0) {
					textXZRadiusLabel = null;
					textXZRadius = null;
				} else {
					textXZRadiusLabel = TranslationProvider.GUI_MTR_RAIL_XZ_RADIUS.getString();
					textXZRadius = String.valueOf(roundedCloserRadius == 0 ? roundedOtherRadius : roundedCloserRadius);
				}
			} else {
				textXZRadiusLabel = TranslationProvider.GUI_MTR_RAIL_XZ_RADII.getString();
				textXZRadius = String.format("%s, %s", roundedCloserRadius, roundedOtherRadius);
			}

			final String textLengthLabel = TranslationProvider.GUI_MTR_RAIL_XZ_LENGTH.getString();
			final String textLength = String.valueOf(Utilities.round(railLength, 3));

			final double textOffset = otherPos == null ? 0.5 : 1;

			MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> {
				graphicsHolder.push();
				graphicsHolder.translate(renderPos.getX() - offset.getXMapped() + 0.5, renderPos.getY() - offset.getYMapped() + textOffset, renderPos.getZ() - offset.getZMapped() + 0.5);
				InitClient.transformToFacePlayer(graphicsHolder, renderPos.getX() + 0.5, renderPos.getY() + textOffset, renderPos.getZ() + 0.5);
				graphicsHolder.rotateZDegrees(180);
				graphicsHolder.scale(1 / 32F, 1 / 32F, -1 / 32F);
				int line = 0;
				if (otherPos != null) {
					line = renderRailStat(graphicsHolder, textXYZOffsetLabel, textXYZOffset, line);
				}
				if (textXZRadius != null) {
					line = renderRailStat(graphicsHolder, textXZRadiusLabel, textXZRadius, line);
				}
				renderRailStat(graphicsHolder, textLengthLabel, textLength, line);
				graphicsHolder.pop();
			});
		}
	}

	private static int renderRailStat(GraphicsHolder graphicsHolder, String title, String data, int line) {
		int newLine = line - 9;
		graphicsHolder.drawText(data, -GraphicsHolder.getTextWidth(data) / 2, newLine, ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
		graphicsHolder.push();
		graphicsHolder.scale(0.5F, 0.5F, 0.5F);
		newLine -= 5;
		graphicsHolder.drawText(title, -GraphicsHolder.getTextWidth(title) / 2, newLine * 2, ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
		graphicsHolder.pop();
		return newLine - 1;
	}

	private static ItemStack getStackInHand() {
		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (clientPlayerEntity != null) {
			try {
				return clientPlayerEntity.getStackInHand(clientPlayerEntity.getActiveHand());
			} catch (Exception ignored) {
			}
		}
		return ItemStack.getEmptyMapped();
	}

	private enum RenderState {
		NORMAL(false), COLORED(true), FLASHING(true);

		private final boolean hasColor;

		RenderState(boolean hasColor) {
			this.hasColor = hasColor;
		}
	}

}
