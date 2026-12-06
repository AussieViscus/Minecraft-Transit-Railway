package org.mtr.mod.block;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockSettings;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance.Layout;

import javax.annotation.Nonnull;

public final class BlockVictorianSignal extends BlockSignalLightBase {

	private final Variant variant;

	public BlockVictorianSignal(BlockSettings settings, Variant variant) {
		super(settings, variant.offset ? 2 : 4, 16);
		this.variant = variant;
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
