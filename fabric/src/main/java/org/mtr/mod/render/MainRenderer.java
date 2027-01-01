package org.mtr.mod.render;

import org.joml.FrustumIntersection;
import org.mtr.core.data.InterchangeColorsForStationName;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.EntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mod.InitClient;
import org.mtr.mod.KeyBindings;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.DynamicTextureCache;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.config.Config;
import org.mtr.mod.resource.VehiclePreloader;
import org.mtr.mod.data.ArrivalsCacheClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.entity.EntityRendering;
import org.mtr.mod.generated.lang.TranslationProvider;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.awt.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class MainRenderer extends EntityRenderer<EntityRendering> implements IGui {

	private static long timerMillis;
	private static long lastRenderedMillis;

	public static final WorkerThread WORKER_THREAD = new WorkerThread();

	private static final int FLASHING_INTERVAL = 1000;
	private static final int AFTER_VEHICLES = 2;
	private static final int TOTAL_RENDER_STAGES = AFTER_VEHICLES + 1;
	private static final Identifier NO_TEXTURE = new Identifier("");
	private static final QueuedRenderLayer[] LAYERS = QueuedRenderLayer.values();
	private static final ThreadLocal<Boolean> SHADOW_PASS = new ThreadLocal<>();
	@Nullable
	private static FrustumIntersection drawFrustum;
	private static final ObjectArrayList<ObjectArrayList<Object2ObjectArrayMap<Identifier, ObjectArrayList<BiConsumer<GraphicsHolder, Vector3d>>>>> RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);
	private static final ObjectArrayList<ObjectArrayList<Object2ObjectArrayMap<Identifier, ObjectArrayList<BiConsumer<GraphicsHolder, Vector3d>>>>> CURRENT_RENDERS = new ObjectArrayList<>(TOTAL_RENDER_STAGES);

	static {
		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			final int renderStageCount = LAYERS.length;
			final ObjectArrayList<Object2ObjectArrayMap<Identifier, ObjectArrayList<BiConsumer<GraphicsHolder, Vector3d>>>> rendersList = new ObjectArrayList<>(renderStageCount);
			final ObjectArrayList<Object2ObjectArrayMap<Identifier, ObjectArrayList<BiConsumer<GraphicsHolder, Vector3d>>>> currentRendersList = new ObjectArrayList<>(renderStageCount);

			for (int j = 0; j < renderStageCount; j++) {
				rendersList.add(j, new Object2ObjectArrayMap<>());
				currentRendersList.add(j, new Object2ObjectArrayMap<>());
			}

			RENDERS.add(i, rendersList);
			CURRENT_RENDERS.add(i, currentRendersList);
		}
	}

	public MainRenderer(Argument argument) {
		super(argument);
	}

	@Override
	public void render(EntityRendering entityRendering, float yaw, float tickDelta, GraphicsHolder graphicsHolder, int i) {
		render(graphicsHolder, entityRendering.getCameraPosVec2(tickDelta));
	}

	@Override
	public boolean shouldRender2(EntityRendering entity, Frustum frustum, double x, double y, double z) {
		return true;
	}

	@Nonnull
	@Override
	public Identifier getTexture2(EntityRendering entityRendering) {
		return NO_TEXTURE;
	}

	// The bundled shader detector walks the Java stack. The three renderers
	// share a pass, but can also be called directly by other mods.
	static boolean renderingShadows() {
		final Boolean pass = SHADOW_PASS.get();
		return pass == null ? OptimizedRenderer.renderingShadows() : pass;
	}

	public static void render(GraphicsHolder graphicsHolder, Vector3d offset) {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		final ClientPlayerEntity clientPlayerEntity = minecraftClient.getPlayerMapped();

		if (clientWorld == null || clientPlayerEntity == null) {
			return;
		}

		final long millisElapsed;
		final boolean shadows = OptimizedRenderer.renderingShadows();
		if (shadows) {
			if (Config.getClient().getDisableShadowsForShaders()) {
				return;
			}
			millisElapsed = 0;
		} else {
			VehiclePreloader.prepareBuffers(graphicsHolder);
			millisElapsed = getMillisElapsed();
			timerMillis += millisElapsed;

			MinecraftClientData.getInstance().blockedRailIds.clear();
			MinecraftClientData.getInstance().vehicles.forEach(vehicle -> vehicle.simulate(millisElapsed));
			MinecraftClientData.getInstance().lifts.forEach(lift -> {
				lift.tick(millisElapsed);
				if (VehicleRidingMovement.isRiding(lift.getId()) && VehicleRidingMovement.showShiftProgressBar()) {
					clientPlayerEntity.sendMessage(TranslationProvider.GUI_MTR_PRESS_TO_SELECT_FLOOR.getText(KeyBindings.LIFT_MENU.getBoundKeyLocalizedText().getString()), true);
				}
			});
			lastRenderedMillis = InitClient.getGameMillis();
			WORKER_THREAD.start();
			DynamicTextureCache.instance.tick();
			// Tick the riding cool down (dismount player if they are no longer riding a vehicle) and store the player offset cache
			VehicleRidingMovement.tick();
			ArrivalsCacheClient.INSTANCE.tick();
		}

		final FrustumIntersection previousFrustum = drawFrustum;
		drawFrustum = WorldBuffer.frustum(graphicsHolder, shadows);
		try {
			drawWorld(graphicsHolder, offset, clientPlayerEntity, millisElapsed, shadows);
		} finally {
			drawFrustum = previousFrustum;
		}
	}

	@Nullable
	static FrustumIntersection drawFrustum() {
		return drawFrustum;
	}

	private static void drawWorld(GraphicsHolder graphicsHolder, Vector3d offset, ClientPlayerEntity clientPlayerEntity, long millisElapsed, boolean shadows) {
		final Vector3d cameraShakeOffset = clientPlayerEntity.getPos().subtract(offset);
		final Boolean previousPass = SHADOW_PASS.get();
		SHADOW_PASS.set(shadows);
		try {
			VehiclePreloader.beginFrame();
			try {
				RenderVehicles.render(millisElapsed, cameraShakeOffset);
			} finally {
				VehiclePreloader.endFrame();
			}
			RenderLifts.render(millisElapsed, cameraShakeOffset);
			RenderRails.render();
		} finally {
			SHADOW_PASS.set(previousPass);
		}

		// A draw callback may submit more work. Swap the complete queues so
		// those submissions still go to the next pass, in insertion order.
		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			for (int j = 0; j < LAYERS.length; j++) {
				final Object2ObjectArrayMap<Identifier, ObjectArrayList<BiConsumer<GraphicsHolder, Vector3d>>> previous = CURRENT_RENDERS.get(i).set(j, RENDERS.get(i).get(j));
				previous.clear();
				RENDERS.get(i).set(j, previous);
			}
		}

		for (int i = 0; i < TOTAL_RENDER_STAGES; i++) {
			if (i == AFTER_VEHICLES) {
				// Glass in front of the train needs the colour of the vehicle
				// behind it before it writes to the depth buffer.
				final boolean renderTranslucent = !Config.getClient().getHideTranslucentParts();
				CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.render(renderTranslucent);
				CustomResourceLoader.OPTIMIZED_RENDERER_WRAPPER.finishFrame(renderTranslucent);
			}
			for (final QueuedRenderLayer queuedRenderLayer : LAYERS) {
				CURRENT_RENDERS.get(i).get(queuedRenderLayer.ordinal()).forEach((key, value) -> {
					final RenderLayer renderLayer;
					switch (queuedRenderLayer) {
						case LIGHT:
							renderLayer = MoreRenderLayers.getLight(key, false);
							break;
						case LIGHT_TRANSLUCENT:
							renderLayer = MoreRenderLayers.getLight(key, true);
							break;
						case LIGHT_2:
							renderLayer = MoreRenderLayers.getLight2(key);
							break;
						case INTERIOR:
							renderLayer = MoreRenderLayers.getInterior(key);
							break;
						case INTERIOR_TRANSLUCENT:
							renderLayer = MoreRenderLayers.getInteriorTranslucent(key);
							break;
						case EXTERIOR:
							renderLayer = MoreRenderLayers.getExterior(key);
							break;
						case EXTERIOR_TRANSLUCENT:
							renderLayer = MoreRenderLayers.getExteriorTranslucent(key);
							break;
						case LINES:
							renderLayer = RenderLayer.getLines();
							break;
						default:
							renderLayer = null;
							break;
					}
					if (renderLayer != null) {
						graphicsHolder.createVertexConsumer(renderLayer);
					}
					value.forEach(renderer -> renderer.accept(graphicsHolder, offset));
				});
			}
		}
	}

	static void scheduleGlass(Identifier texture, BiConsumer<GraphicsHolder, Vector3d> callback) {
		RENDERS.get(AFTER_VEHICLES).get(QueuedRenderLayer.EXTERIOR_TRANSLUCENT.ordinal()).computeIfAbsent(texture, key -> new ObjectArrayList<>()).add(callback);
	}

	public static void scheduleRender(@Nullable Identifier identifier, boolean priority, QueuedRenderLayer queuedRenderLayer, BiConsumer<GraphicsHolder, Vector3d> callback) {
		if (identifier != null) {
			RENDERS.get(priority ? 1 : 0).get(queuedRenderLayer.ordinal()).computeIfAbsent(identifier, key -> new ObjectArrayList<>()).add(callback);
		}
	}

	public static void scheduleRender(QueuedRenderLayer queuedRenderLayer, BiConsumer<GraphicsHolder, Vector3d> callback) {
		scheduleRender(NO_TEXTURE, false, queuedRenderLayer, callback);
	}

	public static void cancelRender(Identifier identifier) {
		RENDERS.forEach(renderForPriority -> renderForPriority.forEach(renderForPriorityAndQueuedRenderLayer -> renderForPriorityAndQueuedRenderLayer.remove(identifier)));
		CURRENT_RENDERS.forEach(renderForPriority -> renderForPriority.forEach(renderForPriorityAndQueuedRenderLayer -> renderForPriorityAndQueuedRenderLayer.remove(identifier)));
	}

	/**
	 * Get a continuously ticking timer for rendering, suitable for animations.
	 *
	 * @return a value in milliseconds representing the time elapsed, incremented when {@link MainRenderer#render(GraphicsHolder, Vector3d)} gets invoked
	 */
	public static long getTimerMillis() {
		return timerMillis;
	}

	public static String getInterchangeRouteNames(Consumer<BiConsumer<String, InterchangeColorsForStationName>> getInterchanges) {
		final ObjectArrayList<String> interchangeRouteNames = new ObjectArrayList<>();
		getInterchanges.accept((connectingStationName, interchangeColorsForStationName) -> interchangeColorsForStationName.forEach((color, interchangeRouteNamesForColor) -> interchangeRouteNamesForColor.forEach(interchangeRouteNames::add)));
		return IGui.mergeStationsWithCommas(interchangeRouteNames);
	}

	public static int getFlashingLight() {
		final int light = (int) Math.round(((Math.sin(Math.PI * 2 * (getTimerMillis() % FLASHING_INTERVAL) / FLASHING_INTERVAL) + 1) / 2) * 0xF);
		return LightmapTextureManager.pack(light, light);
	}

	public static int getFlashingColor(int color, int multiplier) {
		final double flashingProgress = ((Math.sin(Math.PI * 2 * (getTimerMillis() % FLASHING_INTERVAL) / FLASHING_INTERVAL) + 1) / 2);
		final Color oldColor = new Color(color);
		return new Color(
				(int) (oldColor.getRed() * Math.min(1, flashingProgress * multiplier)),
				(int) (oldColor.getGreen() * Math.min(1, flashingProgress * multiplier)),
				(int) (oldColor.getBlue() * Math.min(1, flashingProgress * multiplier))
		).getRGB();
	}

	private static long getMillisElapsed() {
		final long millisElapsed = InitClient.getGameMillis() - lastRenderedMillis;
		final long gameMillisElapsed = (long) (MinecraftClient.getInstance().getLastFrameDuration() * 50);
		return Math.abs(gameMillisElapsed - millisElapsed) < 50 ? gameMillisElapsed : millisElapsed;
	}
}
