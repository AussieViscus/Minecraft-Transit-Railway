package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.data.MetroPid;
import org.mtr.mod.packet.PacketOpenPIDSConfigScreen;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Three cells across, with the only data and renderer at bottom centre. */
public final class BlockMetroPid extends BlockMetroPidStructure implements BlockWithEntity {
	public enum Variant {
		LIMITED(MetroPid.Style.LIMITED, false), LIMITED_DOUBLE(MetroPid.Style.LIMITED, true),
		PLATFORM(MetroPid.Style.PLATFORM, false), PLATFORM_DOUBLE(MetroPid.Style.PLATFORM, true),
		STATION(MetroPid.Style.STATION, false), STATION_DOUBLE(MetroPid.Style.STATION, true),
		LEGACY_LIMITED(MetroPid.Style.LEGACY_LIMITED, false), LEGACY_LIMITED_DOUBLE(MetroPid.Style.LEGACY_LIMITED, true),
		LEGACY_PLATFORM(MetroPid.Style.LEGACY_PLATFORM, false), LEGACY_PLATFORM_DOUBLE(MetroPid.Style.LEGACY_PLATFORM, true);

		public final MetroPid.Style style;
		public final boolean doubleSided;
		public final Identifier identifier;

		Variant(MetroPid.Style style, boolean doubleSided) {
			this.style = style;
			this.doubleSided = doubleSided;
			identifier = new Identifier(Init.MOD_ID, "metro_pid_" + name().toLowerCase(Locale.ROOT));
		}
	}

	public enum Ceiling implements StringIdentifiable {
		NONE, CENTRE, LEFT, RIGHT, PAIR;

		@Nonnull
		@Override
		public String asString2() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	private static final IntegerProperty PART = IntegerProperty.of("part", 0, 5);
	private static final int CENTRE = 1;
	private static final BooleanProperty SUSPENDED = BooleanProperty.of("suspended");
	private static final EnumProperty<Ceiling> CEILING = EnumProperty.of("ceiling", Ceiling.class);
	private final Variant variant;

	public BlockMetroPid(Variant variant) {
		super(Blocks.createDefaultBlockSettings(true, state -> 5).nonOpaque(), PART, CENTRE, variant.style.compact ? 3 : 6);
		this.variant = variant;
		setDefaultState2(getDefaultState2().with(new Property<>(PART.data), CENTRE).with(new Property<>(SUSPENDED.data), false).with(new Property<>(CEILING.data), Ceiling.NONE));
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(FACING);
		properties.add(PART);
		properties.add(SUSPENDED);
		properties.add(CEILING);
	}

	@Override
	BlockPos offset(BlockPos pos, Direction facing, int part, int step) {
		return pos.offset(facing.rotateYClockwise(), (part % 3 - 1) * step).up(part / 3 * step);
	}

	BlockPos belowBeam(BlockPos beam) {
		return beam.down(variant.style.compact ? 1 : 2);
	}

	public static boolean suspended(BlockState state) {
		return IBlock.getStatePropertySafe(state, SUSPENDED);
	}

	/** Full-size cases have space for a short dropper. The limited case fits flush. */
	public static int ceilingDrop(BlockState state, boolean compact) {
		return !compact && IBlock.getStatePropertySafe(state, CEILING) != Ceiling.NONE ? 3 : 0;
	}

	private static Ceiling ceiling(BlockView world, BlockPos beam, Direction facing) {
		final Direction across = facing.rotateYClockwise();
		final boolean left = BlockPIDSBase.fullBlock(world, beam.offset(across, -1));
		final boolean right = BlockPIDSBase.fullBlock(world, beam.offset(across));
		if (left && right) return Ceiling.PAIR;
		if (BlockPIDSBase.fullBlock(world, beam)) return Ceiling.CENTRE;
		return left ? Ceiling.LEFT : right ? Ceiling.RIGHT : Ceiling.NONE;
	}

	private BlockState withSupport(BlockState state, BlockView world, BlockPos base, Direction facing) {
		final BlockPos beam = base.up(variant.style.compact ? 1 : 2);
		final boolean mounted = BlockMetroPidMount.supports(world.getBlockState(beam), facing);
		final Ceiling ceiling = mounted ? Ceiling.NONE : ceiling(world, beam, facing);
		return state.with(new Property<>(CEILING.data), ceiling).with(new Property<>(SUSPENDED.data), mounted || ceiling != Ceiling.NONE);
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext ctx) {
		final BlockPos beam = ctx.getBlockPos().up(variant.style.compact ? 1 : 2);
		final Direction mount = BlockMetroPidMount.displayFacing(ctx, beam);
		final Direction facing = mount == null ? ctx.getPlayerFacing().getOpposite() : mount;
		final BlockState state = getDefaultState2().with(new Property<>(FACING.data), facing.data);
		return checkPlacement(ctx, withSupport(state, BlockView.cast(ctx.getWorld()), ctx.getBlockPos(), facing));
	}

	/** Propagate changes from any top cell without recreating the bottom-centre data entity. */
	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbour, WorldAccess world, BlockPos pos, BlockPos other) {
		if (direction != Direction.UP && neighbour.getBlock().data != this) return state;
		return withSupport(state, BlockView.cast(world), origin(pos, state), IBlock.getStatePropertySafe(state, FACING));
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext ctx) {
		final int part = IBlock.getStatePropertySafe(state, PART);
		final boolean centre = variant.doubleSided || suspended(state);
		final int drop = ceilingDrop(state, variant.style.compact);
		final double bottom = part < 3 ? variant.style.caseBottom - drop : 0;
		final double left = part % 3 == 0 ? 1 : 0;
		final double right = part % 3 == 2 ? 15 : 16;
		final Direction facing = IBlock.getStatePropertySafe(state, FACING);
		final VoxelShape shape = IBlock.getVoxelShapeByDirection(left, bottom, centre ? 5 : 10, right, part < 3 ? 16 : 16 - drop, centre ? 11 : 16, facing);
		if (part < 3 || drop == 0) return shape;
		final Ceiling fixing = IBlock.getStatePropertySafe(state, CEILING);
		if (part == 4 && fixing == Ceiling.CENTRE) return VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(1, 13, 4.5, 15, 16, 11.5, facing));
		if (part == 3 && (fixing == Ceiling.LEFT || fixing == Ceiling.PAIR)) return VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(6.5, 13, 4.5, 13.5, 16, 11.5, facing));
		if (part == 5 && (fixing == Ceiling.RIGHT || fixing == Ceiling.PAIR)) return VoxelShapes.union(shape, IBlock.getVoxelShapeByDirection(2.5, 13, 4.5, 9.5, 16, 11.5, facing));
		return shape;
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		return IBlock.checkHoldingBrush(world, player, () ->
				Init.REGISTRY.sendPacketToClient(ServerPlayerEntity.cast(player), new PacketOpenPIDSConfigScreen(origin(pos, state), MetroPid.ROWS)));
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable(variant.style.compact ? "tooltip.mtr.metro_pid_small" : "tooltip.mtr.metro_pid_large").formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable("tooltip.mtr.metro_pid_snap").formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable(variant.style == MetroPid.Style.STATION ? "tooltip.mtr.metro_pid_rows" : "tooltip.mtr.metro_pid_brush").formatted(TextFormatting.DARK_AQUA));
	}

	@Nullable
	@Override
	public BlockEntityExtension createBlockEntity(BlockPos pos, BlockState state) {
		return IBlock.getStatePropertySafe(state, PART) == CENTRE ? new Entity(variant, pos, state) : null;
	}

	public static final class Entity extends BlockEntityExtension {
		public final Variant variant;
		private final long[] platforms;
		private static final String KEY = "metro_platform_rows";

		public Entity(Variant variant, BlockPos pos, BlockState state) {
			super(BlockEntityTypes.METRO_PIDS.get(variant).get(), pos, state);
			this.variant = variant;
			platforms = new long[variant.style == MetroPid.Style.STATION ? MetroPid.ROWS : 1];
		}

		public long[] platforms() {
			return platforms.clone();
		}

		public void configure(long[] ids) {
			if (ids.length != platforms.length) return;
			System.arraycopy(ids, 0, platforms, 0, ids.length);
			markDirty2();
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			final long[] ids = tag.getLongArray(KEY);
			for (int i = 0; i < platforms.length; i++) platforms[i] = i < ids.length ? ids[i] : 0;
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			final List<Long> ids = new ArrayList<>();
			for (long id : platforms) ids.add(id);
			tag.putLongArray(KEY, ids);
		}
	}
}
