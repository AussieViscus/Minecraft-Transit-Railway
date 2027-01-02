package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.overhead.OverheadSupport.Section;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** Non-inventory targets for picking the tall structure at any height, and
 * mounting working signals directly on the truss. Never claims any rail cell. */
public final class BlockOverheadSection extends BlockExtension {

	private static final IntegerProperty PART = IntegerProperty.of("part", 0, Section.LAST);
	private static final BooleanProperty TOP = BooleanProperty.of("top");
	private static final BooleanProperty BOTTOM = BooleanProperty.of("bottom");
	private static final VoxelShape BEAM = Block.createCuboidShape(0, 0, 0, 16, 16, 16);
	private static final VoxelShape POST = Block.createCuboidShape(5, 0, 5, 11, 16, 11);

	public BlockOverheadSection() {
		super(Blocks.createDefaultBlockSettings(true).dynamicBounds().nonOpaque());
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(PART);
		properties.add(TOP);
		properties.add(BOTTOM);
	}

	static BlockState state(World world, BlockPos pos, int part) {
		final boolean beam = part >= Section.CORNER;
		return Blocks.OVERHEAD_SECTION.get().getDefaultState().with(new Property<>(PART.data), part)
				.with(new Property<>(TOP.data), beam && socket(world.getBlockState(pos.up())))
				.with(new Property<>(BOTTOM.data), beam && socket(world.getBlockState(pos.down())));
	}

	static boolean matches(BlockState state, int part) {
		return state.getBlock().data instanceof BlockOverheadSection && IBlock.getStatePropertySafe(state, PART) == part;
	}

	public static boolean hasTopMount(BlockState state) {
		return state.getBlock().data instanceof BlockOverheadSection && IBlock.getStatePropertySafe(state, TOP);
	}

	public static boolean hasBottomMount(BlockState state) {
		return state.getBlock().data instanceof BlockOverheadSection && IBlock.getStatePropertySafe(state, BOTTOM);
	}

	static boolean isBeam(BlockState state) {
		return state.getBlock().data instanceof BlockOverheadSection && IBlock.getStatePropertySafe(state, PART) >= Section.CORNER;
	}

	/** Search at rail level on a face bracket, a wall or a continuous
	 * vertical stack touching a portal. Keep the signal's own X/Z. */
	static BlockPos signalOrigin(World world, BlockPos pos) {
		if (world.getBlockState(pos).getBlock().data instanceof BlockSignalBase) {
			final BlockEntity entity = world.getBlockEntity(pos);
			if (entity != null && entity.data instanceof BlockSignalBase.BlockEntityBase) {
				final SignalMount mount = ((BlockSignalBase.BlockEntityBase) entity.data).mount(world);
				if (mount != null) return pos.up(mount.trackY - pos.getY());
			}
		}
		final BlockPos beam = beamInColumn(world, pos);
		if (beam == null) return pos;
		final BlockPos foot = root(new BlockView(world.data), beam);
		return beam.down(foot == null ? OverheadSupport.BEAM : beam.getY() - foot.getY());
	}

	@Nullable
	static BlockPos beamInColumn(World world, BlockPos pos) {
		for (int direction = 1; direction >= -1; direction -= 2) {
			for (int distance = 1; distance <= OverheadSupport.LEGACY_BEAM; distance++) {
				final BlockPos cell = pos.up(direction * distance);
				final BlockState state = world.getBlockState(cell);
				if (isBeam(state)) return cell;
				if (!socket(state)) break;
			}
		}
		return null;
	}

	static boolean socket(BlockState state) {
		return state.isOf(Blocks.SIGNAL_POLE.get()) || state.getBlock().data instanceof BlockSignalBase ||
				state.getBlock().data instanceof BlockVictorianSignalExtension;
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		if (isBeam(state) && (direction == Direction.UP || direction == Direction.DOWN)) {
			return state.with(new Property<>(direction == Direction.UP ? TOP.data : BOTTOM.data), socket(neighbor));
		}
		return super.getStateForNeighborUpdate2(state, direction, neighbor, world, pos, neighborPos);
	}

	@Nullable
	public static BlockPos root(BlockView view, BlockPos pos) {
		return root(view, pos, view.getBlockState(pos));
	}

	@Nullable
	private static BlockPos root(BlockView view, BlockPos pos, BlockState state) {
		BlockPos cursor = pos;
		BlockState current = state;
		// Longer than the two posts plus the longest diagonal row of truss cells.
		for (int i = 0; i < 72; i++) {
			if (current.getBlock().data instanceof BlockOverhead) return cursor;
			if (!(current.getBlock().data instanceof BlockOverheadSection)) return null;
			final int part = IBlock.getStatePropertySafe(current, PART);
			cursor = Init.positionToBlockPos(Section.parent(Init.blockPosToPosition(cursor), part));
			current = view.getBlockState(cursor);
		}
		return null;
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		if (!world.isClient() && !replacement.isOf(new Block(this))) {
			final BlockPos root = root(new BlockView(world.data), pos, state);
			if (root != null) {
				final BlockOverhead.BlockEntity owner = BlockOverhead.get(world, root);
				if (owner != null) {
					for (Section section : owner.support().sections()) {
						if (section.position.equals(Init.blockPosToPosition(pos)) && matches(state, section.part)) {
							world.removeBlock(root, false);
							break;
						}
					}
				}
			}
		}
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView view, BlockPos pos, BlockState state) {
		final BlockPos root = root(view, pos);
		if (root != null) return new ItemStack(new ItemConvertible(view.getBlockState(root).getBlock().data));
		return super.getPickStack2(view, pos, state);
	}

	// Dynamic selection shapes can look across a chunk boundary. The light
	// worker must never resolve a support or load a chunk to test opacity.
	@Override
	public boolean isTranslucent2(BlockState state, BlockView world, BlockPos pos) {
		return true;
	}

	// Open steelwork hides no adjacent face. Chunk meshes have only a
	// local block view, which may not include the root of a wide truss.
	@Nonnull
	@Override
	public VoxelShape getCullingShape2(BlockState state, BlockView view, BlockPos pos) {
		return VoxelShapes.empty();
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView view, BlockPos pos, ShapeContext context) {
		if (isBeam(state)) return BEAM;
		final BlockPos root = root(view, pos);
		if (root == null) return POST;
		final BlockEntity entity = view.getBlockEntity(root);
		if (entity == null || !(entity.data instanceof BlockOverhead.BlockEntity)) return POST;
		final OverheadSupport support = ((BlockOverhead.BlockEntity) entity.data).support();
		final boolean far = matches(state, Section.UP);
		final double x = (support.foot.x + (far ? support.width() * support.dx : 0) - pos.getX()) * 16;
		final double z = (support.foot.z + (far ? support.width() * support.dz : 0) - pos.getZ()) * 16;
		final double half = pos.getY() == root.getY() ? 5 : 3;
		return Block.createCuboidShape(x - half, 0, z - half, x + half, 16, z + half);
	}
}
