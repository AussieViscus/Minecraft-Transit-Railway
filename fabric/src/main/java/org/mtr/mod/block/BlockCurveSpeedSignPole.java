package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;

import javax.annotation.Nonnull;

public final class BlockCurveSpeedSignPole extends BlockExtension {

	public BlockCurveSpeedSignPole(BlockSettings settings) {
		super(settings);
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return pole(16);
	}

	static VoxelShape pole(double height) {
		return Block.createCuboidShape(7.25, 0, 7.25, 8.75, height, 8.75);
	}
}
