package org.mtr.mod.render;

import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLightDisplay;

public class RenderConfigurableSignalLight<T extends ConfigurableSignalEntity> extends RenderSignalBase<T> {

	private static final Identifier WHITE = new Identifier(Init.MOD_ID, "textures/block/white.png");
	private static final Identifier VR_LENS = new Identifier(Init.MOD_ID, "textures/block/signal_vr_lens.png");

	private final Identifier texture;
	private final QueuedRenderLayer layer;
	private final float lensZ;
	private final Lamp[] lamps;

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp... lamps) {
		super(dispatcher, indicatorHeight, lamps.length);
		this.texture = texture;
		if (texture == VR_LENS) {
			// Blend the round LED just in front of the target face, inside the visor.
			layer = QueuedRenderLayer.LIGHT_TRANSLUCENT;
			lensZ = -4.3F / 16;
		} else {
			layer = QueuedRenderLayer.LIGHT;
			lensZ = -3.1F / 16;
		}
		this.lamps = lamps;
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

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> victorian(Argument dispatcher, boolean offset, boolean caution) {
		// Looking at either face, local negative X is the viewer's right.
		final float offsetX = offset ? 2.25F : 0;
		final Lamp upper = new Lamp(-offsetX, 12.5625F, 1.8125F);
		final Lamp lower = new Lamp(offsetX, 5.625F, 1.8125F);
		return caution
				? new RenderConfigurableSignalLight<>(dispatcher, 16, VR_LENS, upper, lower, new Lamp(0, 1.125F, 0.9375F))
				: new RenderConfigurableSignalLight<>(dispatcher, 16, VR_LENS, upper, lower);
	}

	@Override
	protected void render(StoredMatrixTransformations transformations, T entity, float tickDelta, int occupiedAspect, boolean isBackSide) {
		final SignalLightDisplay display = entity.getLightDisplay(isBackSide);
		if (!display.hasLitLamp()) return;

		MainRenderer.scheduleRender(texture, false, layer, (graphics, offset) -> {
			transformations.transform(graphics, offset);
			for (int i = 0; i < lamps.length; i++) {
				final int rgb = display.getColor(i);
				if (rgb != SignalAppearance.UNLIT) {
					final Lamp lamp = lamps[i];
					IDrawing.drawTexture(graphics, lamp.left, lamp.bottom, lensZ, lamp.right, lamp.top, lensZ, Direction.UP, ARGB_BLACK | rgb, GraphicsHolder.getDefaultLight());
				}
			}
			graphics.pop();
		});
	}

	private static final class Lamp {
		final float left, bottom, right, top;

		/** Model pixels relative to the post centreline and the bottom of the block. */
		Lamp(float x, float y, float diameter) {
			final float radius = diameter / 2;
			left = (x - radius) / 16;
			right = (x + radius) / 16;
			bottom = (y - radius) / 16;
			top = (y + radius) / 16;
		}
	}
}
