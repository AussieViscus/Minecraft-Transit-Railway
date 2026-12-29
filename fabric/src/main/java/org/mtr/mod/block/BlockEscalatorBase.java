package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mod.Items;

import javax.annotation.Nonnull;

public abstract class BlockEscalatorBase extends BlockExtension implements IBlock, DirectionHelper {

	public static final EnumProperty<EnumEscalatorOrientation> ORIENTATION = EnumProperty.of("orientation", EnumEscalatorOrientation.class);

	protected BlockEscalatorBase() {
		super(org.mtr.mod.Blocks.createDefaultBlockSettings(true).nonOpaque());
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighborState, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		if (getSideDirection(state) == direction && !neighborState.isOf(new Block(this))) {
			return Blocks.getAirMapped().getDefaultState();
		} else {
			return state.with(new Property<>(ORIENTATION.data), getOrientation(BlockView.cast(world), pos, state));
		}
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return super.getOutlineShape2(state, world, pos, context);
	}

	@Nonnull
	@Override
	public VoxelShape getCollisionShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		// Minecraft can cache collision shapes against an empty view.
		// Use the state established by the neighbour update for that cache.
		final EnumEscalatorOrientation orientation = IBlock.getStatePropertySafe(state, ORIENTATION);

		if (orientation == EnumEscalatorOrientation.SLOPE || orientation == EnumEscalatorOrientation.TRANSITION_TOP) {
			return VoxelShapes.union(Block.createCuboidShape(0, 0, 0, 16, 8, 16), IBlock.getVoxelShapeByDirection(0, 8, 0, 16, 15, 8, IBlock.getStatePropertySafe(state, FACING)));
		} else {
			return VoxelShapes.fullCube();
		}
	}

	@Nonnull
	@Override
	public Item asItem2() {
		return Items.ESCALATOR.get();
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView world, BlockPos pos, BlockState state) {
		return new ItemStack(new ItemConvertible(asItem2().data));
	}

	protected final EnumEscalatorOrientation getOrientation(BlockView world, BlockPos pos, BlockState state) {
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);

		final BlockPos posAhead = pos.offset(facing);
		final BlockPos posBehind = pos.offset(facing, -1);

		final boolean isAhead = isBlock(world, posAhead, state);
		final boolean isAheadUp = isBlock(world, posAhead.up(), state);

		final boolean isBehind = isBlock(world, posBehind, state);
		final boolean isBehindDown = isBlock(world, posBehind.down(), state);

		// Test the pavement at the open end of a landing, never a parallel
		// platform beside a slope. Both halves use the same step-level datum.
		final BlockPos step = this instanceof BlockEscalatorSide ? pos.down() : pos;
		if (!isBehind && !isBehindDown) {
			final BlockState paving = world.getBlockState(step.offset(facing.getOpposite()));
			if (paving.getBlock().data instanceof BlockVictorianPlatform) {
				return BlockVictorianPlatform.upper(paving) ? EnumEscalatorOrientation.LOW_BOTTOM : EnumEscalatorOrientation.HIGH_BOTTOM;
			}
		}
		if (!isAhead && !isAheadUp) {
			final BlockState paving = world.getBlockState(step.offset(facing));
			if (paving.getBlock().data instanceof BlockVictorianPlatform) {
				return BlockVictorianPlatform.upper(paving) ? EnumEscalatorOrientation.LOW_TOP : EnumEscalatorOrientation.HIGH_TOP;
			}
		}

		if (isAhead && isBehind) {
			return EnumEscalatorOrientation.FLAT;
		} else if (isAheadUp && isBehindDown) {
			return EnumEscalatorOrientation.SLOPE;
		} else if (isAheadUp && isBehind) {
			return EnumEscalatorOrientation.TRANSITION_BOTTOM;
		} else if (isAhead && isBehindDown) {
			return EnumEscalatorOrientation.TRANSITION_TOP;
		} else if (isBehind) {
			return EnumEscalatorOrientation.LANDING_TOP;
		} else {
			return EnumEscalatorOrientation.LANDING_BOTTOM;
		}
	}

	private Direction getSideDirection(BlockState state) {
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		return IBlock.getStatePropertySafe(state, SIDE) == EnumSide.RIGHT ? facing.rotateYCounterclockwise() : facing.rotateYClockwise();
	}

	private static boolean isBlock(BlockView world, BlockPos blockPos, BlockState checkState) {
		try {
			return checkState.isOf(world.getBlockState(blockPos).getBlock());
		} catch (Exception ignored) {
			return false;
		}
	}

	public enum EnumEscalatorOrientation implements StringIdentifiable {

		LANDING_BOTTOM("landing_bottom"), LANDING_TOP("landing_top"), FLAT("flat"), SLOPE("slope"), TRANSITION_BOTTOM("transition_bottom"), TRANSITION_TOP("transition_top"),
		HIGH_BOTTOM("high_bottom"), HIGH_TOP("high_top"), LOW_BOTTOM("low_bottom"), LOW_TOP("low_top");

		boolean raised() {
			return this == HIGH_BOTTOM || this == HIGH_TOP;
		}

		boolean lowered() {
			return this == LOW_BOTTOM || this == LOW_TOP;
		}

		boolean bottom() {
			return this == HIGH_BOTTOM || this == LOW_BOTTOM || this == LANDING_BOTTOM;
		}

		boolean top() {
			return this == HIGH_TOP || this == LOW_TOP || this == LANDING_TOP;
		}

		/** Four comb plates in the upper (raised) or lower (recessed)
		 * cell. The outer plate is precisely flush with the VR platform. */
		VoxelShape landing(Direction facing) {
			final Direction out = bottom() ? facing.getOpposite() : facing;
			final double inner = raised() ? 0 : 16;
			VoxelShape shape = VoxelShapes.empty();
			for (int i = 0; i < 4; i++) {
				final double height = BlockVictorianPlatform.TOP + (inner - BlockVictorianPlatform.TOP) * i / 3;
				if (height > 0) shape = VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(0, 0, i * 4, 16, height, i * 4 + 4, out));
			}
			return shape;
		}
		private final String name;

		EnumEscalatorOrientation(String nameIn) {
			name = nameIn;
		}

		@Nonnull
		@Override
		public String asString2() {
			return name;
		}
	}
}
