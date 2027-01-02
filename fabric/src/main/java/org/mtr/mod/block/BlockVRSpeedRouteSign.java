package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.data.VRSpeedRouteSignText;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketOpenBlockEntityScreen;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

public final class BlockVRSpeedRouteSign extends BlockTracksideBoard implements BlockWithEntity {

	public static final int RENDER_DISTANCE = 192;
	private final VoxelShape[] posts = new VoxelShape[8];
	private final VoxelShape[] panels = new VoxelShape[8];

	public BlockVRSpeedRouteSign(BlockSettings settings) {
		super(settings);
		// Opposite faces share a footprint. Keep the gap between the two posts clear.
		for (int i = 0; i < posts.length; i++) {
			final double angle = Math.toRadians(i * 22.5);
			posts[i] = VoxelShapes.union(span(angle, -5.5, 0.5, 0.5), span(angle, 5.5, 0.5, 0.5));
			// Short spans follow the thin panel on diagonals instead of filling the block.
			panels[i] = VoxelShapes.empty();
			for (int x = -7; x <= 7; x += 2) {
				panels[i] = VoxelShapes.union(panels[i], span(angle, x, 1, 0.875));
			}
		}
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return (upper(state) ? panels : posts)[IBlock.getStatePropertySafe(state, ROTATION) % 8];
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TranslationProvider.TOOLTIP_MTR_VR_SPEED_ROUTE_SIGN.getMutableText().formatted(TextFormatting.GRAY));
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		return IBlock.checkHoldingBrush(world, player, () -> {
			final BlockPos top = upper(state) ? pos : pos.up();
			if (world.canPlayerModifyAt(player, top) && world.getBlockState(top).data == half(state, DoubleBlockHalf.UPPER).data) {
				Init.REGISTRY.sendPacketToClient(ServerPlayerEntity.cast(player), new PacketOpenBlockEntityScreen(top));
			}
		});
	}

	@Nullable
	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return upper(state) ? new BlockEntity(pos, state) : null;
	}

	public static final class BlockEntity extends BlockEntityExtension {

		private String text = VRSpeedRouteSignText.DEFAULT;

		public BlockEntity(BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VR_SPEED_ROUTE_SIGN.get(), pos, state);
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			text = VRSpeedRouteSignText.read(tag);
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			VRSpeedRouteSignText.write(tag, text);
		}

		public String getText() {
			return text;
		}

		public void setText(String text) {
			if (VRSpeedRouteSignText.isValid(text) && !this.text.equals(text)) {
				this.text = text;
				markDirty2();
			}
		}

		@Override
		public double getRenderDistance2() {
			return RENDER_DISTANCE * RENDER_DISTANCE;
		}
	}
}
