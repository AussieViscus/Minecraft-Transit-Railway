package org.mtr.mod.render;

import org.mtr.core.tool.Utilities;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.Items;
import org.mtr.mod.block.BlockMetroScreen;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.mtr.mod.block.BlockVictorianPlatform;
import org.mtr.mod.block.PlatformHelper;
import org.mtr.mod.client.DoorwayChunk;
import org.mtr.mod.resource.VehicleResourceCache;

import java.util.function.IntFunction;

public class RenderVehicleHelper {

	public static final float HALF_PLAYER_WIDTH = 0.3F;
	private static final int CHECK_DOOR_RADIUS_XZ = 1;
	private static final int CHECK_DOOR_RADIUS_Y = 2;
	private static final double RIDE_STEP_THRESHOLD = 0.75;

	/**
	 * @return whether the doorway is close to platform blocks, unlocked platform screen doors, or unlocked automatic platform gates
	 */
	public static boolean canOpenDoors(Box doorway, PositionAndRotation positionAndRotation, double doorValue) {
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld == null) {
			return false;
		}

		final DoorwayCache.Bounds bounds = getBounds(doorway, positionAndRotation);
		boolean canOpenDoors = false;
		for (double checkX = bounds.minX; checkX <= bounds.maxX; checkX++) {
			for (double checkY = bounds.minY; checkY <= bounds.maxY; checkY++) {
				for (double checkZ = bounds.minZ; checkZ <= bounds.maxZ; checkZ++) {
					final BlockPos pos = Init.newBlockPos(checkX, checkY, checkZ);
					final byte type = classify(clientWorld, pos);
					if (type == DoorwayCache.METRO_SCREEN) return false;
					if (type == DoorwayCache.GATE) {
						updateGate(clientWorld, pos, doorValue);
					}
					canOpenDoors |= type != DoorwayCache.OTHER && type != DoorwayCache.VR_PAVING;
				}
			}
		}
		return canOpenDoors;
	}

	static void prepareDoorways(DoorwayCache cache, ClientWorld world, VehicleResourceCache resource, PositionAndRotation pose) {
		final DoorwayScan scan = new DoorwayScan(world, resource, pose);
		cache.prepare(resource.doorways, resource.doorways.size(), pose.position.x, pose.position.y, pose.position.z, pose.yaw, pose.pitch, scan, scan, scan);
	}

	// Share a single, short-lived context across all three lookups. The
	// persistent cache must never retain a world, chunk or player reference.
	static final class DoorwayScan implements IntFunction<DoorwayCache.Bounds>, DoorwayCache.ChunkRevision, DoorwayCache.BlockLookup {

		private final ClientWorld world;
		private final ClientChunkManager chunks;
		private final VehicleResourceCache resource;
		private final PositionAndRotation pose;

		private DoorwayScan(ClientWorld world, VehicleResourceCache resource, PositionAndRotation pose) {
			this.world = world;
			chunks = world.getChunkManager();
			this.resource = resource;
			this.pose = pose;
		}

		@Override
		public DoorwayCache.Bounds apply(int index) {
			return getBounds(resource.doorways.get(index), pose);
		}

		@Override
		public long get(int chunkX, int chunkZ) {
			final WorldChunk chunk = chunks.getWorldChunk(chunkX, chunkZ, false);
			return chunk == null ? 0 : ((DoorwayChunk) chunk.data).mtr$getDoorwayRevision();
		}

		@Override
		public byte get(int x, int y, int z) {
			return classify(world, new BlockPos(x, y, z));
		}
	}

	static void updateGate(ClientWorld world, BlockPos pos, double value) {
		final BlockEntity blockEntity = world.getBlockEntity(pos);
		if (blockEntity != null && blockEntity.data instanceof BlockPSDAPGDoorBase.BlockEntityBase) {
			((BlockPSDAPGDoorBase.BlockEntityBase) blockEntity.data).setDoorValue(value);
		}
	}

	/** The broad platform scan also sees the edge underneath a screen.
	 * Require the actual transformed doorway to line up with a moving
	 * pair, on the correct side of the track and at the correct sill height. */
	static boolean metroDoor(ClientWorld world, Box doorway, PositionAndRotation pose, double opening) {
		final Vector3d point = pose.transformForwards(new Vector3d(Math.copySign(1.625, doorway.getMinXMapped() + doorway.getMaxXMapped()),
				doorway.getMaxYMapped(), (doorway.getMinZMapped() + doorway.getMaxZMapped()) / 2));
		final BlockMetroScreen.DoorEntity entity = BlockMetroScreen.match(new World(world.data), pose.position.x, pose.position.z,
				point.getXMapped(), point.getYMapped(), point.getZMapped());
		if (entity == null) return false;
		entity.follow(opening);
		return true;
	}

	private static byte classify(ClientWorld world, BlockPos pos) {
		final BlockState state = world.getBlockState(pos);
		final Block block = state.getBlock();
		if (block.data instanceof BlockMetroScreen) return DoorwayCache.METRO_SCREEN;
		if (block.data instanceof BlockVictorianPlatform) {
			if (!BlockVictorianPlatform.upper(state)) return DoorwayCache.OTHER;
			return block.data instanceof BlockVictorianPlatform.Edge ? DoorwayCache.VR_EDGE : DoorwayCache.VR_PAVING;
		}
		if (block.data instanceof PlatformHelper) {
			return DoorwayCache.PLATFORM;
		}
		return block.data instanceof BlockPSDAPGDoorBase && state.get(new Property<>(BlockPSDAPGDoorBase.UNLOCKED.data)) ? DoorwayCache.GATE : DoorwayCache.OTHER;
	}

	/** Keep the source box for animation. The passenger's
	 * feet need to clear the raised coping before vanilla collision resumes. */
	static Box passage(Box door, int deckY, double railY) {
		if (deckY == Integer.MIN_VALUE) return door;
		final double deck = deckY - 1 + BlockVictorianPlatform.HEIGHT - railY;
		if (Math.abs(deck - door.getMaxYMapped()) > 0.15) return door;
		final double top = Math.max(door.getMaxYMapped(), deck + 0.001);
		return new Box(door.getMinXMapped() < 0 ? Math.min(-1.9375, door.getMinXMapped()) : door.getMinXMapped(),
				door.getMinYMapped(), door.getMinZMapped(),
				door.getMaxXMapped() > 0 ? Math.max(1.9375, door.getMaxXMapped()) : door.getMaxXMapped(),
				top, door.getMaxZMapped());
	}

	private static DoorwayCache.Bounds getBounds(Box doorway, PositionAndRotation positionAndRotation) {
		final Vector3d doorwayPosition1 = positionAndRotation.transformForwards(new Vector3d(doorway.getMinXMapped(), doorway.getMaxYMapped(), doorway.getMinZMapped()));
		final Vector3d doorwayPosition2 = positionAndRotation.transformForwards(new Vector3d(doorway.getMaxXMapped(), doorway.getMaxYMapped(), doorway.getMinZMapped()));
		final Vector3d doorwayPosition3 = positionAndRotation.transformForwards(new Vector3d(doorway.getMaxXMapped(), doorway.getMaxYMapped(), doorway.getMaxZMapped()));
		final Vector3d doorwayPosition4 = positionAndRotation.transformForwards(new Vector3d(doorway.getMinXMapped(), doorway.getMaxYMapped(), doorway.getMaxZMapped()));
		final double minX = Math.min(Math.min(doorwayPosition1.getXMapped(), doorwayPosition2.getXMapped()), Math.min(doorwayPosition3.getXMapped(), doorwayPosition4.getXMapped()));
		final double maxX = Math.max(Math.max(doorwayPosition1.getXMapped(), doorwayPosition2.getXMapped()), Math.max(doorwayPosition3.getXMapped(), doorwayPosition4.getXMapped()));
		final double minY = Math.min(Math.min(doorwayPosition1.getYMapped(), doorwayPosition2.getYMapped()), Math.min(doorwayPosition3.getYMapped(), doorwayPosition4.getYMapped()));
		final double maxY = Math.max(Math.max(doorwayPosition1.getYMapped(), doorwayPosition2.getYMapped()), Math.max(doorwayPosition3.getYMapped(), doorwayPosition4.getYMapped()));
		final double minZ = Math.min(Math.min(doorwayPosition1.getZMapped(), doorwayPosition2.getZMapped()), Math.min(doorwayPosition3.getZMapped(), doorwayPosition4.getZMapped()));
		final double maxZ = Math.max(Math.max(doorwayPosition1.getZMapped(), doorwayPosition2.getZMapped()), Math.max(doorwayPosition3.getZMapped(), doorwayPosition4.getZMapped()));
		return new DoorwayCache.Bounds(minX - CHECK_DOOR_RADIUS_XZ, maxX + CHECK_DOOR_RADIUS_XZ, minY - CHECK_DOOR_RADIUS_Y, maxY + CHECK_DOOR_RADIUS_Y, minZ - CHECK_DOOR_RADIUS_XZ, maxZ + CHECK_DOOR_RADIUS_XZ);
	}

	public static double getDoorBlockedAmount(Box doorway, double playerX, double playerY, double playerZ) {
		if (playerX > doorway.getMinXMapped() - HALF_PLAYER_WIDTH && playerX < doorway.getMaxXMapped() + HALF_PLAYER_WIDTH && Utilities.isBetween(playerY, doorway.getMinYMapped(), doorway.getMaxYMapped()) && playerZ > doorway.getMinZMapped() - HALF_PLAYER_WIDTH && playerZ < doorway.getMaxZMapped() + HALF_PLAYER_WIDTH) {
			final double halfWidth = (doorway.getMaxZMapped() - doorway.getMinZMapped()) / 2;
			final double distance = Math.min(playerZ - HALF_PLAYER_WIDTH - doorway.getMinZMapped(), doorway.getMaxZMapped() - HALF_PLAYER_WIDTH - playerZ);
			return Utilities.clamp((halfWidth - distance) / halfWidth, 0, 1);
		} else {
			return 0;
		}
	}

	public static void renderFloorOrDoorway(Box floorOrDoorway, int color, Vector3d playerPosition, PositionAndRotation positionAndRotation, boolean useOffset) {
		final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
		if (clientPlayerEntity != null && clientPlayerEntity.isHolding(Items.BRUSH.get())) {
			final Vector3d corner1 = positionAndRotation.transformForwards(new Vector3d(floorOrDoorway.getMinXMapped(), floorOrDoorway.getMaxYMapped(), floorOrDoorway.getMinZMapped()));
			final Vector3d corner2 = positionAndRotation.transformForwards(new Vector3d(floorOrDoorway.getMaxXMapped(), floorOrDoorway.getMaxYMapped(), floorOrDoorway.getMinZMapped()));
			final Vector3d corner3 = positionAndRotation.transformForwards(new Vector3d(floorOrDoorway.getMaxXMapped(), floorOrDoorway.getMaxYMapped(), floorOrDoorway.getMaxZMapped()));
			final Vector3d corner4 = positionAndRotation.transformForwards(new Vector3d(floorOrDoorway.getMinXMapped(), floorOrDoorway.getMaxYMapped(), floorOrDoorway.getMaxZMapped()));
			final int newColor = boxContains(floorOrDoorway,
					playerPosition.getXMapped() - HALF_PLAYER_WIDTH,
					playerPosition.getYMapped(),
					playerPosition.getZMapped() - HALF_PLAYER_WIDTH
			) || boxContains(floorOrDoorway,
					playerPosition.getXMapped() + HALF_PLAYER_WIDTH,
					playerPosition.getYMapped(),
					playerPosition.getZMapped() - HALF_PLAYER_WIDTH
			) || boxContains(floorOrDoorway,
					playerPosition.getXMapped() + HALF_PLAYER_WIDTH,
					playerPosition.getYMapped(),
					playerPosition.getZMapped() + HALF_PLAYER_WIDTH
			) || boxContains(floorOrDoorway,
					playerPosition.getXMapped() - HALF_PLAYER_WIDTH,
					playerPosition.getYMapped(),
					playerPosition.getZMapped() + HALF_PLAYER_WIDTH
			) ? 0xFF00FF00 : color;
			final Vector3d zeroVector = Vector3d.getZeroMapped();
			MainRenderer.scheduleRender(QueuedRenderLayer.LINES, (graphicsHolder, offset) -> {
				drawLine(graphicsHolder, corner1, corner2, useOffset ? offset : zeroVector, newColor);
				drawLine(graphicsHolder, corner2, corner3, useOffset ? offset : zeroVector, newColor);
				drawLine(graphicsHolder, corner3, corner4, useOffset ? offset : zeroVector, newColor);
				drawLine(graphicsHolder, corner4, corner1, useOffset ? offset : zeroVector, newColor);
			});
		}
	}

	public static boolean boxContains(Box box, double x, double y, double z) {
		return Utilities.isBetween(
				x,
				box.getMinXMapped(),
				box.getMaxXMapped()
		) && Utilities.isBetween(
				y,
				box.getMinYMapped(),
				box.getMaxYMapped(),
				RIDE_STEP_THRESHOLD
		) && Utilities.isBetween(
				z,
				box.getMinZMapped(),
				box.getMaxZMapped()
		);
	}

	private static void drawLine(GraphicsHolder graphicsHolder, Vector3d corner1, Vector3d corner2, Vector3d offset, int color) {
		graphicsHolder.drawLineInWorld(
				(float) (corner1.getXMapped() - offset.getXMapped()), (float) (corner1.getYMapped() - offset.getYMapped()), (float) (corner1.getZMapped() - offset.getZMapped()),
				(float) (corner2.getXMapped() - offset.getXMapped()), (float) (corner2.getYMapped() - offset.getYMapped()), (float) (corner2.getZMapped() - offset.getZMapped()),
				color
		);
	}
}
