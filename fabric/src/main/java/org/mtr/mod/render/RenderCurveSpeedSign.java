package org.mtr.mod.render;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockCurveSpeedSign;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.CurveSpeedSignConfig;
import org.mtr.mod.data.CurveSpeedSignConfig.*;

import javax.annotation.Nullable;

public final class RenderCurveSpeedSign extends BlockEntityRenderer<BlockCurveSpeedSign.BlockEntity> {

	private static final Identifier ATLAS = new Identifier(Init.MOD_ID, "textures/block/curve_speed_sign.png");
	private static final float FRONT = -1.25F;
	private static final float BACK = -1.0625F;
	private static final float WHITE_U = 490 / 512F;
	private static final float WHITE_V = 138 / 512F;

	public RenderCurveSpeedSign(Argument dispatcher) {
		super(dispatcher);
	}

	@Override
	public int getRenderDistance2() {
		return BlockSignalBase.SIGNAL_RENDER_DISTANCE;
	}

	@Override
	public void render(BlockCurveSpeedSign.BlockEntity entity, float tickDelta, GraphicsHolder graphics, int light, int overlay) {
		final BlockPos pos = entity.getPos2();
		final CurveSpeedSignConfig config = entity.getConfig();
		final float angle = 22.5F * BlockCurveSpeedSign.getRotation(entity.getCachedState2());
		final StoredMatrixTransformations matrices = new StoredMatrixTransformations(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
		MainRenderer.scheduleRender(ATLAS, false, QueuedRenderLayer.EXTERIOR, (g, offset) -> {
			matrices.transform(g, offset);
			// Use the same coordinates as the preview: X right, Y down from the top, in model pixels.
			g.scale(-1 / 16F, -1 / 16F, 1 / 16F);
			if (config.letter != Letter.NONE) extendPost(g, light);
			// Positive rotation here is negative world yaw because local X has been flipped.
			g.rotateYDegrees(angle);
			mount(g, config.letter == Letter.NONE ? 10.75F : 12, light);
			if (config.letter != Letter.NONE) mount(g, 4.75F, light);
			paint(config, (left, top, width, height, u, v, du, dv, plate) -> {
				final float z = plate == null ? FRONT - 0.04F : FRONT;
				IDrawing.drawTexture(g, left, top, z, left + width, top + height, z,
						u / 512F, v / 512F, (u + du) / 512F, (v + dv) / 512F, Direction.NORTH, -1, light);
				if (plate != null) {
					// The galvanised reverse is 120 texels below the matching painted face.
					IDrawing.drawTexture(g, left + width, top, BACK, left, top + height, BACK,
							(u + du) / 512F, 120 / 512F, u / 512F, (120 + dv) / 512F, Direction.SOUTH, -1, light);
					rim(g, plate.outline, top, FRONT, BACK, light);
				}
			});
			g.pop();
		});
	}

	public static void drawPreview(GraphicsHolder graphics, CurveSpeedSignConfig config, int x, int y, int size) {
		final GuiDrawing gui = new GuiDrawing(graphics);
		final float scale = size / 16F;
		final float center = x + size / 2F;
		gui.beginDrawingTexture(ATLAS);
		gui.drawTexture(center - 0.75F * scale, y + (config.letter == Letter.NONE ? 10 : 4) * scale,
				center + 0.75F * scale, y + size, 480 / 512F, 0, 501 / 512F, 112 / 512F);
		paint(config, (left, top, width, height, u, v, du, dv, plate) ->
				gui.drawTexture(center + left * scale, y + top * scale, center + (left + width) * scale, y + (top + height) * scale,
						u / 512F, v / 512F, (u + du) / 512F, (v + dv) / 512F));
		gui.finishDrawingTexture();
	}

	private static void paint(CurveSpeedSignConfig config, Surface surface) {
		final boolean paired = config.letter != Letter.NONE;
		final float top = paired ? 8.5F : 4.5F;
		final Plate lower = config.arrow == Arrow.LEFT ? Plate.LEFT : config.arrow == Arrow.RIGHT ? Plate.RIGHT : Plate.PLAIN;
		lower.paint(surface, top);
		// Digits are stored in 40x80 cells. Tighten the advance of the narrow '1'.
		final int v = config.color == Color.RED ? 416 : config.color == Color.WHITE ? 328 : 240;
		final float advance = config.speed.length() == 3 ? 3.375F : 3.75F;
		float width = 0;
		for (int i = 0; i < config.speed.length(); i++) {
			width += config.speed.charAt(i) == '1' ? advance - 1 : advance;
		}
		float x = -width / 2;
		for (int i = 0; i < config.speed.length(); i++) {
			final int digit = config.speed.charAt(i) - '0';
			final float step = digit == 1 ? advance - 1 : advance;
			final float glyph = advance - 0.25F;
			surface.draw(x + (step - glyph) / 2, top + 0.75F, glyph, 5.5F, digit * 40, v, 40, 80, null);
			x += step;
		}
		if (paired) {
			final boolean round = config.style == Style.CIRCLE;
			(round ? Plate.CIRCLE : Plate.INDENTED).paint(surface, 0.25F);
			final float letterWidth = config.letter == Letter.W ? (round ? 5.5F : 6.5F) : 4.25F;
			final float letterHeight = round ? 5 : 5.5F;
			final int row = config.letter == Letter.W ? 240 : config.letter == Letter.C ? 328 : 416;
			surface.draw(-letterWidth / 2, 4.25F - letterHeight / 2, letterWidth, letterHeight, 408, row, 96, 80, null);
		}
	}

	private static void extendPost(GraphicsHolder g, int light) {
		// The baked post reaches y=6. Continue it to y=12 behind the upper board.
		g.push();
		for (int i = 0; i < 4; i++) {
			IDrawing.drawTexture(g, -0.75F, 4, -0.75F, 0.75F, 10, -0.75F, WHITE_U, WHITE_V, WHITE_U, WHITE_V, Direction.NORTH, 0xFFDADADA, light);
			g.rotateYDegrees(90);
		}
		IDrawing.drawTexture(g, -0.75F, 4, -0.75F, 0.75F, 4, -0.75F, 0.75F, 4, 0.75F, -0.75F, 4, 0.75F,
				WHITE_U, WHITE_V, WHITE_U, WHITE_V, Direction.DOWN, 0xFFDADADA, light);
		g.pop();
	}

	private static final float[] CLIP = {-1, 0, 1, 0, 1, 0.75F, -1, 0.75F};

	private static void mount(GraphicsHolder g, float y, int light) {
		rim(g, CLIP, y - 0.375F, BACK, -0.5F, light);
		IDrawing.drawTexture(g, 1, y - 0.375F, -0.5F, -1, y + 0.375F, -0.5F, WHITE_U, WHITE_V, WHITE_U, WHITE_V, Direction.SOUTH, 0xFF858E92, light);
	}

	private static void rim(GraphicsHolder g, float[] points, float top, float front, float back, int light) {
		for (int i = 0; i < points.length; i += 2) {
			final int next = (i + 2) % points.length;
			final float x1 = points[i], y1 = top + points[i + 1];
			final float x2 = points[next], y2 = top + points[next + 1];
			IDrawing.drawTexture(g, x1, y1, front, x2, y2, front, x2, y2, back, x1, y1, back,
					WHITE_U, WHITE_V, WHITE_U, WHITE_V, Direction.DOWN, x2 > x1 ? 0xFFCDD1D3 : 0xFF899398, light);
		}
	}

	@FunctionalInterface
	private interface Surface {
		void draw(float left, float top, float width, float height, int u, int v, int du, int dv, @Nullable Plate plate);
	}

	private enum Plate {
		PLAIN(-5.5F, 11, 7, 0, -5.5F, 0, 5.5F, 0, 5.5F, 7, -5.5F, 7),
		RIGHT(-5.5F, 13.5F, 7, 0, -5.5F, 0, 5.5F, 0, 8, 3.5F, 5.5F, 7, -5.5F, 7),
		LEFT(-8, 13.5F, 7, 189, -5.5F, 0, 5.5F, 0, 5.5F, 7, -5.5F, 7, -8, 3.5F),
		INDENTED(-5.5F, 11, 8, 196, -5.5F, 0, 5.5F, 0, 5.5F, 1.8F, 3.36F, 4, 5.5F, 6.2F, 5.5F, 8, -5.5F, 8, -5.5F, 6.2F, -3.36F, 4, -5.5F, 1.8F),
		CIRCLE(-4, 8, 8, 356, circle());

		private final float left, width, height;
		private final int u;
		private final float[] outline;

		Plate(float left, float width, float height, int u, float... outline) {
			this.left = left;
			this.width = width;
			this.height = height;
			this.u = u;
			this.outline = outline;
		}

		void paint(Surface surface, float top) {
			// The plate sprites are 14 texels per model pixel. Mirror only the plate, never the digits.
			surface.draw(left, top, width, height, u, 0, (int) (width * (this == LEFT ? -14 : 14)), (int) (height * 14), this);
		}

		private static float[] circle() {
			final float[] points = new float[64];
			for (int i = 0; i < points.length; i += 2) {
				final double theta = 2 * Math.PI * i / points.length;
				points[i] = (float) (4 * Math.cos(theta));
				points[i + 1] = (float) (4 + 4 * Math.sin(theta));
			}
			return points;
		}
	}
}
