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

	private final float halfWidth;
	private final float[] lampY;

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, float halfWidth, float... lampY) {
		super(dispatcher, indicatorHeight, lampY.length);
		this.halfWidth = halfWidth;
		this.lampY = lampY;
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> twoAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 12, 0.125F, 0.4375F, 0.0625F);
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> threeAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 15, 0.09375F, 0.71875F, 0.40625F, 0.09375F);
	}

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> fourAspect(Argument dispatcher) {
		return new RenderConfigurableSignalLight<>(dispatcher, 16, 0.09375F, 0.78125F, 0.53125F, 0.28125F, 0.03125F);
	}

	@Override
	protected void render(StoredMatrixTransformations transformations, T entity, float tickDelta, int occupiedAspect, boolean isBackSide) {
		final SignalLightDisplay display = entity.getLightDisplay(isBackSide);
		if (!display.hasLitLamp()) return;

		MainRenderer.scheduleRender(WHITE, false, QueuedRenderLayer.LIGHT, (graphics, offset) -> {
			transformations.transform(graphics, offset);
			for (int lamp = 0; lamp < lampY.length; lamp++) {
				final int rgb = display.getColor(lamp);
				if (rgb != SignalAppearance.UNLIT) {
					final float y = lampY[lamp];
					IDrawing.drawTexture(graphics, -halfWidth, y, -0.19375F, halfWidth, y + halfWidth * 2, -0.19375F, Direction.UP, ARGB_BLACK | rgb, GraphicsHolder.getDefaultLight());
				}
			}
			graphics.pop();
		});
	}
}
