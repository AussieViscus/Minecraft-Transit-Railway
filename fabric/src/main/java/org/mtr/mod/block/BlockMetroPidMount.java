package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.SlabBlockExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Blocks;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** The same three-cell arm can project from a post, either side of a central post, or a wall. */
public final class BlockMetroPidMount extends BlockMetroPidStructure {
	public enum Kind {
		POLE(8, "metro_pid_pole"), ISLAND(20, "metro_pid_frame"), WALL(4, "metro_pid_wall_arm");

		private final int parts;
		private final String id;

		Kind(int parts, String id) {
			this.parts = parts;
			this.id = id;
		}
	}

	private static final IntegerProperty PART = IntegerProperty.of("part", 0, 19);
	private static final IntegerProperty FOOTING = IntegerProperty.of("footing", 0, 2);
	private static final int POLE_CENTRE = 6, TEE = 16, WALL_CENTRE = 2;
	private static final VoxelShape POST = Block.createCuboidShape(6.5, 0, 6.5, 9.5, 16, 9.5);
	private static final VoxelShape[] FEET = {foot(0), foot(-8), foot(BlockVictorianPlatform.TOP - 16)};
	private final Kind kind;

	public BlockMetroPidMount(Kind kind) {
		super(Blocks.createDefaultBlockSettings(true).nonOpaque(), PART, 0, kind.parts);
		this.kind = kind;
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(FACING);
		properties.add(PART);
		properties.add(FOOTING);
	}

	private static VoxelShape foot(double y) {
		return VoxelShapes.union(Block.createCuboidShape(6.5, y, 6.5, 9.5, 16, 9.5), Block.createCuboidShape(4, y, 4, 12, y + 2, 12));
	}

	private static int footing(BlockState below) {
		if (below.getBlock().data instanceof BlockVictorianPlatform && BlockVictorianPlatform.upper(below)) return 2;
		return below.contains(new Property<>(SlabBlockExtension.TYPE)) && SlabBlockExtension.getType(below) == SlabType.BOTTOM ? 1 : 0;
	}

	private boolean isFoot(int part) {
		return kind != Kind.WALL && (part == 0 || part == 12);
	}

	@Override
	BlockState partState(World world, BlockPos pos, BlockState state, int part) {
		return super.partState(world, pos, state, part).with(new Property<>(FOOTING.data), isFoot(part) ? footing(world.getBlockState(pos.down())) : 0);
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbour, WorldAccess world, BlockPos pos, BlockPos other) {
		final int part = IBlock.getStatePropertySafe(state, PART);
		if (kind == Kind.WALL && part == 0 && direction.getOpposite() == IBlock.getStatePropertySafe(state, FACING) &&
				!neighbour.isSideSolidFullSquare(BlockView.cast(world), other, direction.getOpposite())) {
			return org.mtr.mapping.holder.Blocks.getAirMapped().getDefaultState();
		}
		return direction == Direction.DOWN && isFoot(part) ? state.with(new Property<>(FOOTING.data), footing(neighbour)) : state;
	}

	// Keep the old frame's 4..12 elbow, beam and far leg readable in existing saves.
	// New island poles use the same 0..3 mast with one continuous beam (13..19).
	@Override
	boolean placesPart(int part) {
		return kind != Kind.ISLAND || part < 4 || part >= 13;
	}

	@Override
	BlockPos offset(BlockPos pos, Direction along, int part, int step) {
		if (kind == Kind.WALL) return pos.offset(along, step * part);
		if (part >= 13) return pos.offset(along, step * (part - TEE)).up(step * 4);
		final int distance = Math.max(0, Math.min(4, part - 4));
		final int height = Math.min(4, Math.min(part, 12 - part));
		return pos.offset(along, step * distance).up(step * height);
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext ctx) {
		final Direction along = kind == Kind.WALL ? ctx.getSide() : ctx.getPlayerFacing();
		if (kind == Kind.WALL) {
			if (along == Direction.DOWN || along == Direction.UP) return null;
			final BlockPos wall = ctx.getBlockPos().offset(along.getOpposite());
			if (!ctx.getWorld().getBlockState(wall).isSideSolidFullSquare(BlockView.cast(ctx.getWorld()), wall, along)) return null;
		}
		return checkPlacement(ctx, getDefaultState2().with(new Property<>(FACING.data), along.data));
	}

	private boolean isCentre(int part) {
		if (kind == Kind.WALL) return part == WALL_CENTRE;
		return part == POLE_CENTRE || kind == Kind.ISLAND && Math.abs(part - TEE) == 2;
	}

	private static boolean isBeam(BlockState state) {
		return state.getBlock().data instanceof BlockMetroPidMount && ((BlockMetroPidMount) state.getBlock().data).isCentre(IBlock.getStatePropertySafe(state, PART));
	}

	static boolean supports(BlockState state, Direction facing) {
		return isBeam(state) && IBlock.getStatePropertySafe(state, FACING).getAxis() != facing.getAxis();
	}

	@Nullable
	static Direction displayFacing(ItemPlacementContext ctx, BlockPos beam) {
		final BlockState state = ctx.getWorld().getBlockState(beam);
		if (!isBeam(state)) return null;
		final Direction normal = IBlock.getStatePropertySafe(state, FACING).rotateYClockwise();
		final PlayerEntity player = ctx.getPlayer();
		if (player != null) {
			final double side = (player.getX() - beam.getX() - 0.5) * normal.getOffsetX() + (player.getZ() - beam.getZ() - 0.5) * normal.getOffsetZ();
			if (Math.abs(side) > 0.01) return side > 0 ? normal : normal.getOpposite();
		}
		return ctx.getPlayerFacing() == normal ? normal.getOpposite() : normal;
	}

	private int chooseArm(World world, BlockPos base, Direction along, int part, BlockHitResult hit) {
		if (kind == Kind.WALL) return WALL_CENTRE;
		if (kind == Kind.POLE || matches(world.getBlockState(base.up(4)), along, 4)) return POLE_CENTRE;
		// Clicking an arm always targets that arm. A click on the mast can fill the remaining side.
		if (part >= 13 && part != TEE) return part < TEE ? TEE - 2 : TEE + 2;
		final double side = (hit.getPos().getXMapped() - base.getX() - 0.5) * along.getOffsetX() + (hit.getPos().getZMapped() - base.getZ() - 0.5) * along.getOffsetZ();
		final int delta = side < 0 ? -2 : 2;
		return world.getBlockState(offset(base, along, TEE + delta, 1).down()).getBlock().data instanceof BlockMetroPid ? TEE - delta : TEE + delta;
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		final ItemStack stack = player.getStackInHand(hand);
		if (!(Block.getBlockFromItem(stack.getItem()).data instanceof BlockMetroPid)) return ActionResult.PASS;
		if (player.isSpectator()) return ActionResult.FAIL;
		final BlockItem item = BlockItem.cast(stack.getItem());
		final BlockMetroPid board = (BlockMetroPid) item.getBlock().data;
		final Direction along = IBlock.getStatePropertySafe(state, FACING);
		final BlockPos base = origin(pos, state);
		final int centre = chooseArm(world, base, along, IBlock.getStatePropertySafe(state, PART), hit);
		final BlockPos beam = offset(base, along, centre, 1);
		final BlockPos target = board.belowBeam(beam);
		// We already chose the bottom centre. Use a bottom-up placement so a blocked
		// top cell cannot be mistaken for a ceiling click and shift the whole board down.
		final ItemPlacementContext ctx = ItemPlacementContext.offset(new ItemPlacementContext(player, hand, stack, hit), target, Direction.UP);
		if (matches(world.getBlockState(beam), along, centre) && ctx.getBlockPos().asLong() == target.asLong() && player.canPlaceOn(beam.down(), Direction.DOWN, stack)) {
			final ActionResult result = item.place(ctx);
			if (result != ActionResult.FAIL && result != ActionResult.PASS) return result;
		}
		if (!world.isClient()) player.sendMessage(new Text(TextHelper.translatable("gui.mtr.metro_pid_space").data), true);
		return ActionResult.CONSUME;
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
		final int part = IBlock.getStatePropertySafe(state, PART);
		final Direction along = IBlock.getStatePropertySafe(state, FACING);
		final VoxelShape bar = IBlock.getVoxelShapeByDirection(6.5, 3.5, 0, 9.5, 6.5, 16, along);
		if (kind == Kind.WALL) {
			if (part == 0) return VoxelShapes.union(bar, IBlock.getVoxelShapeByDirection(4, 0, 14.5, 12, 10, 16, along));
		} else {
			if (isFoot(part)) return FEET[IBlock.getStatePropertySafe(state, FOOTING)];
			if (part < 4 || part > 8 && part < 12) return POST;
			if (part == TEE) return VoxelShapes.union(bar, Block.createCuboidShape(6, 0, 6, 10, 4, 10));
			if (part == 4 || part == 8) {
				final Direction inward = part == 4 ? along : along.getOpposite();
				return VoxelShapes.union(Block.createCuboidShape(6, 0, 6, 10, 4, 10), IBlock.getVoxelShapeByDirection(6.5, 3.5, 0, 9.5, 6.5, 12, inward));
			}
		}
		if (isCentre(part)) return bar;
		final int z = part == 1 || part == 5 || part == 13 || part == 17 ? 6 : 10;
		return VoxelShapes.union(bar, IBlock.getVoxelShapeByDirection(6.5, 0, z - 1.5, 9.5, 3.5, z + 1.5, along));
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable("tooltip.mtr." + kind.id).formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable("tooltip.mtr.metro_pid_fit").formatted(TextFormatting.DARK_AQUA));
	}
}
