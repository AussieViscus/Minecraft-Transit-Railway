package org.mtr.mod.block;

import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.data.CurveSpeedSignConfig;
import org.mtr.mod.data.CurveSpeedSignConfig.Arrow;
import org.mtr.mod.data.CurveSpeedSignConfig.Letter;
import org.mtr.mod.data.CurveSpeedSignConfig.Style;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketOpenBlockEntityScreen;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

public final class BlockCurveSpeedSign extends BlockExtension implements BlockWithEntity {

	public static final int RENDER_DISTANCE = 192;
	private static final IntegerProperty ROTATION = IntegerProperty.of("rotation", 0, 15);
	private final VoxelShape[][][] outlines = new VoxelShape[16][Arrow.values().length][1 + Style.values().length];

	public BlockCurveSpeedSign(BlockSettings settings) {
		super(settings.dynamicBounds().nonOpaque());
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(ROTATION);
	}

	@Override
	public BlockState getPlacementState2(ItemPlacementContext context) {
		return getDefaultState2().with(new Property<>(ROTATION.data), Angle.getQuadrant(context.getPlayerYaw(), true));
	}

	public static int getRotation(BlockState state) {
		return IBlock.getStatePropertySafe(state, ROTATION);
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TranslationProvider.TOOLTIP_MTR_CURVE_SPEED_SIGN.getMutableText().formatted(TextFormatting.GRAY));
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		return IBlock.checkHoldingBrush(world, player, () -> {
			if (world.canPlayerModifyAt(player, pos)) {
				Init.REGISTRY.sendPacketToClient(ServerPlayerEntity.cast(player), new PacketOpenBlockEntityScreen(pos));
			}
		});
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final org.mtr.mapping.holder.BlockEntity entity = world.getBlockEntity(pos);
		final CurveSpeedSignConfig config = entity != null && entity.data instanceof BlockEntity ? ((BlockEntity) entity.data).getConfig() : CurveSpeedSignConfig.DEFAULT;
		final int rotation = getRotation(state);
		final VoxelShape[] shapes = outlines[rotation][config.arrow.ordinal()];
		final boolean paired = config.letter != Letter.NONE;
		final int index = paired ? 1 + config.style.ordinal() : 0;
		if (shapes[index] == null) {
			final double angle = Math.toRadians(rotation * 22.5);
			final double left = config.arrow == Arrow.LEFT ? -8 : -5.5;
			final double right = config.arrow == Arrow.RIGHT ? 8 : 5.5;
			final VoxelShape pole = BlockCurveSpeedSignPole.pole(paired ? 12 : 6);
			final VoxelShape lower = plate(angle, left, right, paired ? 0.5 : 4.5, paired ? 7.5 : 11.5);
			final VoxelShape sign = VoxelShapes.union(pole, lower);
			final double halfWidth = config.style == Style.CIRCLE ? 4 : 5.5;
			shapes[index] = paired ? VoxelShapes.union(sign, plate(angle, -halfWidth, halfWidth, 7.75, 15.75)) : sign;
		}
		return shapes[index];
	}

	// Split diagonal plates into short spans so the outline doesn't fill the space behind the sign.
	private static VoxelShape plate(double angle, double left, double right, double bottom, double top) {
		final double sin = Math.sin(angle);
		final double cos = Math.cos(angle);
		final int spans = Math.abs(sin * cos) < 0.001 ? 1 : 4;
		final double half = (right - left) / (2 * spans);
		final double dx = half * Math.abs(cos) + 0.5 * Math.abs(sin);
		final double dz = half * Math.abs(sin) + 0.5 * Math.abs(cos);
		VoxelShape shape = VoxelShapes.empty();
		for (int i = 0; i < spans; i++) {
			final double lateral = left + (2 * i + 1) * half;
			final double x = 8 + sin - lateral * cos;
			final double z = 8 - cos - lateral * sin;
			shape = VoxelShapes.union(shape, Block.createCuboidShape(x - dx, bottom, z - dz, x + dx, top, z + dz));
		}
		return shape;
	}

	@Nonnull
	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new BlockEntity(pos, state);
	}

	public static final class BlockEntity extends BlockEntityExtension {

		private CurveSpeedSignConfig config = CurveSpeedSignConfig.DEFAULT;

		public BlockEntity(BlockPos pos, BlockState state) {
			super(BlockEntityTypes.CURVE_SPEED_SIGN.get(), pos, state);
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			config = CurveSpeedSignConfig.read(tag);
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			config.write(tag);
		}

		public CurveSpeedSignConfig getConfig() {
			return config;
		}

		public void setConfig(CurveSpeedSignConfig config) {
			this.config = config;
			markDirty2();
		}

		@Override
		public double getRenderDistance2() {
			return RENDER_DISTANCE * RENDER_DISTANCE;
		}
	}
}
