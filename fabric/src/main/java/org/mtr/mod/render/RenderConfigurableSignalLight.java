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
	private final Lamp[] lamps;
	@Nullable
	private final Lamp[] extendedLamps;
	private final boolean extendsUp;

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp... lamps) {
		this(dispatcher, indicatorHeight, texture, lamps, null, false);
	}

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp[] lamps, @Nullable Lamp[] extendedLamps, boolean extendsUp) {
		super(dispatcher, indicatorHeight, lamps.length);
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
		final Lamp[] compact = new Lamp[caution ? 3 : 2];
		final float compactX = offset ? 2.25F : 0;
		compact[0] = new Lamp(-compactX, 12.5625F, 1.8125F, COMPACT_VR_LENS_DEPTH);
		compact[1] = new Lamp(compactX, 5.625F, 1.8125F, COMPACT_VR_LENS_DEPTH);

		// Both mounting directions draw relative to the upper cell. Local negative X is the viewer's right.
		final Lamp[] tall = new Lamp[compact.length];
		final float tallX = offset ? 1.875F : 0;
		tall[0] = new Lamp(-tallX, 9.5F, 2.875F, TALL_VR_LENS_DEPTH);
		tall[1] = new Lamp(tallX, 9.5F - 16, 2.875F, TALL_VR_LENS_DEPTH);
		if (caution) {
			compact[2] = new Lamp(0, 1.125F, 0.9375F, COMPACT_VR_LENS_DEPTH);
			tall[2] = new Lamp(0, 1.375F - 16, 1.03125F, TALL_VR_LENS_DEPTH);
		}
		return new RenderConfigurableSignalLight<>(dispatcher, 16, VR_LENS, compact, tall, extendsUp);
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

		final Lamp[] visibleLamps = extendedLamps != null && BlockVictorianSignal.isExtended(entity.getCachedState2()) ? extendedLamps : lamps;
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
