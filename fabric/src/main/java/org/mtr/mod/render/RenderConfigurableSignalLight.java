package org.mtr.mod.render;

import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockVictorianSignal;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLightDisplay;

import javax.annotation.Nullable;

public class RenderConfigurableSignalLight<T extends ConfigurableSignalEntity> extends RenderSignalBase<T> {

	private static final Identifier WHITE = new Identifier(Init.MOD_ID, "textures/block/white.png");
	private static final Identifier VR_LENS = new Identifier(Init.MOD_ID, "textures/block/signal_vr_lens.png");
	// Each LED sits just in front of its target plate, inside the hood (model pixels).
	private static final float COMPACT_VR_LENS_DEPTH = 4.3F;
	private static final float TALL_VR_LENS_DEPTH = 3.3625F;

	private final Identifier texture;
	private final QueuedRenderLayer layer;
	private final Lamp[][] lamps;
	@Nullable
	private final Lamp[][] extendedLamps;
	private final boolean extendsUp;

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp... lamps) {
		this(dispatcher, indicatorHeight, texture, new Lamp[][]{lamps}, null, false);
	}

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp[][] lamps, @Nullable Lamp[][] extendedLamps, boolean extendsUp) {
		super(dispatcher, indicatorHeight, lamps[0].length);
		this.texture = texture;
		layer = texture == VR_LENS ? QueuedRenderLayer.LIGHT_TRANSLUCENT : QueuedRenderLayer.LIGHT;
		this.lamps = lamps;
		this.extendedLamps = extendedLamps;
		this.extendsUp = extendsUp;
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> twoAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 16, WHITE, new Lamp(0, 12, 4), new Lamp(0, 4, 4));
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> threeAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 15, WHITE, new Lamp(0, 13, 3), new Lamp(0, 8, 3), new Lamp(0, 3, 3));
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> fourAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 16, WHITE, new Lamp(0, 14, 3), new Lamp(0, 10, 3), new Lamp(0, 6, 3), new Lamp(0, 2, 3));
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> victorian(Argument dispatcher, boolean offset, boolean caution, boolean extendsUp) {
		final int rotations = offset ? 4 : 1;
		final Lamp[][] compact = new Lamp[rotations][];
		final Lamp[][] tall = new Lamp[rotations][];
		for (int rotation = 0; rotation < rotations; rotation++) {
			compact[rotation] = victorianLamps(false, offset, caution, rotation);
			tall[rotation] = victorianLamps(true, offset, caution, rotation);
		}
		return new RenderConfigurableSignalLight<>(dispatcher, 16, VR_LENS, compact, tall, extendsUp);
	}

	private static Lamp[] victorianLamps(boolean tall, boolean offset, boolean caution, int rotation) {
		// Both mounting directions draw relative to the upper cell. Local negative X is the viewer's right.
		final float upperX = offset ? -BlockVictorianSignal.getHeadOffset(tall, true, rotation) : 0;
		final float lowerX = offset ? -BlockVictorianSignal.getHeadOffset(tall, false, rotation) : 0;
		final float depth = tall ? TALL_VR_LENS_DEPTH : COMPACT_VR_LENS_DEPTH;
		final float diameter = tall ? 2.875F : 1.8125F;
		final Lamp upper = new Lamp(upperX, tall ? 9.5F : 12.5625F, diameter, depth);
		final Lamp lower = new Lamp(lowerX, tall ? 9.5F - 16 : 5.625F, diameter, depth);
		return caution
				? new Lamp[]{upper, lower, new Lamp(0, tall ? 1.375F - 16 : 1.125F, tall ? 1.03125F : 0.9375F, depth)}
				: new Lamp[]{upper, lower};
	}

	private Lamp[] getLamps(BlockState state) {
		final Lamp[][] layouts = extendedLamps != null && BlockVictorianSignal.isExtended(state) ? extendedLamps : lamps;
		return layouts.length == 1 ? layouts[0] : layouts[Math.floorMod(Math.round(BlockVictorianSignal.getAngle(state) / 22.5F), layouts.length)];
	}

	@Override
	protected int getRenderYOffset(BlockState state) {
		return extendsUp && BlockVictorianSignal.isExtended(state) ? 1 : 0;
	}

	@Override
	public boolean rendersOutsideBoundingBox2(T entity) {
		return extendedLamps != null && BlockVictorianSignal.isExtended(entity.getCachedState2());
	}

	@Override
	protected void render(StoredMatrixTransformations transformations, T entity, float tickDelta, int occupiedAspect, boolean isBackSide) {
		final SignalLightDisplay display = entity.getLightDisplay(isBackSide);
		if (!display.hasLitLamp()) return;

		final Lamp[] visibleLamps = getLamps(entity.getCachedState2());
		MainRenderer.scheduleRender(texture, false, layer, (graphics, offset) -> {
			transformations.transform(graphics, offset);
			for (int i = 0; i < visibleLamps.length; i++) {
				final int rgb = display.getColor(i);
				if (rgb != SignalAppearance.UNLIT) {
					final Lamp lamp = visibleLamps[i];
					IDrawing.drawTexture(graphics, lamp.left, lamp.bottom, lamp.z, lamp.right, lamp.top, lamp.z, Direction.UP, ARGB_BLACK | rgb, GraphicsHolder.getDefaultLight());
				}
			}
			graphics.pop();
		});
	}

	private static final class Lamp {
		final float left, bottom, right, top, z;

		/** Model pixels relative to the post centreline and the bottom of the block. */
		Lamp(float x, float y, float diameter) {
			this(x, y, diameter, 3.1F);
		}

		Lamp(float x, float y, float diameter, float depth) {
			final float radius = diameter / 2;
			left = (x - radius) / 16;
			right = (x + radius) / 16;
			bottom = (y - radius) / 16;
			top = (y + radius) / 16;
			z = -depth / 16;
		}
	}
}
