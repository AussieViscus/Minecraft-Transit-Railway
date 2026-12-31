package org.mtr.mod.block;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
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
	static final BooleanProperty SHORT_POLE = BooleanProperty.of("short_pole");
	private static final BooleanProperty RESTORE_POLE = BooleanProperty.of("restore_pole");
	private static final VoxelShape POLE_FOOTPRINT = BlockStationColorPole.getStationPoleShape();

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		super.addTooltips(stack, world, tooltip, options);
		tooltip.add(TextHelper.translatable("tooltip.mtr.vr_signal_mount").formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable("tooltip.mtr.vr_signal_direction").formatted(TextFormatting.DARK_AQUA));
	}

	public static float getHeadOffset(boolean extended, boolean upper, int rotationStep) {
		return Variant.OFFSET.headOffset(extended, upper, rotationStep);
	}

	public final Variant variant;
	private final VoxelShape[] outlines = new VoxelShape[16];

	public BlockVictorianSignal(BlockSettings settings, Variant variant) {
		super(settings.dynamicBounds(), variant.offset ? 2 : 4, 16);
		this.variant = variant;
		setDefaultState2(getDefaultState2().with(new Property<>(EXTENDED.data), false).with(new Property<>(RESTORE_POLE.data), false).with(new Property<>(SHORT_POLE.data), false));
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		super.addBlockProperties(properties);
		properties.add(EXTENDED);
		properties.add(RESTORE_POLE);
		properties.add(SHORT_POLE);
	}

	public static boolean isExtended(BlockState state) {
		return IBlock.getStatePropertySafe(state, EXTENDED);
	}

	public static boolean poleChanged(BlockState previous, BlockState state) {
		return isExtended(previous) != isExtended(state) ||
				IBlock.getStatePropertySafe(previous, SHORT_POLE) != IBlock.getStatePropertySafe(state, SHORT_POLE);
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
		final BlockView view = new BlockView(world.data);
		final BlockPos pos = context.getBlockPos();
		final BlockState root = super.getPlacementState2(context);
		for (int i = 1; i <= variant.extensionCount(); i++) {
			final BlockPos other = pos.offset(variant.extensionDirection(), i);
			final BlockState existing = world.getBlockState(other);
			if (isOutsideWorld(existing) || !existing.canReplace(ItemPlacementContext.offset(context, other, variant.extensionDirection()))) return null;
			if (context.getPlayer() != null && !world.canPlayerModifyAt(context.getPlayer(), other)) return null;
			if (!world.canPlace(extensionState(view, other, root, i), other, ShapeContext.absent())) return null;
		}
		return world.canPlace(extendedRootState(view, pos, root), pos, ShapeContext.absent()) ? root : null;
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		if (world.isClient()) {
			super.onPlaced2(world, pos, state, placer, stack);
			return;
		}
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
		// Only the successful item placement runs the root hook. Older assemblies also extend on load.
		final BlockState root = world.getBlockState(pos);
		if (root.isOf(new Block(this)) && isExtended(root)) super.onPlaced2(world, pos, root, placer, stack);
	}

	private static boolean isOutsideWorld(BlockState state) {
		return state.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped());
	}

	static BlockState withPoleContact(BlockState state, Direction outward, BlockState neighbor, BlockView world, BlockPos neighborPos) {
		// Aligned VR poles join even when both previously had a shortened end.
		final boolean connected = BlockOverheadSection.isBeam(neighbor) || neighbor.getBlock().data instanceof BlockVictorianSignal || neighbor.getBlock().data instanceof BlockVictorianSignalExtension ||
				VoxelShapes.matchesAnywhere(POLE_FOOTPRINT, neighbor.getCollisionShape(world, neighborPos).getFace(outward.getOpposite()), BooleanBiFunction.getAndMapped());
		return state.with(new Property<>(SHORT_POLE.data), !connected);
	}

	private static BlockState withPoleContact(BlockState state, Direction outward, BlockView world, BlockPos pos) {
		final BlockPos neighborPos = pos.offset(outward);
		return withPoleContact(state, outward, world.getBlockState(neighborPos), world, neighborPos);
	}

	private BlockState extendedRootState(BlockView world, BlockPos pos, BlockState root) {
		return withPoleContact(root.with(new Property<>(EXTENDED.data), true), variant.extensionDirection().getOpposite(), world, pos);
	}

	private BlockState extensionState(BlockView world, BlockPos pos, BlockState root, int distance) {
		final BlockState state = BlockVictorianSignalExtension.stateFor(variant, root, distance);
		return distance == variant.extensionCount() ? withPoleContact(state, variant.extensionDirection(), world, pos) : state;
	}

	private void extend(World world, BlockPos pos, BlockState[] previous) {
		final BlockState root = world.getBlockState(pos);
		if (!root.isOf(new Block(this))) return;
		final BlockView view = new BlockView(world.data);
		int placed = 0;
		while (placed < previous.length) {
			final int distance = placed + 1;
			final BlockPos other = pos.offset(variant.extensionDirection(), distance);
			if (isOutsideWorld(previous[placed]) || world.getBlockState(other).data != previous[placed].data ||
					!world.setBlockState(other, extensionState(view, other, root, distance))) break;
			placed++;
		}
		final BlockState current = world.getBlockState(pos);
		if (placed == previous.length && current.isOf(new Block(this)) &&
				world.setBlockState(pos, extendedRootState(view, pos, current).with(new Property<>(RESTORE_POLE.data), previous[0].isOf(Blocks.SIGNAL_POLE.get())))) return;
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

	@Nonnull
	@Override
	public BlockState getStateForNeighborUpdate2(BlockState state, Direction direction, BlockState neighbor, WorldAccess world, BlockPos pos, BlockPos neighborPos) {
		if (isExtended(state) && direction == variant.extensionDirection().getOpposite()) {
			return withPoleContact(state, direction, neighbor, new BlockView(world.data), neighborPos);
		}
		return super.getStateForNeighborUpdate2(state, direction, neighbor, world, pos, neighborPos);
	}

	private void refreshPoleEnds(World world, BlockPos pos, BlockState root) {
		final BlockView view = new BlockView(world.data);
		final Direction outward = variant.extensionDirection();
		final BlockState updatedRoot = withPoleContact(root, outward.getOpposite(), view, pos);
		if (updatedRoot.data != root.data) world.setBlockState(pos, updatedRoot);

		final int distance = variant.extensionCount();
		final BlockPos tipPos = pos.offset(outward, distance);
		final BlockState tip = world.getBlockState(tipPos);
		if (BlockVictorianSignalExtension.matches(tip, variant, distance)) {
			final BlockState updatedTip = withPoleContact(tip, outward, view, tipPos);
			if (updatedTip.data != tip.data) world.setBlockState(tipPos, updatedTip);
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
		if (isExtended(state)) return variant.sectionOutline(state, world, pos, 0);
		final float model = getAngle(state);
		final float angle = outlineAngle(state, world, pos);
		final int index = Math.floorMod(Math.round(model / 22.5F), outlines.length);
		if (angle != model || outlines[index] == null) {
			final double sin = Math.sin(Math.toRadians(angle));
			final double cos = Math.cos(Math.toRadians(angle));
			final VoxelShape body = super.getOutlineShape2(state, world, pos, context);
			final VoxelShape front = VoxelShapes.union(body, variant.compactFaceOutline(index, sin, cos));
			final VoxelShape shape = variant.doubleSided ? VoxelShapes.union(front, variant.compactFaceOutline(index, -sin, -cos)) : front;
			if (angle != model) return shape;
			outlines[index] = shape;
		}
		return outlines[index];
	}

	private static float outlineAngle(BlockState state, BlockView view, BlockPos root) {
		// Chunk meshing can supply a partial view without the truss owner.
		// Only perform the live lookup for world interactions.
		if (isAligned(state) && World.isInstance(view)) {
			final org.mtr.mapping.holder.BlockEntity entity = view.getBlockEntity(root);
			if (entity != null && entity.data instanceof BlockEntity) return ((BlockEntity) entity.data).angle(World.cast(view));
		}
		return getAngle(state);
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
			if (world != null && !world.isClient() && (firstTick || !isExtended(state))) {
				final BlockPos pos = getPos2();
				final BlockVictorianSignal block = (BlockVictorianSignal) state.getBlock().data;
				if (isExtended(state)) {
					block.refreshPoleEnds(world, pos, state);
				} else if (firstTick || (world.getTime() + Long.hashCode(pos.asLong())) % 20 == 0) {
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
				firstTick = false;
			}
			super.blockEntityTick();
		}
	}

	private enum Alignment {
		HOME("centered"), AUTOMATIC("offset"), MIRRORED("offset_mirrored");

		final String id;

		Alignment(String id) {
			this.id = id;
		}
	}

	public enum Variant implements StringIdentifiable {
		CENTERED(Layout.TWO, Alignment.HOME, false),
		CENTERED_DOUBLE(Layout.TWO, Alignment.HOME, true),
		OFFSET(Layout.TWO, Alignment.AUTOMATIC, false),
		OFFSET_DOUBLE(Layout.TWO, Alignment.AUTOMATIC, true),
		CAUTION_CENTERED(Layout.VR_CAUTION, Alignment.HOME, false),
		CAUTION_CENTERED_DOUBLE(Layout.VR_CAUTION, Alignment.HOME, true),
		CAUTION_OFFSET(Layout.VR_CAUTION, Alignment.AUTOMATIC, false),
		CAUTION_OFFSET_DOUBLE(Layout.VR_CAUTION, Alignment.AUTOMATIC, true),
		INDICATOR_CENTERED(Layout.VR_INDICATOR, Alignment.HOME, false),
		INDICATOR_CENTERED_DOUBLE(Layout.VR_INDICATOR, Alignment.HOME, true),
		INDICATOR_OFFSET(Layout.VR_INDICATOR, Alignment.AUTOMATIC, false),
		INDICATOR_OFFSET_DOUBLE(Layout.VR_INDICATOR, Alignment.AUTOMATIC, true),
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
		INDICATOR_OFFSET_DOUBLE_UP(INDICATOR_OFFSET_DOUBLE),
		SMALL_LOWER_OFFSET(Layout.VR_SMALL_LOWER, Alignment.AUTOMATIC, false),
		SMALL_LOWER_OFFSET_DOUBLE(Layout.VR_SMALL_LOWER, Alignment.AUTOMATIC, true),
		SMALL_LOWER_OFFSET_UP(SMALL_LOWER_OFFSET),
		SMALL_LOWER_OFFSET_DOUBLE_UP(SMALL_LOWER_OFFSET_DOUBLE),
		OFFSET_MIRRORED(OFFSET, Alignment.MIRRORED),
		OFFSET_MIRRORED_DOUBLE(OFFSET_DOUBLE, Alignment.MIRRORED),
		CAUTION_OFFSET_MIRRORED(CAUTION_OFFSET, Alignment.MIRRORED),
		CAUTION_OFFSET_MIRRORED_DOUBLE(CAUTION_OFFSET_DOUBLE, Alignment.MIRRORED),
		INDICATOR_OFFSET_MIRRORED(INDICATOR_OFFSET, Alignment.MIRRORED),
		INDICATOR_OFFSET_MIRRORED_DOUBLE(INDICATOR_OFFSET_DOUBLE, Alignment.MIRRORED),
		OFFSET_MIRRORED_UP(OFFSET_MIRRORED),
		OFFSET_MIRRORED_DOUBLE_UP(OFFSET_MIRRORED_DOUBLE),
		CAUTION_OFFSET_MIRRORED_UP(CAUTION_OFFSET_MIRRORED),
		CAUTION_OFFSET_MIRRORED_DOUBLE_UP(CAUTION_OFFSET_MIRRORED_DOUBLE),
		INDICATOR_OFFSET_MIRRORED_UP(INDICATOR_OFFSET_MIRRORED),
		INDICATOR_OFFSET_MIRRORED_DOUBLE_UP(INDICATOR_OFFSET_MIRRORED_DOUBLE);

		// Clearance for the right-hand head in model pixels at 0, 22.5, 45 and 67.5 degrees.
		private static final float[] TALL_HEAD_OFFSETS = {2.625F, 3.5545F, 2.625F, 1.912F};
		private static final float[] COMPACT_HEAD_OFFSETS = {4.625F, 3.7805F, 3.6887F, 3.5237F};

		public final Identifier identifier;
		public final boolean offset;
		public final boolean extendsUp;
		private final boolean doubleSided;
		final Layout layout;
		private final Alignment alignment;
		private final String name;
		private final Variant canonical;
		private Variant upwardMount;
		private final VoxelShape[][][] sectionOutlines = new VoxelShape[3][2][16];

		Variant(Layout layout, Alignment alignment, boolean doubleSided) {
			this(layout, alignment, doubleSided, null);
		}

		// A mirrored item shares the original template library and face count.
		Variant(Variant original, Alignment alignment) {
			this(original.layout, alignment, original.doubleSided);
		}

		Variant(Variant canonical) {
			this(canonical.layout, canonical.alignment, canonical.doubleSided, canonical);
			canonical.upwardMount = this;
		}

		Variant(Layout layout, Alignment alignment, boolean doubleSided, @Nullable Variant canonical) {
			this.layout = layout;
			this.alignment = alignment;
			offset = alignment != Alignment.HOME;
			this.doubleSided = doubleSided;
			this.canonical = canonical == null ? this : canonical;
			extendsUp = canonical != null;
			final String prefix = hasSmallLowerHead() ? "small_lower_" : hasIndicators() ? "indicator_" : hasCaution() ? "caution_" : "";
			name = prefix + alignment.id + (doubleSided ? "_2" : "_1") + (extendsUp ? "_up" : "");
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

		public boolean hasSmallLowerHead() {
			return layout == Layout.VR_SMALL_LOWER;
		}

		public float headOffset(boolean extended, boolean upper, int rotationStep) {
			if (!offset) return 0;
			// The small housing clears the pole on the same five-pixel arm at every angle.
			if (extended && !upper && hasSmallLowerHead()) return -5;
			// The left arm needs the clearance of the right arm at the opposite angle.
			final boolean right = alignment == Alignment.MIRRORED ? !upper : upper;
			final float[] offsets = extended ? TALL_HEAD_OFFSETS : COMPACT_HEAD_OFFSETS;
			return right ? offsets[Math.floorMod(rotationStep, 4)] : -offsets[Math.floorMod(-rotationStep, 4)];
		}

		public int extensionCount() {
			return hasIndicators() ? 2 : 1;
		}

		VoxelShape sectionOutline(BlockState state, BlockView view, BlockPos pos, int distanceFromRoot) {
			final float model = getAngle(state);
			final float angle = outlineAngle(state, view, pos.offset(extensionDirection().getOpposite(), distanceFromRoot));
			final int index = Math.floorMod(Math.round(model / 22.5F), 16);
			// Count down from the top head, independent of where the player anchored the signal.
			final int section = extendsUp ? extensionCount() - distanceFromRoot : distanceFromRoot;
			final boolean shortPole = IBlock.getStatePropertySafe(state, SHORT_POLE);
			final VoxelShape[] half = sectionOutlines[section][shortPole ? 1 : 0];
			if (angle != model || half[index] == null) {
				final double sin = Math.sin(Math.toRadians(angle));
				final double cos = Math.cos(Math.toRadians(angle));
				final VoxelShape front = VoxelShapes.union(poleOutline(section, shortPole), faceOutline(section, index, sin, cos));
				final VoxelShape shape = doubleSided ? VoxelShapes.union(front, faceOutline(section, index, -sin, -cos)) : front;
				if (angle != model) return shape;
				half[index] = shape;
			}
			return half[index];
		}

		private VoxelShape poleOutline(int section, boolean shortPole) {
			if (!shortPole) return BlockStationColorPole.getStationPoleShape();
			// Match the rear housing, caution lamp or indicator rim in the baked mount models.
			if (section == 0) return Block.createCuboidShape(6, 0, 6, 10, 12.58167, 10);
			return Block.createCuboidShape(6, shortPoleBottom(), 6, 10, 16, 10);
		}

		double shortPoleBottom() {
			return hasIndicators() ? 8.85 : hasCaution() ? 0.275 : 6.41833;
		}

		private VoxelShape compactFaceOutline(int rotationStep, double sin, double cos) {
			final double upper = headOffset(false, true, rotationStep);
			final double lower = headOffset(false, false, rotationStep);
			final VoxelShape lowerHead = hasSmallLowerHead() ? projectedBox(sin, cos, lower, 1, 5.25, 4.625, 6.625) : projectedBox(sin, cos, lower, 3.375, 7, 2.25, 9);
			final VoxelShape heads = VoxelShapes.union(projectedBox(sin, cos, upper, 3.375, 7, 9.1875, 15.9375), lowerHead);
			return hasCaution() ? VoxelShapes.union(heads, projectedBox(sin, cos, 0, 1, 5.25, 0.125, 2.125)) : heads;
		}

		private VoxelShape faceOutline(int section, int rotationStep, double sin, double cos) {
			if (section == 2) return projectedBox(sin, cos, 0, 7.05, 3.7, 8.85, 15.65);
			final boolean upper = section == 0;
			final double lateral = headOffset(true, upper, rotationStep);
			if (!upper && hasSmallLowerHead()) {
				final VoxelShape lamp = projectedBox(sin, cos, lateral, 1.1, 4.4125, 8.4, 10.6);
				final VoxelShape bracket = projectedBox(sin, cos, lateral / 2, -lateral / 2 + 0.55, 2.75, 6.45, 8.4);
				return VoxelShapes.union(lamp, bracket);
			}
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
