package org.mtr.init;

import org.mtr.mapping.holder.BlockEntityType;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.mapper.BlockEntityExtension;

import java.util.Set;

/** The Fabric renderer already requests drawing outside the root block. */
public abstract class OverheadBlockEntityBase extends BlockEntityExtension {

	protected OverheadBlockEntityBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public abstract Set<Long> links();
}
