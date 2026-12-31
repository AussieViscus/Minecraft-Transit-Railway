package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Blocks;

import javax.annotation.Nonnull;
import java.util.List;

public final class BlockVictorianSignalExtension extends BlockExtension implements DirectionHelper {

	public static final EnumProperty<BlockVictorianSignal.Variant> VARIANT = EnumProperty.of("variant", BlockVictorianSignal.Variant.class);
	private static final BooleanProperty FAR = BooleanProperty.of("far");

	public BlockVictorianSignalExtension(BlockSettings settings) {
		super(settings.dynamicBounds());
		setDefaultState2(getDefaultState2().with(new Property<>(FAR.data), false).with(new Property<>(BlockVictorianSignal.SHORT_POLE.data), false)
				.with(new Property<>(BlockSignalBase.ALIGNED.data), false));
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		super.addBlockProperties(properties);
		properties.add(VARIANT);
		properties.add(FAR);
		properties.add(BlockVictorianSignal.SHORT_POLE);
		properties.add(FACING);
		properties.add(BlockSignalBase.IS_22_5);
		properties.add(BlockSignalBase.IS_45);
		properties.add(BlockSignalBase.ALIGNED);
	}

	@Nonnull
	@Override
	public BlockRenderType getRenderType2(BlockState state) {
		return BlockSignalBase.isAligned(state) ? BlockRenderType.getInvisibleMapped() : BlockRenderType.getModelMapped();
	}

	static BlockState stateFor(BlockVictorianSignal.Variant variant, BlockState root, int distance) {
		final BlockState state = Blocks.VICTORIAN_SIGNAL_EXTENSION.get().getDefaultState()
				.with(new Property<>(VARIANT.data), variant)
				.with(new Property<>(FAR.data), distance == 2);
		return withOrientation(state, root);
	}

	private static BlockState withOrientation(BlockState state, BlockState source) {
		return state.with(new Property<>(FACING.data), IBlock.getStatePropertySafe(source, FACING).data)
				.with(new Property<>(BlockSignalBase.ALIGNED.data), BlockSignalBase.isAligned(source))
				.with(new Property<>(BlockSignalBase.IS_22_5.data), IBlock.getStatePropertySafe(source, BlockSignalBase.IS_22_5))
				.with(new Property<>(BlockSignalBase.IS_45.data), IBlock.getStatePropertySafe(source, BlockSignalBase.IS_45));
	}

	private static int distance(BlockState state) {
		return IBlock.getStatePropertySafe(state, FAR) ? 2 : 1;
	}

	public static boolean matches(BlockState state, BlockVictorianSignal.Variant variant, int distance) {
		return state.getBlock().data instanceof BlockVictorianSignalExtension && IBlock.getStatePropertySafe(state, VARIANT) == variant && distance(state) == distance;
	}

	private static boolean hasRoot(BlockState state, BlockVictorianSignal.Variant variant) {
		return state.getBlock().data instanceof BlockVictorianSignal && ((BlockVictorianSignal) state.getBlock().data).variant == variant && BlockVictorianSignal.isExtended(state);
	}

	public static BlockPos getRootPos(World world, BlockPos pos) {
		final BlockState state = world.getBlockState(pos);
		if (state.getBlock().data instanceof BlockVictorianSignalExtension) {
			final BlockVictorianSignal.Variant variant = IBlock.getStatePropertySafe(state, VARIANT);
			final BlockPos root = pos.offset(variant.extensionDirection().getOpposite(), distance(state));
			if (hasRoot(world.getBlockState(root), variant)) return root;
		}
		return pos;
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		final BlockVictorianSignal.Variant variant = IBlock.getStatePropertySafe(state, VARIANT);
		final int distance = distance(state);
		if (direction == variant.extensionDirection().getOpposite() && (distance == 1 ? hasRoot(neighbor, variant) : matches(neighbor, variant, 1))) {
			return withOrientation(state, neighbor);
		}
		if (distance == variant.extensionCount() && direction == variant.extensionDirection()) {
			return BlockVictorianSignal.withPoleContact(state, direction, neighbor, new BlockView(world.data), neighborPos);
		}
		return super.getStateForNeighborUpdate2(state, direction, neighbor, world, pos, neighborPos);
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		final BlockVictorianSignal.Variant variant = IBlock.getStatePropertySafe(state, VARIANT);
		final int distance = distance(state);
		if (!world.isClient() && !matches(replacement, variant, distance)) {
			final BlockPos root = pos.offset(variant.extensionDirection().getOpposite(), distance);
			final BlockState rootState = world.getBlockState(root);
			// Ordinary neighbor notifications clean up immediately. Also cover replacements that suppress notifications.
			if (hasRoot(rootState, variant)) scheduleBlockTick(world, root, rootState.getBlock(), 1);
		}
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}

	@Override
	public void onBlockAdded2(BlockState state, World world, BlockPos pos, BlockState previous, boolean moved) {
		super.onBlockAdded2(state, world, pos, previous, moved);
		if (!world.isClient() && !previous.isOf(new Block(this))) scheduleBlockTick(world, pos, new Block(this), 1);
	}

	@Override
	public void scheduledTick2(BlockState state, ServerWorld world, BlockPos pos, Random random) {
		final BlockVictorianSignal.Variant variant = IBlock.getStatePropertySafe(state, VARIANT);
		final int distance = distance(state);
		if (distance > variant.extensionCount() || !hasRoot(world.getBlockState(pos.offset(variant.extensionDirection().getOpposite(), distance)), variant)) world.removeBlock(pos, false);
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		final BlockPos root = getRootPos(world, pos);
		final BlockState rootState = world.getBlockState(root);
		return rootState.getBlock().data instanceof BlockVictorianSignal ? ((BlockVictorianSignal) rootState.getBlock().data).onUse2(rootState, world, root, player, hand, hit) : ActionResult.PASS;
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView world, BlockPos pos, BlockState state) {
		return IBlock.getStatePropertySafe(state, VARIANT).getItemStack();
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final BlockVictorianSignal.Variant variant = IBlock.getStatePropertySafe(state, VARIANT);
		return variant.sectionOutline(state, world, pos, Math.min(distance(state), variant.extensionCount()));
	}
}
