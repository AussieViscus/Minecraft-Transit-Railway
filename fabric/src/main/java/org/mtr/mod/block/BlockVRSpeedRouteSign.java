package org.mtr.mod.block;

import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.data.VRSpeedRouteSignText;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketOpenBlockEntityScreen;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

public final class BlockVRSpeedRouteSign extends BlockExtension implements IBlock, BlockWithEntity {

	public static final int RENDER_DISTANCE = 192;
	private static final IntegerProperty ROTATION = IntegerProperty.of("rotation", 0, 15);
	private final VoxelShape[] posts = new VoxelShape[8];
	private final VoxelShape[] panels = new VoxelShape[8];

	public BlockVRSpeedRouteSign(BlockSettings settings) {
		super(settings.nonOpaque());
		setDefaultState2(half(getDefaultState2(), DoubleBlockHalf.LOWER));
		// Opposite faces share a footprint. Keep the gap between the two posts clear.
		for (int i = 0; i < posts.length; i++) {
			final double angle = Math.toRadians(i * 22.5);
			posts[i] = VoxelShapes.union(span(angle, -5.5, 0.5, 0.5), span(angle, 5.5, 0.5, 0.5));
			// Short spans follow the thin panel on diagonals instead of filling the block.
			panels[i] = VoxelShapes.empty();
			for (int x = -7; x <= 7; x += 2) {
				panels[i] = VoxelShapes.union(panels[i], span(angle, x, 1, 0.875));
			}
		}
	}

	private static VoxelShape span(double angle, double offset, double halfWidth, double halfDepth) {
		final double cos = Math.cos(angle);
		final double sin = Math.sin(angle);
		final double x = 8 + offset * cos;
		final double z = 8 + offset * sin;
		final double dx = halfWidth * Math.abs(cos) + halfDepth * Math.abs(sin);
		final double dz = halfWidth * Math.abs(sin) + halfDepth * Math.abs(cos);
		return Block.createCuboidShape(x - dx, 0, z - dz, x + dx, 16, z + dz);
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(HALF);
		properties.add(ROTATION);
	}

	private static boolean upper(BlockState state) {
		return IBlock.getStatePropertySafe(state, HALF) == DoubleBlockHalf.UPPER;
	}

	private static BlockState half(BlockState state, DoubleBlockHalf half) {
		return state.with(new Property<>(HALF.data), half);
	}

	public static float getAngle(BlockState state) {
		return IBlock.getStatePropertySafe(state, ROTATION) * 22.5F;
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext context) {
		final World world = context.getWorld();
		final BlockPos top = context.getBlockPos().up();
		final BlockState existing = world.getBlockState(top);
		if (existing.isOf(Blocks.getVoidAirMapped()) || !existing.canReplace(ItemPlacementContext.offset(context, top, Direction.UP)) ||
				context.getPlayer() != null && !world.canPlayerModifyAt(context.getPlayer(), top)) return null;
		final BlockState state = getDefaultState2().with(new Property<>(ROTATION.data), Angle.getQuadrant(context.getPlayerYaw(), true));
		return world.canPlace(half(state, DoubleBlockHalf.UPPER), top, ShapeContext.absent()) ? state : null;
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		if (!world.isClient() && !world.setBlockState(pos.up(), half(state, DoubleBlockHalf.UPPER), 3)) world.removeBlock(pos, false);
	}

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		final BlockState partner = half(state, upper(state) ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
		return DoubleVerticalBlock.getStateForNeighborUpdate(state, direction, neighbor.data == partner.data, state);
	}

	@Override
	public void onBreak2(World world, BlockPos pos, BlockState state, PlayerEntity player) {
		// Only the lower half drops an item. A standalone panel must never clear unrelated blocks.
		if (upper(state) && world.getBlockState(pos.down()).data == half(state, DoubleBlockHalf.LOWER).data) {
			IBlock.onBreakCreative(world, player, pos.down());
		}
		super.onBreak2(world, pos, state, player);
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		return (upper(state) ? panels : posts)[IBlock.getStatePropertySafe(state, ROTATION) % 8];
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TranslationProvider.TOOLTIP_MTR_VR_SPEED_ROUTE_SIGN.getMutableText().formatted(TextFormatting.GRAY));
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		return IBlock.checkHoldingBrush(world, player, () -> {
			final BlockPos top = upper(state) ? pos : pos.up();
			if (world.canPlayerModifyAt(player, top) && world.getBlockState(top).data == half(state, DoubleBlockHalf.UPPER).data) {
				Init.REGISTRY.sendPacketToClient(ServerPlayerEntity.cast(player), new PacketOpenBlockEntityScreen(top));
			}
		});
	}

	@Nullable
	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return upper(state) ? new BlockEntity(pos, state) : null;
	}

	public static final class BlockEntity extends BlockEntityExtension {

		private String text = VRSpeedRouteSignText.DEFAULT;

		public BlockEntity(BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VR_SPEED_ROUTE_SIGN.get(), pos, state);
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			text = VRSpeedRouteSignText.read(tag);
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			VRSpeedRouteSignText.write(tag, text);
		}

		public String getText() {
			return text;
		}

		public void setText(String text) {
			if (VRSpeedRouteSignText.isValid(text) && !this.text.equals(text)) {
				this.text = text;
				markDirty2();
			}
		}

		@Override
		public double getRenderDistance2() {
			return RENDER_DISTANCE * RENDER_DISTANCE;
		}
	}
}
