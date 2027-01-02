package org.mtr.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockMetroPid;
import org.mtr.mod.block.IBlock;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MetroPidCache;
import org.mtr.mod.client.MetroPidTexture;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.MetroPid;

import java.util.*;

public final class RenderMetroPid extends BlockEntityRenderer<BlockMetroPid.Entity> {
	private static final float WIDTH = MetroPid.SCREEN_WIDTH / 16F;
	private final Map<BlockMetroPid.Entity, Display> displays = new WeakHashMap<>();

	public RenderMetroPid(Argument dispatcher) {
		super(dispatcher);
	}

	@Override
	public int getRenderDistance2() {
		return 2 * super.getRenderDistance2();
	}

	@Override
	public void render(BlockMetroPid.Entity entity, float tickDelta, GraphicsHolder graphics, int light, int overlay) {
		if (entity.getWorld2() == null) return;
		final Display state = displays.computeIfAbsent(entity, key -> new Display());
		final BlockPos pos = entity.getPos2();
		final double centreY = pos.getY() + (entity.variant.style.screenCentre - BlockMetroPid.ceilingDrop(entity.getCachedState2(), entity.variant.style.compact)) / 16;
		final long now = MetroPidCache.now();
		final long tick = InitClient.getGameMillis();
		if (state.ids == null || tick >= state.nextSearch) {
			state.ids = resolve(entity.platforms(), pos);
			state.nextSearch = tick + 1500;
			state.nextSample = tick;
		}
		if (state.requested == null || tick >= state.nextSample) {
			final boolean station = entity.variant.style == MetroPid.Style.STATION;
			final List<MetroPid.Service> rows = MetroPidCache.request(state.ids, station);
			state.requested = new MetroPidTexture.Page(entity.variant.style, rows, now, projectedWidth(pos, centreY), station ? MetroPidCache.names(state.ids) : new String[0]);
			state.nextSample = tick + 100;
		}
		// Retain the last painted page while the worker prepares a new one.
		final DynamicTextureCache.DynamicResource texture = DynamicTextureCache.instance.getMetroPid(state.requested);
		final DynamicTextureCache.DynamicResource clock = DynamicTextureCache.instance.getMetroPidClock(state.requested);
		if (clock.width == MetroPidTexture.WIDTH - state.requested.clockX) state.clock = clock;
		else if (state.clock == null) return;
		if (texture.width == state.requested.textureWidth) {
			state.ready = state.requested;
			state.image = texture;
		} else if (state.ready == null) return;
		final Direction facing = IBlock.getStatePropertySafe(entity.getCachedState2(), DirectionHelper.FACING);
		final float height = entity.variant.style.screenHeight / 16;
		// The textured quad faces local -Z. Position it just outside the glass
		// and keep the same winding and reading direction on the reverse side.
		final float z = (entity.variant.doubleSided || BlockMetroPid.suspended(entity.getCachedState2()) ? -3F : 2F) / 16 - 0.002F;
		final MetroPidTexture.Page page = state.ready;
		final float clockU = (float) page.clockX / MetroPidTexture.WIDTH;
		final float clockV = (float) page.clockY / page.height;
		for (int face = 0; face < (entity.variant.doubleSided ? 2 : 1); face++) {
			final Direction side = face == 0 ? facing : facing.getOpposite();
			final StoredMatrixTransformations transform = new StoredMatrixTransformations(pos.getX() + 0.5, centreY, pos.getZ() + 0.5);
			transform.add(g -> {
				g.rotateYDegrees(-side.asRotation());
				g.rotateXDegrees(180);
				g.translate(-WIDTH / 2, -height / 2, z);
			});
			MainRenderer.scheduleRender(state.image.identifier, false, QueuedRenderLayer.LIGHT, (g, offset) -> {
				transform.transform(g, offset);
				draw(g, side, page, now, height, clockU, clockV);
				g.pop();
			});
			MainRenderer.scheduleRender(state.clock.identifier, false, QueuedRenderLayer.LIGHT, (g, offset) -> {
				transform.transform(g, offset);
				IDrawing.drawTexture(g, clockU * WIDTH, clockV * height, (1 - clockU) * WIDTH, (1 - clockV) * height, side, GraphicsHolder.getDefaultLight());
				g.pop();
			});
		}
	}

	private static double projectedWidth(BlockPos pos, double centreY) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final Vector3d camera = client.getGameRendererMapped().getCamera().getPos();
		final double x = camera.getXMapped() - pos.getX() - 0.5;
		final double y = camera.getYMapped() - centreY;
		final double z = camera.getZMapped() - pos.getZ() - 0.5;
		final double scale = client.getWindow().getFramebufferHeight() * Math.abs(RenderSystem.getProjectionMatrix().m11());
		return WIDTH * scale / (2 * Math.max(0.1, Math.sqrt(x * x + y * y + z * z)));
	}

	private static void draw(GraphicsHolder g, Direction side, MetroPidTexture.Page page, long now, float height, float clockU, float clockV) {
		final int light = GraphicsHolder.getDefaultLight();
		final float v = (float) page.barHeight / page.height;
		// Leave the clock rectangle clear so both textures sit on the same glass plane.
		IDrawing.drawTexture(g, 0, v * height, WIDTH, (clockV - v) * height, 0, v, 1, clockV, side, -1, light);
		IDrawing.drawTexture(g, 0, clockV * height, clockU * WIDTH, (1 - clockV) * height, 0, clockV, clockU, 1, side, -1, light);
		if (page.barHeight == 0) return;
		final float u = (float) page.mainWidth / MetroPidTexture.WIDTH;
		final float filled = u * Math.max(0, Math.min(1, 1F - (page.closingUntil - now) / (float) Vehicle.DOOR_MOVE_TIME));
		IDrawing.drawTexture(g, 0, 0, filled * WIDTH, v * height, 0, 0, filled, v, side, -1, light);
		// Stretch a clean sample of the background over the unfilled part of the strip.
		IDrawing.drawTexture(g, filled * WIDTH, 0, (u - filled) * WIDTH, v * height, 0.01F, v + 0.01F, 0.02F, v + 0.02F, side, -1, light);
		if (u < 1) IDrawing.drawTexture(g, u * WIDTH, 0, (1 - u) * WIDTH, v * height, u, 0, 1, v, side, -1, light);
	}

	private static long[] resolve(long[] ids, BlockPos pos) {
		boolean automatic = false;
		for (long id : ids) if (id == 0) automatic = true;
		if (!automatic) return ids;
		final Station station = InitClient.findStation(pos);
		final MinecraftClientData data = MinecraftClientData.getInstance();
		final Position location = Init.blockPosToPosition(pos.down(4));
		final List<Platform> platforms = new ArrayList<>();
		if (station != null) platforms.addAll(station.savedRails);
		else for (Platform p : data.platforms) if (p.closeTo(location, 16)) platforms.add(p);
		platforms.removeIf(p -> p.getTransportMode() != TransportMode.TRAIN);
		if (platforms.isEmpty()) return ids;
		if (ids.length == 1) {
			ids[0] = Collections.min(platforms, Comparator.comparingDouble(p -> p.getApproximateClosestDistance(location, data))).getId();
		} else {
			Collections.sort(platforms);
			for (int i = 0; i < ids.length; i++) {
				if (ids[i] == 0) ids[i] = platforms.get(i * Math.min(ids.length, platforms.size()) / ids.length).getId();
			}
		}
		return ids;
	}

	private static final class Display {
		private long nextSample, nextSearch;
		private long[] ids;
		private MetroPidTexture.Page requested, ready;
		private DynamicTextureCache.DynamicResource image, clock;
	}
}
