package org.mtr.mod.block;

import org.mtr.core.data.Vehicle;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.Items;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.structure.HcmtDoors;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

/** A fixed pane occupies one column. A pair of sliders and both jambs
 * occupy three columns with a single moving part at the bottom centre. */
public class BlockMetroScreen extends BlockExtension implements IBlock, DirectionHelper {
	public static final IntegerProperty SHIFT = IntegerProperty.of("shift", 0, 16);
	public static final double SILL = BlockVictorianPlatform.HEIGHT - 2;
	public static final double HEADER = 1.94;

	public BlockMetroScreen() {
		super(Blocks.createDefaultBlockSettings(true).dynamicBounds().nonOpaque());
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(FACING);
		if (this instanceof Door) properties.add(SHIFT);
		else {
			properties.add(THIRD);
			properties.add(SIDE_EXTENDED);
		}
	}

	static BlockState state(Direction facing, EnumSide side, int row, int shift) {
		if (side == EnumSide.MIDDLE && row == 0) {
			return Blocks.VR_METRO_DOOR.get().getDefaultState().with(new Property<>(FACING.data), facing.data)
					.with(new Property<>(SHIFT.data), shift + 8);
		}
		return Blocks.VR_METRO_GLASS.get().getDefaultState().with(new Property<>(FACING.data), facing.data)
				.with(new Property<>(THIRD.data), EnumThird.values()[row]).with(new Property<>(SIDE_EXTENDED.data), side);
	}

	private static EnumSide side(BlockState state) {
		return state.getBlock().data instanceof Door ? EnumSide.MIDDLE : IBlock.getStatePropertySafe(state, SIDE_EXTENDED);
	}

	private static int row(BlockState state) {
		return state.getBlock().data instanceof Door ? 0 : IBlock.getStatePropertySafe(state, THIRD).ordinal();
	}

	private static int column(EnumSide side) {
		return side == EnumSide.LEFT ? -1 : side == EnumSide.RIGHT ? 1 : 0;
	}

	public static double shift(BlockState state) {
		return (IBlock.getStatePropertySafe(state, SHIFT) - 8) / 16D;
	}

	public static BlockPos root(BlockPos pos, BlockState state) {
		return pos.down(row(state)).offset(IBlock.getStatePropertySafe(state, FACING).rotateYClockwise(), -column(side(state)));
	}

	private static boolean matches(BlockState state, Direction facing, int row, EnumSide side) {
		return state.getBlock().data instanceof BlockMetroScreen && IBlock.getStatePropertySafe(state, FACING) == facing &&
				row(state) == row && side(state) == side;
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbour, WorldAccess world, BlockPos pos, BlockPos other) {
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		final int row = row(state);
		final EnumSide side = side(state);
		// Tie the stack to the fractional-height coping and the two jambs
		// to their own centre. A neighbouring window is independent.
		final boolean valid;
		if (direction == Direction.DOWN && row == 0) {
			valid = neighbour.getBlock().data instanceof BlockVictorianPlatform.Edge && BlockVictorianPlatform.upper(neighbour) &&
					IBlock.getStatePropertySafe(neighbour, FACING) == facing;
		} else if (direction == Direction.DOWN || direction == Direction.UP && row < 2) {
			valid = matches(neighbour, facing, row + direction.getOffsetY(), side);
		} else if (side != EnumSide.SINGLE && direction == facing.rotateYClockwise() && side != EnumSide.RIGHT) {
			valid = matches(neighbour, facing, row, side == EnumSide.LEFT ? EnumSide.MIDDLE : EnumSide.RIGHT);
		} else if (side != EnumSide.SINGLE && direction == facing.rotateYCounterclockwise() && side != EnumSide.LEFT) {
			valid = matches(neighbour, facing, row, side == EnumSide.RIGHT ? EnumSide.MIDDLE : EnumSide.LEFT);
		} else valid = true;
		return valid ? state : org.mtr.mapping.holder.Blocks.getAirMapped().getDefaultState();
	}

	@Override
	public void onBreak2(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		IBlock.onBreakCreative(world, player, root(pos, state));
		super.onBreak2(world, pos, state, player);
	}

	@Nonnull
	@Override
	public Item asItem2() {
		return this instanceof Door ? Items.VR_METRO_DOOR.get() : Items.VR_METRO_GLASS.get();
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView world, BlockPos pos, BlockState state) {
		return new ItemStack(new ItemConvertible((side(state) == EnumSide.SINGLE ? Items.VR_METRO_GLASS : Items.VR_METRO_DOOR).get().data));
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		if (row(state) == 2) return IBlock.getVoxelShapeByDirection(0, (HEADER - 2) * 16, 3.5, 16, 25.92, 7.4, IBlock.getStatePropertySafe(state, FACING));
		return IBlock.getVoxelShapeByDirection(0, row(state) == 0 ? SILL * 16 : 0, 4, 16, 16, 7, IBlock.getStatePropertySafe(state, FACING));
	}

	@Nonnull
	@Override
	public VoxelShape getCollisionShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final EnumSide side = side(state);
		final int row = row(state);
		if (side == EnumSide.SINGLE || row == 2) return getOutlineShape2(state, world, pos, context);
		final DoorEntity door = door(world, root(pos, state));
		final double opening = door == null ? 0 : door.opening();
		if (opening <= 0) return getOutlineShape2(state, world, pos, context);
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		final double centre = 0.5 + shift(door.getCachedState2()) - column(side);
		final double bottom = row == 0 ? SILL * 16 : 0;
		VoxelShape shape = row == 0 ? VoxelShapes.empty() : IBlock.getVoxelShapeByDirection(0, (HEADER - 1) * 16, 4, 16, 16, 7, facing);
		if (centre > opening) shape = VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(0, bottom, 4, Math.min(1, centre - opening) * 16, 16, 7, facing));
		if (centre + opening < 1) shape = VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(Math.max(0, centre + opening) * 16, bottom, 4, 16, 16, 7, facing));
		return shape;
	}

	@Nullable
	public static DoorEntity door(BlockView world, BlockPos pos) {
		final BlockEntity entity = world.getBlockEntity(pos);
		return entity != null && entity.data instanceof DoorEntity ? (DoorEntity) entity.data : null;
	}

	/** Use the same alignment checks for the resource pack's actual door
	 * boxes on the client and the simulator's projections on the server. */
	@Nullable
	public static DoorEntity match(World world, double trackX, double trackZ, double x, double sill, double z) {
		final BlockPos hit = Init.newBlockPos(x, sill + 1, z);
		if (!world.isChunkLoaded(hit.getX() >> 4, hit.getZ() >> 4)) return null;
		final BlockState state = world.getBlockState(hit);
		if (!(state.getBlock().data instanceof BlockMetroScreen)) return null;
		final BlockPos pos = root(hit, state);
		if (!world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) return null;
		final DoorEntity entity = door(new BlockView(world.data), pos);
		if (entity == null) return null;
		final BlockState anchor = entity.getCachedState2();
		final Direction facing = IBlock.getStatePropertySafe(anchor, FACING);
		final Direction right = facing.rotateYClockwise();
		final double centreX = pos.getX() + 0.5, centreZ = pos.getZ() + 0.5;
		final double track = (trackX - centreX) * facing.getOffsetX() + (trackZ - centreZ) * facing.getOffsetZ();
		final double along = (x - centreX) * right.getOffsetX() + (z - centreZ) * right.getOffsetZ();
		// A manually placed door is centred on the nearest whole column.
		return Math.abs(track - 2) <= 0.15 && Math.abs(sill - pos.getY() - SILL) <= 0.1 &&
				Math.abs(along - shift(anchor)) <= 0.55 ? entity : null;
	}

	public static final class Door extends BlockMetroScreen implements BlockWithEntity {
		@Nonnull
		@Override
		public BlockEntityExtension createBlockEntity(BlockPos pos, BlockState state) {
			return new DoorEntity(pos, state);
		}
	}

	public static final class DoorEntity extends BlockEntityExtension {
		private static final int SAMPLE_INTERVAL = 2;
		private long lastUpdate;
		private double opening, serverProgress;

		public DoorEntity(BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VR_METRO_DOOR.get(), pos, state);
		}

		@Override
		public void blockEntityTick() {
			final World world = getWorld2();
			if (world == null || world.isClient() || world.getTime() % SAMPLE_INTERVAL != 0) return;
			final SignalNetwork network = Init.getSignalNetwork(world);
			final MinecraftServer server = world.getServer();
			if (network == null || server == null) return;
			final long tick = world.getTime();
			network.sampleMetroDoors(tick, openings -> server.execute(() -> {
				if (world.getTime() - tick > 2 * SAMPLE_INTERVAL) return;
				for (final HcmtDoors.Opening opening : openings) {
					for (int side = -1; side <= 1; side += 2) {
						final DoorEntity door = match(world, opening.x, opening.z, opening.x + side * 1.625 * opening.acrossX,
								opening.y + BlockVictorianPlatform.HEIGHT, opening.z + side * 1.625 * opening.acrossZ);
						if (door != null) door.serverCommand(opening, world.getTime());
					}
				}
			}));
		}

		private void serverCommand(HcmtDoors.Opening command, long tick) {
			final boolean release = command.release;
			final long elapsed = tick - lastUpdate;
			if (elapsed > 2 * SAMPLE_INTERVAL) serverProgress = 0;
			final double step = Math.min(2 * SAMPLE_INTERVAL, Math.max(0, elapsed)) * 50D / Vehicle.DOOR_MOVE_TIME;
			serverProgress = Math.max(0, Math.min(1, serverProgress + (release ? step : -step)));
			follow(command.fleet.slide(serverProgress, release));
		}

		public void follow(double value) {
			final World world = getWorld2();
			if (world == null) return;
			lastUpdate = world.getTime();
			opening = Math.max(0, Math.min(1, value));
		}

		public double opening() {
			final World world = getWorld2();
			// An unloaded or departing train cannot leave its doors open.
			return world == null || world.getTime() - lastUpdate > 2 * SAMPLE_INTERVAL ? 0 : opening;
		}
	}
}
