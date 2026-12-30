package org.mtr.mod.render;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockMetroScreen;
import org.mtr.mod.block.BlockMetroScreen.DoorEntity;
import org.mtr.mod.block.IBlock;
import org.mtr.mod.client.IDrawing;

/** One renderer per opening. Local +X is right as seen from the platform,
 * with the origin on the fractional-height finished floor. */
public final class RenderMetroDoor extends BlockEntityRenderer<DoorEntity> {
	private static final Identifier ATLAS = new Identifier(Init.MOD_ID, "textures/block/vr_metro_sliders.png");
	private static final float HEIGHT = (float) (BlockMetroScreen.HEADER - BlockMetroScreen.SILL);

	public RenderMetroDoor(Argument dispatcher) {
		super(dispatcher);
	}

	@Override
	public int getRenderDistance2() {
		return 192;
	}

	@Override
	public boolean rendersOutsideBoundingBox2(DoorEntity entity) {
		return true;
	}

	@Override
	public void render(DoorEntity entity, float delta, GraphicsHolder graphics, int light, int overlay) {
		final World world = entity.getWorld2();
		if (world == null) return;
		final BlockPos pos = entity.getPos2();
		final BlockState state = entity.getCachedState2();
		final Direction facing = IBlock.getStatePropertySafe(state, BlockMetroScreen.FACING);
		final float centre = (float) BlockMetroScreen.shift(state);
		final float open = (float) entity.opening();
		final StoredMatrixTransformations transform = new StoredMatrixTransformations(pos.getX() + 0.5, pos.getY() + BlockMetroScreen.SILL, pos.getZ() + 0.5);
		transform.add(g -> g.rotateYDegrees(180 - facing.asRotation()));
		MainRenderer.scheduleGlass(ATLAS, (g, offset) -> {
			transform.transform(g, offset);
			// The leaves slide behind the stationary glass. The variable
			// widths at the jambs take up the sub-block HCMT door spacing.
			panel(g, -1.5F, centre - 1, -0.105F, 0.5F, 0.75F, light);
			panel(g, centre + 1, 1.5F, -0.105F, 0.5F, 0.75F, light);
			panel(g, centre - 1 - open, centre - open, -0.18F, 0, 0.25F, light);
			panel(g, centre + open, centre + open + 1, -0.18F, 0.25F, 0.5F, light);
			for (int sign = -1; sign <= 1; sign += 2) {
				final float x = centre + sign;
				panel(g, x - 0.06F, x + 0.06F, -0.075F, 0.75F, 0.875F, light);
				panel(g, x - 0.06F, x + 0.06F, -0.23F, 0.75F, 0.875F, light);
				IDrawing.drawTexture(g, x - 0.06F, 0, -0.075F, x - 0.06F, HEIGHT, -0.245F,
						0.76F, 0.62F, 0.80F, 0, Direction.WEST, 0xFFAAAAAA, light);
				IDrawing.drawTexture(g, x + 0.06F, 0, -0.245F, x + 0.06F, HEIGHT, -0.075F,
						0.76F, 0.62F, 0.80F, 0, Direction.EAST, 0xFFAAAAAA, light);
			}
			g.drawTextureInWorld(centre - 1.15F, 0.003F, 0.80F, centre + 1.15F, 0.003F, 0.80F,
					centre + 1.15F, 0.003F, -0.30F, centre - 1.15F, 0.003F, -0.30F, 0, 0.626F, 1, 1, Direction.UP, -1, light);
			g.pop();
		});
		if (open > 0) {
			final int colour = open >= 0.999 ? 0xFF71FFD2 : world.getTime() % 10 < 5 ? 0xFFFFAE24 : 0xFF8C4604;
			MainRenderer.scheduleRender(ATLAS, false, QueuedRenderLayer.LIGHT, (g, offset) -> {
				transform.transform(g, offset);
				IDrawing.drawTexture(g, centre + 0.31F, HEIGHT + 0.055F, -0.03F, centre - 0.31F, HEIGHT + 0.097F, -0.03F,
						0.89F, 0.1F, 0.99F, 0.2F, Direction.SOUTH, colour, GraphicsHolder.getDefaultLight());
				g.pop();
			});
		}
	}

	private static void panel(GraphicsHolder g, float left, float right, float z, float u, float v, int light) {
		if (left >= right) return;
		IDrawing.drawTexture(g, right, 0, z, left, HEIGHT, z, v - 0.001F, 0.624F, u + 0.001F, 0, Direction.SOUTH, -1, light);
		IDrawing.drawTexture(g, left, 0, z - 0.015F, right, HEIGHT, z - 0.015F, u + 0.001F, 0.624F, v - 0.001F, 0, Direction.NORTH, -1, light);
	}
}
