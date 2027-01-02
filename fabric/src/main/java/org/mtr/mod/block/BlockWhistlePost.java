package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** Normal Victorian whistle board. The brush setting belongs to the track,
 * so this marker can be placed, rotated or removed independently. */
public final class BlockWhistlePost extends BlockTracksideBoard {
	private final VoxelShape post = VoxelShapes.union(Block.createCuboidShape(7, 0, 7, 9, 16, 9), Block.createCuboidShape(6, 0, 6, 10, 2, 10));
	private final VoxelShape[] panels = new VoxelShape[8];

	public BlockWhistlePost(BlockSettings settings) {
		super(settings);
		for (int i = 0; i < panels.length; i++) {
			final double yaw = Math.toRadians(i * 22.5);
			VoxelShape shape = Block.createCuboidShape(7, 0, 7, 9, 9, 9);
			for (int x = -6; x <= 6; x += 2) {
				final double cx = 8 + x * Math.cos(yaw) + Math.sin(yaw);
				final double cz = 8 + x * Math.sin(yaw) - Math.cos(yaw);
				for (int y : new int[]{8 - x, 8 + x}) {
					shape = VoxelShapes.union(shape, Block.createCuboidShape(cx - 1.2, y - 1.8, cz - 1.2, cx + 1.2, y + 1.8, cz + 1.2));
				}
			}
			panels[i] = shape;
		}
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return upper(state) ? panels[IBlock.getStatePropertySafe(state, ROTATION) % 8] : post;
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable("tooltip.mtr.vr_whistle_post").formatted(TextFormatting.GRAY));
	}
}
