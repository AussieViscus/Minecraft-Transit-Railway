package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance.Layout;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;

public final class BlockVictorianSignal extends BlockSignalLightBase {

	public static final BooleanProperty EXTENDED = BooleanProperty.of("extended");
	private static final BooleanProperty RESTORE_POLE = BooleanProperty.of("restore_pole");
	// Upper head's offset in model pixels at 0, 22.5, 45 and 67.5 degrees within each quarter turn.
	// The opposite head has the same clearance at the mirrored angle.
	private static final float[] TALL_HEAD_OFFSETS = {2.625F, 3.5545F, 2.625F, 1.912F};
	private static final float[] COMPACT_HEAD_OFFSETS = {4.625F, 3.7805F, 3.6887F, 3.5237F};

	public static float getHeadOffset(boolean extended, boolean upper, int rotationStep) {
		final float[] offsets = extended ? TALL_HEAD_OFFSETS : COMPACT_HEAD_OFFSETS;
		return upper ? offsets[Math.floorMod(rotationStep, 4)] : -offsets[Math.floorMod(-rotationStep, 4)];
	}

	final Variant variant;
	private final VoxelShape[] outlines = new VoxelShape[16];

	public BlockVictorianSignal(BlockSettings settings, Variant variant) {
		super(settings, variant.offset ? 2 : 4, 16);
		this.variant = variant;
		setDefaultState2(getDefaultState2().with(new Property<>(EXTENDED.data), false).with(new Property<>(RESTORE_POLE.data), false));
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		super.addBlockProperties(properties);
		properties.add(EXTENDED);
		properties.add(RESTORE_POLE);
	}

	public static boolean isExtended(BlockState state) {
		return IBlock.getStatePropertySafe(state, EXTENDED);
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext context) {
		final Direction side = context.getSide();
		final boolean upperHalf = context.getHitPos().getYMapped() >= context.getBlockPos().getY() + 0.5;
		final Variant mount = variant.forDirection(side == Direction.UP || (side != Direction.DOWN && upperHalf));
		final BlockVictorianSignal block = (BlockVictorianSignal) Blocks.VICTORIAN_SIGNALS.get(mount).get().data;
		return block.getAssemblyPlacementState(context);
	}

	@Nullable
	private BlockState getAssemblyPlacementState(ItemPlacementContext context) {
		final World world = context.getWorld();
		final BlockPos pos = context.getBlockPos();
		final BlockState root = super.getPlacementState2(context);
		for (int i = 1; i <= variant.extensionCount(); i++) {
			final BlockPos other = pos.offset(variant.extensionDirection(), i);
			final BlockState existing = world.getBlockState(other);
			if (isOutsideWorld(existing) || !existing.canReplace(ItemPlacementContext.offset(context, other, variant.extensionDirection()))) return null;
			if (context.getPlayer() != null && !world.canPlayerModifyAt(context.getPlayer(), other)) return null;
			if (!world.canPlace(BlockVictorianSignalExtension.stateFor(variant, root, i), other, ShapeContext.absent())) return null;
		}
		return world.canPlace(root.with(new Property<>(EXTENDED.data), true), pos, ShapeContext.absent()) ? root : null;
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.onPlaced2(world, pos, state, placer, stack);
		if (world.isClient()) return;
		final BlockState[] previous = new BlockState[variant.extensionCount()];
		for (int i = 0; i < previous.length; i++) {
			final BlockPos other = pos.offset(variant.extensionDirection(), i + 1);
			previous[i] = world.getBlockState(other);
			if (!previous[i].isAir()) {
				// Placing the root may have triggered a neighbor change since getPlacementState2.
				if (placer == null || !PlayerEntity.isInstance(placer)) return;
				final BlockHitResult hit = new BlockHitResult(new Vector3d(other.getX() + 0.5, other.getY() + 0.5, other.getZ() + 0.5), variant.extensionDirection(), other, false);
				if (!previous[i].canReplace(new ItemPlacementContext(PlayerEntity.cast(placer), Hand.MAIN_HAND, stack, hit))) return;
			}
		}
		extend(world, pos, previous);
	}

	private static boolean isOutsideWorld(BlockState state) {
		return state.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped());
	}

	private void extend(World world, BlockPos pos, BlockState[] previous) {
		final BlockState root = world.getBlockState(pos);
		if (!root.isOf(new Block(this))) return;
		int placed = 0;
		while (placed < previous.length) {
			final int distance = placed + 1;
			final BlockPos other = pos.offset(variant.extensionDirection(), distance);
			if (isOutsideWorld(previous[placed]) || world.getBlockState(other).data != previous[placed].data ||
					!world.setBlockState(other, BlockVictorianSignalExtension.stateFor(variant, root, distance))) break;
			placed++;
		}
		final BlockState current = world.getBlockState(pos);
		if (placed == previous.length && current.isOf(new Block(this)) &&
				world.setBlockState(pos, current.with(new Property<>(EXTENDED.data), true).with(new Property<>(RESTORE_POLE.data), previous[0].isOf(Blocks.SIGNAL_POLE.get())))) return;
		while (placed > 0) {
			final BlockPos other = pos.offset(variant.extensionDirection(), placed);
			if (BlockVictorianSignalExtension.matches(world.getBlockState(other), variant, placed)) {
				world.setBlockState(other, previous[placed - 1]);
			}
			placed--;
		}
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		if (!world.isClient() && !replacement.isOf(new Block(this)) && isExtended(state)) {
			for (int i = 1; i <= variant.extensionCount(); i++) {
				final BlockPos other = pos.offset(variant.extensionDirection(), i);
				final BlockState extension = world.getBlockState(other);
				final boolean matches = BlockVictorianSignalExtension.matches(extension, variant, i);
				if (i == 1 && IBlock.getStatePropertySafe(state, RESTORE_POLE) && (matches || extension.isAir())) {
					world.setBlockState(other, Blocks.SIGNAL_POLE.get().getDefaultState());
				} else if (matches) {
					world.removeBlock(other, false);
				}
			}
		}
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}

	@Override
	public void neighborUpdate2(BlockState state, World world, BlockPos pos, Block source, BlockPos sourcePos, boolean notify) {
		super.neighborUpdate2(state, world, pos, source, sourcePos, notify);
		if (!world.isClient() && sourcePos.asLong() == pos.offset(variant.extensionDirection()).asLong()) {
			removeIfUnpaired(world, pos, state);
		}
	}

	@Override
	public void scheduledTick2(BlockState state, ServerWorld world, BlockPos pos, Random random) {
		removeIfUnpaired(new World(world.data), pos, state);
	}

	private void removeIfUnpaired(World world, BlockPos pos, BlockState state) {
		if (isExtended(state)) {
			for (int i = 1; i <= variant.extensionCount(); i++) {
				if (!BlockVictorianSignalExtension.matches(world.getBlockState(pos.offset(variant.extensionDirection(), i)), variant, i)) {
					world.removeBlock(pos, false);
					return;
				}
			}
		}
	}

	@Nonnull
	@Override
	public ItemStack getPickStack2(BlockView world, BlockPos pos, BlockState state) {
		return variant.getItemStack();
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
		if (isExtended(state)) return variant.sectionOutline(state, 0);
		final float angle = getAngle(state);
		final int index = Math.floorMod(Math.round(angle / 22.5F), outlines.length);
		if (outlines[index] == null) {
			final double sin = Math.sin(Math.toRadians(angle));
			final double cos = Math.cos(Math.toRadians(angle));
			final VoxelShape body = super.getOutlineShape2(state, world, pos, context);
			final VoxelShape front = VoxelShapes.union(body, variant.compactFaceOutline(index, sin, cos));
			outlines[index] = variant.doubleSided ? VoxelShapes.union(front, variant.compactFaceOutline(index, -sin, -cos)) : front;
		}
		return outlines[index];
	}

	@Nonnull
	@Override
	public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
		return new BlockEntity(variant, pos, state);
	}

	public static final class BlockEntity extends ConfigurableSignalEntity {

		private boolean firstTick = true;

		public BlockEntity(Variant variant, BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VICTORIAN_SIGNALS.get(variant).get(), variant.doubleSided, variant.layout, pos, state);
		}

		@Override
		public void blockEntityTick() {
			final World world = getWorld2();
			final BlockState state = getCachedState2();
			if (world != null && !world.isClient() && !isExtended(state)) {
				final BlockPos pos = getPos2();
				if (firstTick || (world.getTime() + Long.hashCode(pos.asLong())) % 20 == 0) {
					firstTick = false;
					final BlockVictorianSignal block = (BlockVictorianSignal) state.getBlock().data;
					final BlockPos other = pos.offset(block.variant.extensionDirection());
					final BlockState existing = world.getBlockState(other);
					if (existing.isAir() || existing.isOf(Blocks.SIGNAL_POLE.get())) {
						if (!block.variant.hasIndicators()) block.extend(world, pos, new BlockState[]{existing});
						else {
							final BlockState tip = world.getBlockState(other.offset(block.variant.extensionDirection()));
							if (tip.isAir()) block.extend(world, pos, new BlockState[]{existing, tip});
						}
					}
				}
			}
			super.blockEntityTick();
		}
	}

	public enum Variant implements StringIdentifiable {
		CENTERED(Layout.TWO, false, false),
		CENTERED_DOUBLE(Layout.TWO, false, true),
		OFFSET(Layout.TWO, true, false),
		OFFSET_DOUBLE(Layout.TWO, true, true),
		CAUTION_CENTERED(Layout.VR_CAUTION, false, false),
		CAUTION_CENTERED_DOUBLE(Layout.VR_CAUTION, false, true),
		CAUTION_OFFSET(Layout.VR_CAUTION, true, false),
		CAUTION_OFFSET_DOUBLE(Layout.VR_CAUTION, true, true),
		INDICATOR_CENTERED(Layout.VR_INDICATOR, false, false),
		INDICATOR_CENTERED_DOUBLE(Layout.VR_INDICATOR, false, true),
		INDICATOR_OFFSET(Layout.VR_INDICATOR, true, false),
		INDICATOR_OFFSET_DOUBLE(Layout.VR_INDICATOR, true, true),
		CENTERED_UP(CENTERED),
		CENTERED_DOUBLE_UP(CENTERED_DOUBLE),
		OFFSET_UP(OFFSET),
		OFFSET_DOUBLE_UP(OFFSET_DOUBLE),
		CAUTION_CENTERED_UP(CAUTION_CENTERED),
		CAUTION_CENTERED_DOUBLE_UP(CAUTION_CENTERED_DOUBLE),
		CAUTION_OFFSET_UP(CAUTION_OFFSET),
		CAUTION_OFFSET_DOUBLE_UP(CAUTION_OFFSET_DOUBLE),
		INDICATOR_CENTERED_UP(INDICATOR_CENTERED),
		INDICATOR_CENTERED_DOUBLE_UP(INDICATOR_CENTERED_DOUBLE),
		INDICATOR_OFFSET_UP(INDICATOR_OFFSET),
		INDICATOR_OFFSET_DOUBLE_UP(INDICATOR_OFFSET_DOUBLE);

		public final Identifier identifier;
		public final boolean offset;
		public final boolean extendsUp;
		private final boolean doubleSided;
		private final Layout layout;
		private final String name;
		private final Variant canonical;
		private Variant upwardMount;
		private final VoxelShape[][] sectionOutlines = new VoxelShape[3][16];

		Variant(Layout layout, boolean offset, boolean doubleSided) {
			this(layout, offset, doubleSided, null);
		}

		Variant(Variant canonical) {
			this(canonical.layout, canonical.offset, canonical.doubleSided, canonical);
			canonical.upwardMount = this;
		}

		Variant(Layout layout, boolean offset, boolean doubleSided, @Nullable Variant canonical) {
			this.layout = layout;
			this.offset = offset;
			this.doubleSided = doubleSided;
			this.canonical = canonical == null ? this : canonical;
			extendsUp = canonical != null;
			name = (hasIndicators() ? "indicator_" : hasCaution() ? "caution_" : "") + (offset ? "offset" : "centered") + (doubleSided ? "_2" : "_1") + (extendsUp ? "_up" : "");
			identifier = new Identifier(Init.MOD_ID, "signal_light_vr_2_aspect_" + name);
		}

		@Nonnull
		@Override
		public String asString2() {
			return name;
		}

		public Variant canonical() {
			return canonical;
		}

		private Variant forDirection(boolean up) {
			return up ? canonical.upwardMount : canonical;
		}

		ItemStack getItemStack() {
			return new ItemStack(new ItemConvertible(Blocks.VICTORIAN_SIGNALS.get(canonical).get().data));
		}

		Direction extensionDirection() {
			return extendsUp ? Direction.UP : Direction.DOWN;
		}

		public boolean hasCaution() {
			return layout == Layout.VR_CAUTION;
		}

		public boolean hasIndicators() {
			return layout == Layout.VR_INDICATOR;
		}

		public int extensionCount() {
			return hasIndicators() ? 2 : 1;
		}

		VoxelShape sectionOutline(BlockState state, int distanceFromRoot) {
			final float angle = getAngle(state);
			final int index = Math.floorMod(Math.round(angle / 22.5F), 16);
			// Count down from the top head, independent of where the player anchored the signal.
			final int section = extendsUp ? extensionCount() - distanceFromRoot : distanceFromRoot;
			final VoxelShape[] half = sectionOutlines[section];
			if (half[index] == null) {
				final double sin = Math.sin(Math.toRadians(angle));
				final double cos = Math.cos(Math.toRadians(angle));
				final VoxelShape front = VoxelShapes.union(BlockStationColorPole.getStationPoleShape(), faceOutline(section, index, sin, cos));
				half[index] = doubleSided ? VoxelShapes.union(front, faceOutline(section, index, -sin, -cos)) : front;
			}
			return half[index];
		}

		private VoxelShape compactFaceOutline(int rotationStep, double sin, double cos) {
			final double upper = offset ? getHeadOffset(false, true, rotationStep) : 0;
			final double lower = offset ? getHeadOffset(false, false, rotationStep) : 0;
			final VoxelShape heads = VoxelShapes.union(projectedBox(sin, cos, upper, 3.375, 7, 9.1875, 15.9375), projectedBox(sin, cos, lower, 3.375, 7, 2.25, 9));
			return hasCaution() ? VoxelShapes.union(heads, projectedBox(sin, cos, 0, 1, 5.25, 0.125, 2.125)) : heads;
		}

		private VoxelShape faceOutline(int section, int rotationStep, double sin, double cos) {
			if (section == 2) return projectedBox(sin, cos, 0, 6.25, 4.75, 10.25, 15.75);
			final boolean upper = section == 0;
			final double lateral = offset ? getHeadOffset(true, upper, rotationStep) : 0;
			final VoxelShape head = projectedBox(sin, cos, lateral, 5.375, 7.025, 4.125, 14.875);
			return !upper && hasCaution() ? VoxelShapes.union(head, projectedBox(sin, cos, 0, 1.1, 4.4125, 0.275, 2.475)) : head;
		}

		private static VoxelShape projectedBox(double sin, double cos, double lateral, double halfWidth, double depth, double bottom, double top) {
			final double x = 8 + depth / 2 * sin - lateral * cos;
			final double z = 8 - depth / 2 * cos - lateral * sin;
			final double halfX = halfWidth * Math.abs(cos) + depth / 2 * Math.abs(sin);
			final double halfZ = halfWidth * Math.abs(sin) + depth / 2 * Math.abs(cos);
			return Block.createCuboidShape(Math.max(0, x - halfX), bottom, Math.max(0, z - halfZ), Math.min(16, x + halfX), top, Math.min(16, z + halfZ));
		}
	}
}
