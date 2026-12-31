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
	private static final Identifier VR_GLYPHS = new Identifier(Init.MOD_ID, "textures/block/signal_vr_glyphs.png");
	private static final String GLYPHS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz\u2190\u2192\u2191";
	// The LED disk is 5.5 model pixels across. Leave a 0.2-pixel margin at each corner of the text.
	private static final float INDICATOR_CONTENT_DIAMETER = 5.1F;
	private static final float INDICATOR_CENTER_X = 3.65F;
	// Each LED sits just in front of its target plate, inside the hood (model pixels).
	private static final float COMPACT_VR_LENS_DEPTH = 4.3F;
	private static final float TALL_VR_LENS_DEPTH = 3.3625F;

	private final Identifier texture;
	private final QueuedRenderLayer layer;
	private final Lamp[][] lamps;
	@Nullable
	private final Lamp[][] extendedLamps;
	@Nullable
	private final BlockVictorianSignal.Variant variant;

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp... lamps) {
		this(dispatcher, indicatorHeight, texture, new Lamp[][]{lamps}, null, null);
	}

	private RenderConfigurableSignalLight(Argument dispatcher, int indicatorHeight, Identifier texture, Lamp[][] lamps, @Nullable Lamp[][] extendedLamps, @Nullable BlockVictorianSignal.Variant variant) {
		super(dispatcher, indicatorHeight, lamps[0].length);
		this.texture = texture;
		layer = texture == VR_LENS ? QueuedRenderLayer.LIGHT_TRANSLUCENT : QueuedRenderLayer.LIGHT;
		this.lamps = lamps;
		this.extendedLamps = extendedLamps;
		this.variant = variant;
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

	public static <T extends ConfigurableSignalEntity> RenderConfigurableSignalLight<T> victorian(Argument dispatcher, BlockVictorianSignal.Variant variant) {
		final int rotations = variant.offset ? 4 : 1;
		final Lamp[][] compact = new Lamp[rotations][];
		final Lamp[][] tall = new Lamp[rotations][];
		for (int rotation = 0; rotation < rotations; rotation++) {
			compact[rotation] = victorianLamps(false, variant, rotation);
			tall[rotation] = victorianLamps(true, variant, rotation);
		}
		return new RenderConfigurableSignalLight<>(dispatcher, 16, VR_LENS, compact, tall, variant);
	}

	private static Lamp[] victorianLamps(boolean tall, BlockVictorianSignal.Variant variant, int rotation) {
		// Both mounting directions draw relative to the upper cell. Local negative X is the viewer's right.
		final float upperX = -variant.headOffset(tall, true, rotation);
		final float lowerX = -variant.headOffset(tall, false, rotation);
		final float depth = tall ? TALL_VR_LENS_DEPTH : COMPACT_VR_LENS_DEPTH;
		final float diameter = tall ? 2.875F : 1.8125F;
		final float smallDiameter = tall ? 1.03125F : 0.9375F;
		final Lamp upper = new Lamp(upperX, tall ? 9.5F : 12.5625F, diameter, depth);
		final Lamp lower = new Lamp(lowerX, tall ? 9.5F - 16 : 5.625F, variant.hasSmallLowerHead() ? smallDiameter : diameter, depth);
		return variant.hasCaution()
				? new Lamp[]{upper, lower, new Lamp(0, tall ? 1.375F - 16 : 1.125F, smallDiameter, depth)}
				: new Lamp[]{upper, lower};
	}

	private Lamp[] getLamps(BlockState state) {
		final Lamp[][] layouts = extendedLamps != null && BlockVictorianSignal.isExtended(state) ? extendedLamps : lamps;
		return layouts.length == 1 ? layouts[0] : layouts[Math.floorMod(Math.round(BlockVictorianSignal.getAngle(state) / 22.5F), layouts.length)];
	}

	@Override
	protected int getRenderYOffset(BlockState state) {
		return variant != null && variant.extendsUp && BlockVictorianSignal.isExtended(state) ? variant.extensionCount() : 0;
	}

	@Override
	public boolean rendersOutsideBoundingBox2(T entity) {
		return extendedLamps != null && BlockVictorianSignal.isExtended(entity.getCachedState2());
	}

	@Override
	protected void render(StoredMatrixTransformations transformations, T entity, float tickDelta, int occupiedAspect, boolean isBackSide) {
		final SignalLightDisplay display = entity.getLightDisplay(isBackSide);
		// The rotated housing shares the entity batch. Write the LED depth
		// so a later flush of that batch cannot paint over the lit disk.
		final QueuedRenderLayer lampsLayer = variant != null && BlockVictorianSignal.isAligned(entity.getCachedState2()) ? QueuedRenderLayer.LIGHT_2 : layer;
		if (variant != null && variant.hasIndicators() && BlockVictorianSignal.isExtended(entity.getCachedState2())) {
			final String left = display.getLeftDisplay();
			final String right = display.getRightDisplay();
			if (!left.isEmpty() || !right.isEmpty()) {
				MainRenderer.scheduleRender(VR_GLYPHS, false, lampsLayer, (graphics, offset) -> {
					transformations.transform(graphics, offset);
					drawIndicator(graphics, left, INDICATOR_CENTER_X);
					drawIndicator(graphics, right, -INDICATOR_CENTER_X);
					graphics.pop();
				});
			}
		}
		if (!display.hasLitLamp()) return;

		final Lamp[] visibleLamps = getLamps(entity.getCachedState2());
		MainRenderer.scheduleRender(texture, false, lampsLayer, (graphics, offset) -> {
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

	private static void drawIndicator(GraphicsHolder graphics, String text, float center) {
		if (text.isEmpty()) return;
		final boolean arrow = text.charAt(0) >= '\u2190';
		final float glyphAspect = arrow ? 1 : text.length() == 1 ? 5 / 7F : 0.58F;
		final float gapAspect = 0.12F;
		final float rowAspect = text.length() * glyphAspect + (text.length() - 1) * gapAspect;
		// Inscribe the whole row in the disk, keeping the gap between adjacent digits inside the same bound.
		final float height = (float) (INDICATOR_CONTENT_DIAMETER / Math.hypot(rowAspect, 1));
		final float width = height * glyphAspect;
		final float y = 12.25F - 32; // Relative to the upper head.
		final float z = -3.27F / 16; // Immediately in front of the glass.
		for (int i = 0; i < text.length(); i++) {
			final int glyph = GLYPHS.indexOf(text.charAt(i));
			if (glyph < 0) continue;
			// Select the LED matrix within its padded 32-pixel atlas cell.
			final int u = (glyph % 16) * 32 + (arrow ? 3 : 6);
			final int v = (glyph / 16) * 32 + (arrow ? 3 : 2);
			final float x = center + height * (rowAspect / 2 - i * (glyphAspect + gapAspect));
			// The viewer reads towards negative local X. The mapping assigns V2 to the upper edge.
			IDrawing.drawTexture(graphics, (x - width) / 16, (y - height / 2) / 16, z, x / 16, (y + height / 2) / 16, z,
					(u + (arrow ? 27 : 20)) / 512F, (v + (arrow ? 27 : 28)) / 256F, u / 512F, v / 256F, Direction.UP, -1, GraphicsHolder.getDefaultLight());
		}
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
