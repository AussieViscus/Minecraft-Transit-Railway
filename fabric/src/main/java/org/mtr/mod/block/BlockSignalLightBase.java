package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalProfiles;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

public abstract class BlockSignalLightBase extends BlockSignalBase {

	private final int shapeX;
	private final int shapeHeight;

	public BlockSignalLightBase(BlockSettings blockSettings, int shapeX, int shapeHeight) {
		super(blockSettings);
		this.shapeX = shapeX;
		this.shapeHeight = shapeHeight;
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.onPlaced2(world, pos, state, placer, stack);
		if (world.isClient() || placer == null || !PlayerEntity.isInstance(placer)) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		final MinecraftServer server = world.getServer();
		if (server == null || entity == null || !(entity.data instanceof ConfigurableSignalEntity)) return;
		final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
		final SignalAppearance.Layout layout = signal.getProfiles(false).get(SignalProfiles.DEFAULT_ROUTE).layout;
		final SignalPresets.Library library = SignalPresets.get(server).getLibrary(PlayerEntity.cast(placer).getUuid(), layout);
		final CompoundTag tag = stack.getTag();
		final CompoundTag explicit = tag == null ? null : tag.getCompound("BlockEntityTag");
		for (int face = 0; face < (signal.isDoubleSided ? 2 : 1); face++) {
			final SignalAppearance current = signal.getProfiles(face == 1).get(SignalProfiles.DEFAULT_ROUTE);
			final SignalAppearance initial = library.forPlacement(current, face == 1, explicit);
			if (initial != current) signal.setAppearance(face == 1, SignalProfiles.DEFAULT_ROUTE, initial);
		}
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		final int newShapeX;
		if (IBlock.getStatePropertySafe(state, IS_22_5).booleanValue || IBlock.getStatePropertySafe(state, IS_45).booleanValue) {
			newShapeX = shapeX - 1;
		} else {
			newShapeX = shapeX;
		}
		return Block.createCuboidShape(newShapeX, 0, newShapeX, 16 - newShapeX, shapeHeight, 16 - newShapeX);
	}
}
