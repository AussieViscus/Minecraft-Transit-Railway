package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance.Layout;

import javax.annotation.Nonnull;

public final class BlockVictorianSignal extends BlockSignalLightBase {

	private final Variant variant;
	private final VoxelShape[] outlines = new VoxelShape[16];

	public BlockVictorianSignal(BlockSettings settings, Variant variant) {
		super(settings, variant.offset ? 2 : 4, 16);
		this.variant = variant;
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final float angle = getAngle(state);
		final int index = Math.floorMod(Math.round(angle / 22.5F), outlines.length);
		if (outlines[index] == null) {
			final double sin = Math.sin(Math.toRadians(angle));
			final double cos = Math.cos(Math.toRadians(angle));
			final VoxelShape body = super.getOutlineShape2(state, world, pos, context);
			final VoxelShape front = VoxelShapes.union(body, headOutline(sin, cos));
			outlines[index] = variant.doubleSided ? VoxelShapes.union(front, headOutline(-sin, -cos)) : front;
		}
		return outlines[index];
	}

	private VoxelShape headOutline(double sin, double cos) {
		// The targets and visors project from the edge of the pole (2 px) to the lip (7 px).
		final double halfWidth = variant.offset ? 5.625 : 3.375;
		final double x = 8 + 4.5 * sin;
		final double z = 8 - 4.5 * cos;
		final double halfX = halfWidth * Math.abs(cos) + 2.5 * Math.abs(sin);
		final double halfZ = halfWidth * Math.abs(sin) + 2.5 * Math.abs(cos);
		return Block.createCuboidShape(
				Math.max(0, x - halfX), variant.hasCaution() ? 0.125 : 2.25, Math.max(0, z - halfZ),
				Math.min(16, x + halfX), 15.9375, Math.min(16, z + halfZ)
		);
	}

	@Nonnull
	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new BlockEntity(variant, pos, state);
	}

	public static final class BlockEntity extends ConfigurableSignalEntity {

		public BlockEntity(Variant variant, BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VICTORIAN_SIGNALS.get(variant).get(), variant.doubleSided, variant.layout, pos, state);
		}
	}

	public enum Variant {
		CENTERED(Layout.TWO, false, false),
		CENTERED_DOUBLE(Layout.TWO, false, true),
		OFFSET(Layout.TWO, true, false),
		OFFSET_DOUBLE(Layout.TWO, true, true),
		CAUTION_CENTERED(Layout.VR_CAUTION, false, false),
		CAUTION_CENTERED_DOUBLE(Layout.VR_CAUTION, false, true),
		CAUTION_OFFSET(Layout.VR_CAUTION, true, false),
		CAUTION_OFFSET_DOUBLE(Layout.VR_CAUTION, true, true);

		public final Identifier identifier;
		public final boolean offset;
		private final boolean doubleSided;
		private final Layout layout;

		Variant(Layout layout, boolean offset, boolean doubleSided) {
			this.layout = layout;
			this.offset = offset;
			this.doubleSided = doubleSided;
			identifier = new Identifier(Init.MOD_ID, "signal_light_vr_2_aspect_" + (hasCaution() ? "caution_" : "") + (offset ? "offset" : "centered") + (doubleSided ? "_2" : "_1"));
		}

		public boolean hasCaution() {
			return layout == Layout.VR_CAUTION;
		}
	}
}
