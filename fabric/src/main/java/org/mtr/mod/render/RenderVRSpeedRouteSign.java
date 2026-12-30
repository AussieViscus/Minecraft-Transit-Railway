package org.mtr.mod.render;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockVRSpeedRouteSign;
import org.mtr.mod.client.IDrawing;

public final class RenderVRSpeedRouteSign extends BlockEntityRenderer<BlockVRSpeedRouteSign.BlockEntity> {

	private static final Identifier ATLAS = new Identifier(Init.MOD_ID, "textures/block/vr_speed_route_sign.png");
	// The top row of the atlas contains two 256 px faces. The posts end at z = -8.
	private static final float FRONT = -13;
	private static final float BACK = -8.25F;
	private static final float[] RIM = {
			-110, -128, 110, -128, 123, -123, 128, -110, 128, 110, 123, 123,
			110, 128, -110, 128, -123, 123, -128, 110, -128, -110, -123, -123
	};

	public RenderVRSpeedRouteSign(Argument dispatcher) {
		super(dispatcher);
	}

	@Override
	public int getRenderDistance2() {
		return BlockVRSpeedRouteSign.RENDER_DISTANCE;
	}

	@Override
	public void render(BlockVRSpeedRouteSign.BlockEntity entity, float tickDelta, GraphicsHolder graphics, int light, int overlay) {
		final BlockPos pos = entity.getPos2();
		final float angle = BlockVRSpeedRouteSign.getAngle(entity.getCachedState2());
		final String text = entity.getText();
		final StoredMatrixTransformations matrices = new StoredMatrixTransformations(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
		MainRenderer.scheduleRender(ATLAS, false, QueuedRenderLayer.EXTERIOR, (g, offset) -> {
			matrices.transform(g, offset);
			g.rotateYDegrees(-angle);
			g.scale(-1 / 256F, -1 / 256F, 1 / 256F);
			IDrawing.drawTexture(g, -128, -128, FRONT, 128, 128, FRONT, 0, 0, 0.5F, 0.5F, Direction.NORTH, -1, light);
			IDrawing.drawTexture(g, 128, -128, BACK, -128, 128, BACK, 0.5F, 0, 1, 0.5F, Direction.SOUTH, -1, light);
			for (int i = 0; i < RIM.length; i += 2) {
				final int next = (i + 2) % RIM.length;
				final float x1 = RIM[i], y1 = RIM[i + 1], x2 = RIM[next], y2 = RIM[next + 1];
				IDrawing.drawTexture(g, x1, y1, FRONT, x2, y2, FRONT, x2, y2, BACK, x1, y1, BACK,
						0.75F, 0.25F, 0.75F, 0.25F, Direction.DOWN, x2 > x1 ? -1 : 0xFF9DA5AC, light);
			}
			lettering(text, (left, top, right, u, v) -> IDrawing.drawTexture(g, left, top, FRONT - 0.75F, right, -top, FRONT - 0.75F,
					u, v, u + 56 / 512F, v + 64 / 512F, Direction.NORTH, -1, light));
			g.pop();
		});
	}

	public static void drawPreview(GraphicsHolder graphics, String text, int x, int y, int size) {
		final GuiDrawing gui = new GuiDrawing(graphics);
		final float scale = size / 256F;
		gui.beginDrawingTexture(ATLAS);
		gui.drawTexture(x, y, x + size, y + size, 0, 0, 0.5F, 0.5F);
		lettering(text, (left, top, right, u, v) -> gui.drawTexture(x + (128 + left) * scale, y + (128 + top) * scale,
				x + (128 + right) * scale, y + (128 - top) * scale, u, v, u + 56 / 512F, v + 64 / 512F));
		gui.finishDrawingTexture();
	}

	// The lower atlas has nine 56 x 64 cells per row, ordered 0–9, A–Z.
	// Centre the visible strokes, keeping a little extra height on four-character routes.
	private static void lettering(String text, Glyph glyph) {
		final int gap = 9;
		int width = -gap;
		for (int i = 0; i < text.length(); i++) width += inkWidth(text.charAt(i)) + gap;
		final float scaleX = Math.min(1.63F, 192F / width);
		final float top = -32 * Math.max(1.34F, scaleX);
		float x = -width / 2F;
		for (int i = 0; i < text.length(); i++) {
			final char c = text.charAt(i);
			final int index = c <= '9' ? c - '0' : c - 'A' + 10;
			final int ink = inkWidth(c);
			final float center = x + ink / 2F;
			glyph.draw((center - 28) * scaleX, top, (center + 28) * scaleX, index % 9 * 56 / 512F, (256 + index / 9 * 64) / 512F);
			x += ink + gap;
		}
	}

	private static int inkWidth(char c) {
		switch (c) {
			case 'I': return 11;
			case '1': case 'J': return 23;
			case 'L': return 32;
			case 'E': case 'F': case 'S': case '5': case '2': case '3': case '7': return 36;
			case 'M': case 'W': return 48;
			case 'A': case 'V': case 'X': case 'Y': case 'N': case 'G': case 'O': case 'Q': return 43;
			default: return 40;
		}
	}

	@FunctionalInterface
	private interface Glyph {
		void draw(float left, float top, float right, float u, float v);
	}
}
