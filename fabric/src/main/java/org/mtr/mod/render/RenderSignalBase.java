package org.mtr.mod.render;

import org.mtr.core.data.Position;
import org.mtr.core.data.TwoPositionsBase;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.BlockVictorianSignal;
import org.mtr.mod.block.BlockVictorianSignalExtension;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.block.IBlock;
import org.mtr.mod.block.SignalMount;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.IGui;

import javax.annotation.Nullable;
import java.util.Collections;

public abstract class RenderSignalBase<T extends BlockSignalBase.BlockEntityBase> extends BlockEntityRenderer<T> implements IBlock, IGui {

	protected final int aspects;
	private final float colorIndicatorHeight;

	public RenderSignalBase(Argument dispatcher, int colorIndicatorHeight, int aspects) {
		super(dispatcher);
		this.aspects = aspects;
		this.colorIndicatorHeight = colorIndicatorHeight / 16F + SMALL_OFFSET;
	}

	@Override
	public int getRenderDistance2() {
		return InitClient.getRenderDistanceInBlocks();
	}

	@Override
	public final void render(T entity, float tickDelta, GraphicsHolder graphicsHolder, int light, int overlay) {
		final World world = entity.getWorld2();
		if (world == null) {
			return;
		}

		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (clientPlayerEntity == null) {
			return;
		}

		final BlockPos pos = entity.getPos2();
		final BlockState state = world.getBlockState(pos);
		if (!(state.getBlock().data instanceof BlockSignalBase)) {
			return;
		}

		// The attachment and its foot can arrive in separate chunks. Keep
		// sampling redstone even when the housing and lamps are waiting.
		final boolean aligned = BlockSignalBase.isAligned(state);
		final boolean visible = !aligned || !SignalMount.waitingForGantry(world, entity);
		if (visible && entity instanceof BlockVictorianSignal.BlockEntity) {
			RenderSignalMount.draw((BlockVictorianSignal.BlockEntity) entity, world, light);
		}

		final float angle = entity.angle(world);
		if (visible && aligned) {
			drawHousing(graphicsHolder, world, pos, state, BlockSignalBase.getAngle(state) - angle, light, overlay);
		}
		final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations(0.5 + pos.getX(), pos.getY() + getRenderYOffset(state), 0.5 + pos.getZ());
		int redstoneLevel = 0;
		final ObjectArrayList<String> railIds1 = new ObjectArrayList<>();
		final ObjectArrayList<String> railIds2 = new ObjectArrayList<>();

		final BlockPos[] nodes = entity.getRenderNodes(world, angle);
		for (int i = 0; i < nodes.length; i++) {
			final float newAngle = angle + i * 180;
			final AspectState aspectState = nodes[i] == null ? null : getAspectAtNode(nodes[i], newAngle + 90);
			final boolean isBackSide = i == 1;
			// An opted-in light can still show Stop without a track. Never drive redstone from that indication.
			if (aspectState == null && (!visible || !(entity instanceof ConfigurableSignalEntity) || !((ConfigurableSignalEntity) entity).isWaitingForPath(isBackSide))) continue;
			final StoredMatrixTransformations storedMatrixTransformationsNew = storedMatrixTransformations.copy();
			storedMatrixTransformationsNew.add(graphicsHolderNew -> graphicsHolderNew.rotateYDegrees(-newAngle));

			if (aspectState == null) {
				render(storedMatrixTransformationsNew, entity, tickDelta, 1, isBackSide);
			} else {
				final IntAVLTreeSet filterColors = entity.getSignalColors(isBackSide);

				if (visible && RenderRails.isHoldingRailRelated(clientPlayerEntity)) {
					final float xStart = -0.015625F * aspectState.detectedColors.size();
					for (int j = 0; j < aspectState.detectedColors.size(); j++) {
						final int signalColor = aspectState.detectedColors.getInt(j);
						final boolean occupied = aspectState.occupiedColors.contains(signalColor);
						final float x = xStart + j * 0.03125F;
						final float width = 0.03125F / (filterColors.isEmpty() || filterColors.contains(signalColor) ? 1 : 8);
						MainRenderer.scheduleRender(new Identifier(Init.MOD_ID, "textures/block/white.png"), false, occupied ? QueuedRenderLayer.EXTERIOR : QueuedRenderLayer.LIGHT, (graphicsHolderNew, offset) -> {
							storedMatrixTransformationsNew.transform(graphicsHolderNew, offset);
							IDrawing.drawTexture(
									graphicsHolderNew,
									x, colorIndicatorHeight, -0.15625F,
									x + 0.03125F, colorIndicatorHeight, -0.15625F,
									x + 0.03125F, colorIndicatorHeight, -0.15625F - width,
									x, colorIndicatorHeight, -0.15625F - width,
									0, 0, 1, 1,
									Direction.UP, occupied ? MainRenderer.getFlashingColor(signalColor, 1) : signalColor | ARGB_BLACK, GraphicsHolder.getDefaultLight()
							);
							graphicsHolderNew.pop();
						});
					}
				}

				// If filters are empty, render all signal states, including node states
				// If filters are not empty, only render the signal state of the selected colors, even if the colors don't exist
				final int occupiedAspect = entity.getActualAspect(aspectState.isOccupied(filterColors), isBackSide);
				if (visible) render(storedMatrixTransformationsNew, entity, tickDelta, occupiedAspect, isBackSide);

				final int redstoneAspect = entity.getRedstoneAspect(occupiedAspect, isBackSide);
				if (redstoneAspect > 0 && redstoneAspect < aspects) {
					redstoneLevel = Math.max(redstoneLevel, (4 - redstoneAspect) * 5);
				}

				(isBackSide ? railIds2 : railIds1).addAll(aspectState.railIds);
			}
		}

		entity.checkForRedstoneUpdate(redstoneLevel, railIds1, railIds2);
	}

	protected int getRenderYOffset(BlockState state) {
		return 0;
	}

	/** Rotate the complete assembly about the stem. The same baked variant
	 * supplies the lateral lamp offsets. Draw even when there is no node. */
	private static void drawHousing(GraphicsHolder graphics, World world, BlockPos pos, BlockState state, float correction, int light, int overlay) {
		final SignalModelRenderer models = (SignalModelRenderer) (Object) graphics;
		graphics.push();
		graphics.translate(0.5, 0, 0.5);
		graphics.rotateYDegrees(correction);
		graphics.translate(-0.5, 0, -0.5);
		models.mtr$drawSignal(BlockSignalBase.modelState(state), light, overlay);
		if (state.getBlock().data instanceof BlockVictorianSignal && BlockVictorianSignal.isExtended(state)) {
			final BlockVictorianSignal.Variant variant = ((BlockVictorianSignal) state.getBlock().data).variant;
			final int step = variant.extendsUp ? 1 : -1;
			for (int i = 1; i <= variant.extensionCount(); i++) {
				final BlockState part = world.getBlockState(pos.up(step * i));
				if (!BlockVictorianSignalExtension.matches(part, variant, i) || !BlockSignalBase.isAligned(part)) break;
				graphics.translate(0, step, 0);
				models.mtr$drawSignal(BlockSignalBase.modelState(part), light, overlay);
			}
		}
		graphics.pop();
	}

	protected abstract void render(StoredMatrixTransformations storedMatrixTransformations, T entity, float tickDelta, int occupiedAspect, boolean isBackSide);

	@Nullable
	public static AspectState getAspectState(BlockPos blockPos, float angle) {
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld == null) {
			return null;
		}

		final BlockPos startPos = getNodePos(new World(clientWorld.data), blockPos, Direction.fromRotation(angle));
		if (startPos == null) {
			return null;
		}

		return getAspectAtNode(startPos, angle);
	}

	/** A caller may supply the node itself or the signal that controls it. MAGIC's
	 * universal node support redirects the BlockNode test in this method. */
	@Nullable
	public static BlockPos getNodePos(World world, BlockPos pos, Direction facing) {
		if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return null;
		if (world.getBlockState(pos).getBlock().data instanceof BlockNode) return pos;
		return BlockSignalBase.getNodePos(world, pos, facing);
	}

	public static AspectState getAspectAtNode(BlockPos startPos, float angle) {
		final MinecraftClientData minecraftClientData = MinecraftClientData.getInstance();
		final IntArrayList detectedColors = new IntArrayList();
		final IntAVLTreeSet occupiedColors = new IntAVLTreeSet();
		final boolean[] blocked = {false};
		final ObjectArrayList<String> railIds = new ObjectArrayList<>();
		final Position startPosition = Init.blockPosToPosition(startPos);

		minecraftClientData.positionsToRail.getOrDefault(startPosition, new Object2ObjectOpenHashMap<>()).forEach((endPosition, rail) -> {
			final long bearing = Math.round(Math.toDegrees(Math.atan2(endPosition.getZ() - startPosition.getZ(), endPosition.getX() - startPosition.getX())));
			if (Math.abs(Utilities.circularDifference(bearing, Math.round(angle), 360)) < 90) {
				rail.getSignalColors().forEach(detectedColors::add);
				final String railId = rail.getHexId();
				minecraftClientData.railIdToCurrentlyBlockedSignalColors.getOrDefault(railId, new LongArrayList()).forEach(color -> occupiedColors.add((int) color));
				if (minecraftClientData.blockedRailIds.contains(TwoPositionsBase.getHexIdRaw(startPosition, endPosition))) {
					blocked[0] = true;
				}
				railIds.add(railId);
			}
		});

		Collections.sort(detectedColors);
		return new AspectState(detectedColors, occupiedColors, blocked[0], railIds);
	}

	public static class AspectState {

		public final IntArrayList detectedColors;
		private final IntAVLTreeSet occupiedColors;
		private final boolean nodeBlocked;
		private final ObjectArrayList<String> railIds;

		boolean isOccupied(IntAVLTreeSet filterColors) {
			return filterColors.isEmpty() && nodeBlocked || occupiedColors.intStream().anyMatch(color -> filterColors.isEmpty() || filterColors.contains(color));
		}

		private AspectState(IntArrayList detectedColors, IntAVLTreeSet occupiedColors, boolean nodeBlocked, ObjectArrayList<String> railIds) {
			this.detectedColors = detectedColors;
			this.occupiedColors = occupiedColors;
			this.nodeBlocked = nodeBlocked;
			this.railIds = railIds;
		}
	}
}
