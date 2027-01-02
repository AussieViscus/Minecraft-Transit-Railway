package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** A visual boundary marker. Authority comes exclusively from the rails and siding. */
public final class BlockCbtcSign extends BlockTracksideBoard {
	private final VoxelShape post = VoxelShapes.union(Block.createCuboidShape(7.2, 0, 7.2, 8.8, 16, 8.8), Block.createCuboidShape(6, 0, 6, 10, 1.5, 10));
	private final VoxelShape[] panels = new VoxelShape[16];

	public BlockCbtcSign(BlockSettings settings) {
		super(settings);
		for (int i = 0; i < panels.length; i++) {
			final double yaw = Math.toRadians(i * 22.5);
			final double sin = Math.sin(yaw), cos = Math.cos(yaw);
			VoxelShape shape = Block.createCuboidShape(7.2, 0, 7.2, 8.8, 14, 8.8);
			for (int x = -6; x <= 6; x += 2) {
				final double cx = 8 + x * cos + 1.25 * sin, cz = 8 + x * sin - 1.25 * cos;
				final double dx = Math.abs(cos) + 0.35 * Math.abs(sin), dz = Math.abs(sin) + 0.35 * Math.abs(cos);
				shape = VoxelShapes.union(shape, Block.createCuboidShape(cx - dx, 8.75, cz - dz, cx + dx, 15.75, cz + dz));
			}
			panels[i] = shape;
		}
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return upper(state) ? panels[IBlock.getStatePropertySafe(state, ROTATION)] : post;
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable("tooltip.mtr.cbtc_sign").formatted(TextFormatting.GRAY));
	}
}
