package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Blocks;
import org.mtr.mod.Items;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** Collision, lights and click targets for the continuous span model.
 * One block entity serves many of these ordinary, non-ticking cells. */
public class BlockStructurePart extends BlockExtension implements DirectionHelper {
	// 0..16: fractional deck height above the cell reserved under a rail.
	static final int WALL = 17, ROOF = 18, LIGHT = 19, PARAPET = 20, COLUMN = 21, GIRDER = 22, WALL_LIGHT = 23;
	static final IntegerProperty PART = IntegerProperty.of("part", 0, WALL_LIGHT);
	private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

	public BlockStructurePart() {
		super(Blocks.createDefaultBlockSettings(true, BlockStructurePart::emission).nonOpaque());
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(PART);
		properties.add(FACING);
	}

	private static int emission(BlockState state) {
		final int part = IBlock.getStatePropertySafe(state, PART);
		return part == LIGHT || part == WALL_LIGHT ? 14 : 0;
	}

	public static boolean wall(BlockState state) {
		if (!(state.getBlock().data instanceof BlockStructurePart)) return false;
		final int part = IBlock.getStatePropertySafe(state, PART);
		return part == WALL || part == WALL_LIGHT;
	}

	static boolean deck(BlockState state) {
		if (!(state.getBlock().data instanceof BlockStructurePart)) return false;
		final int part = IBlock.getStatePropertySafe(state, PART);
		return part <= 16 || part == PARAPET;
	}

	// Pick a single owner at a staircase corner. Prefer the outward face
	// of the parapet, but a click on its short return is valid too.
	@Nullable
	static BlockPos deckSide(World world, BlockPos post) {
		BlockPos other = null;
		for (Direction direction : SIDES) {
			final BlockPos neighbour = post.offset(direction);
			final BlockState state = world.getBlockState(neighbour);
			if (!deck(state)) continue;
			if (IBlock.getStatePropertySafe(state, FACING) == direction.getOpposite()) return neighbour;
			other = neighbour;
		}
		return other;
	}

	static BlockState state(boolean anchor, int part, Direction facing) {
		return (anchor ? Blocks.VR_STRUCTURE : Blocks.VR_STRUCTURE_PART).get().getDefaultState()
				.with(new Property<>(PART.data), part).with(new Property<>(FACING.data), facing.data);
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final int part = IBlock.getStatePropertySafe(state, PART);
		final Direction out = IBlock.getStatePropertySafe(state, FACING);
		switch (part) {
			case WALL_LIGHT:
			case WALL: return IBlock.getVoxelShapeByDirection(0, 0, 0, 16, 16, 8, out);
			case PARAPET: return IBlock.getVoxelShapeByDirection(0, 0, 0, 16, 22, 7, out);
			case GIRDER: return VoxelShapes.fullCube();
			case COLUMN: return Block.createCuboidShape(2, 0, 2, 14, 16, 14);
			case ROOF:
			case LIGHT: return Block.createCuboidShape(0, 8, 0, 16, 16, 16);
			default: return Block.createCuboidShape(0, 0, 0, 16, 16 + part, 16);
		}
	}

	@Nonnull
	@Override
	public VoxelShape getCullingShape2(BlockState state, BlockView view, BlockPos pos) {
		return VoxelShapes.empty();
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView world, BlockPos pos, BlockState state) {
		return new ItemStack(new ItemConvertible(Items.VR_STRUCTURE_TOOL.get().data));
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		if (!world.isClient() && !replacement.isOf(new Block(this))) StructureConstruction.broken(world, pos);
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}
}
