package org.mtr.mod.block;

import org.mtr.core.operation.BlockRails;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.RailNodeChunk;
import org.mtr.mod.data.SignalNodeConnection;
import org.mtr.mod.packet.PacketBlockRails;
import org.mtr.mod.packet.PacketOpenSignalScreen;
import org.mtr.mod.packet.PacketTurnOnBlockEntity;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

public abstract class BlockSignalBase extends BlockExtension implements DirectionHelper, BlockWithEntity {

	public static final EnumProperty<EnumBooleanInverted> IS_22_5 = EnumProperty.of("is_22_5", EnumBooleanInverted.class);
	public static final EnumProperty<EnumBooleanInverted> IS_45 = EnumProperty.of("is_45", EnumBooleanInverted.class);
	public static final IntegerProperty POWER = IntegerProperty.of("power", 0, 15);
	// Retain the ordinary 16-way model and its item orientation. A signal
	// placed on a support also needs its rail height, even on a straight.
	static final BooleanProperty ALIGNED = BooleanProperty.of("aligned");

	private static final int COOLDOWN_1 = 15000;
	private static final int COOLDOWN_2 = COOLDOWN_1 + 15000;
	private static final int COOLDOWN_3 = COOLDOWN_2 + 12000; 
	private static final int ACCEPT_REDSTONE_COOLDOWN = 800;
	private static final int NODE_RADIUS_XZ = 4;
	private static final List<BlockPos> NODE_OFFSETS = new ArrayList<>();

	static {
		for (int z = -NODE_RADIUS_XZ; z <= NODE_RADIUS_XZ; z++) {
			for (int x = -NODE_RADIUS_XZ; x <= NODE_RADIUS_XZ; x++) {
				for (int y = -5; y <= 5; y++) NODE_OFFSETS.add(new BlockPos(x, y, z));
			}
		}
		// Stable ordering keeps the existing facing-dependent choice between equidistant nodes.
		NODE_OFFSETS.sort(Comparator.comparingInt(p -> Math.abs(p.getX()) + Math.abs(p.getY()) + Math.abs(p.getZ())));
	}

	public BlockSignalBase(BlockSettings blockSettings) {
		super(blockSettings);
		setDefaultState2(getDefaultState2().with(new Property<>(ALIGNED.data), false));
	}

	@Nonnull
	@Override
	public ActionResult onUse2(BlockState state, World world, BlockPos pos, PlayerEntity player, Hand hand, BlockHitResult hit) {
		return IBlock.checkHoldingBrush(world, player, () -> {
			final BlockEntity entity = world.getBlockEntity(pos);
			if (entity != null && entity.data instanceof BlockEntityBase) {
				final BlockEntityBase signal = (BlockEntityBase) entity.data;
				signal.markDirty2();
				Init.REGISTRY.sendPacketToClient(ServerPlayerEntity.cast(player), new PacketOpenSignalScreen(pos, signal.isDoubleSided && isViewingBack(state, pos, player)));
			}
		});
	}

	@Override
	public BlockState getPlacementState2(ItemPlacementContext ctx) {
		final SignalMount mount = SignalMount.placement(ctx, this);
		if (mount == null) return placementFacing(ctx.getPlayerYaw());
		return placementFacing(mount.yaw(ctx.getPlayerYaw())).with(new Property<>(ALIGNED.data), true);
	}

	public static boolean isAligned(BlockState state) {
		return IBlock.getStatePropertySafe(state, ALIGNED);
	}

	public static BlockState modelState(BlockState state) {
		return state.with(new Property<>(ALIGNED.data), false);
	}

	@Nonnull
	@Override
	public BlockRenderType getRenderType2(BlockState state) {
		return isAligned(state) ? BlockRenderType.getEntityblockAnimatedMapped() : BlockRenderType.getModelMapped();
	}

	protected final BlockState placementFacing(float yaw) {
		final int quadrant = Angle.getQuadrant(yaw, true);
		return getDefaultState2().with(new Property<>(FACING.data), Direction.fromHorizontal(quadrant / 4).data).with(new Property<>(IS_45.data), EnumBooleanInverted.fromBoolean(quadrant % 4 >= 2)).with(new Property<>(IS_22_5.data), EnumBooleanInverted.fromBoolean(quadrant % 2 == 1));
	}

	@Override
	public boolean emitsRedstonePower2(BlockState blockState) {
		return true;
	}

	@Override
	public int getWeakRedstonePower2(BlockState state, BlockView world, BlockPos pos, Direction direction) {
		return IBlock.getStatePropertySafe(state, POWER);
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(FACING);
		properties.add(IS_22_5);
		properties.add(IS_45);
		properties.add(POWER);
		properties.add(ALIGNED);
	}

	public void power(World world, BlockState state, BlockPos pos, int level) {
		final int oldPowered = IBlock.getStatePropertySafe(state, POWER);
		if (oldPowered != level) {
			world.setBlockState(pos, state.with(new Property<>(POWER.data), level));
		}
	}

	public static float getAngle(BlockState state) {
		return IBlock.getStatePropertySafe(state, DirectionHelper.FACING).asRotation() + (IBlock.getStatePropertySafe(state, BlockSignalBase.IS_22_5).booleanValue ? 22.5F : 0) + (IBlock.getStatePropertySafe(state, BlockSignalBase.IS_45).booleanValue ? 45 : 0);
	}

	public static float getAngle(World world, BlockPos pos) {
		final BlockState state = world.getBlockState(pos);
		if (isAligned(state)) {
			final BlockEntity entity = world.getBlockEntity(pos);
			if (entity != null && entity.data instanceof BlockEntityBase) return ((BlockEntityBase) entity.data).angle(world);
		}
		return getAngle(state);
	}

	public static boolean isViewingBack(BlockState state, BlockPos pos, PlayerEntity player) {
		final double angle = Math.toRadians(isAligned(state) ? getAngle(player.getEntityWorld(), pos) : getAngle(state));
		// The renderer puts the front lenses on local negative Z and rotates the model by -angle.
		final double dx = player.getX() - (pos.getX() + 0.5);
		final double dz = player.getZ() - (pos.getZ() + 0.5);
		return dz * Math.cos(angle) - dx * Math.sin(angle) > 0;
	}

	@Nullable
	public static BlockPos getNodePos(World world, BlockPos pos, Direction facing) {
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof BlockEntityBase) {
			final BlockEntityBase signal = (BlockEntityBase) entity.data;
			final boolean back = signal.isDoubleSided && facing == Direction.fromRotation(signal.angle(world) + 270);
			return signal.resolveNode(world, back, facing);
		}
		return findNode(world, BlockOverheadSection.signalOrigin(world, pos), facing);
	}

	@Nullable
	private static BlockPos findNode(World world, BlockPos pos, Direction facing) {
		final Direction right = facing.rotateYClockwise();
		for (BlockPos offset : NODE_OFFSETS) {
			final BlockPos check = pos.up(offset.getY()).offset(right, offset.getX()).offset(facing, offset.getZ());
			if (world.isChunkLoaded(check.getX() >> 4, check.getZ() >> 4) && SignalNodeConnection.isNode(world.getBlockState(check).getBlock().data)) return check;
		}
		return null;
	}

	public static abstract class BlockEntityBase extends BlockEntityExtension {

		// Never restore the server's identity from a save, item tag or pasted block.
		private final long editToken = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
		private long syncedEditToken;
		private static final String KEY_EDIT_TOKEN = "signal_edit_token";
		private long lastOccupiedTime1;
		private long lastOccupiedTime2;
		private int oldRedstoneLevel;
		private long lastAcceptedRedstoneTime;
		private boolean acceptRedstone;
		private boolean outputRedstone;
		public final boolean isDoubleSided;

		@Nullable private BlockPos frontNode, backNode;
		private BlockPos[] renderNodes;
		private Object[] nodeChunkRevisions;
		private float nodeSearchAngle = Float.NaN;
		private int nodeSearchY = Integer.MIN_VALUE;
		private long lastMountCheck = Long.MIN_VALUE;
		private long mountTick = Long.MIN_VALUE;
		@Nullable private SignalMount mount;

		private final IntAVLTreeSet signalColors1 = new IntAVLTreeSet();
		private final IntAVLTreeSet signalColors2 = new IntAVLTreeSet();

		private static final String KEY_ACCEPT_REDSTONE = "accept_redstone";
		private static final String KEY_OUTPUT_REDSTONE = "output_redstone";
		private static final String KEY_SIGNAL_COLORS_1 = "signal_colors_1";
		private static final String KEY_SIGNAL_COLORS_2 = "signal_colors_2";

		public BlockEntityBase(BlockEntityType<?> type, boolean isDoubleSided, BlockPos pos, BlockState state) {
			super(type, pos, state);
			this.isDoubleSided = isDoubleSided;
		}

		public long getEditToken() {
			final World world = getWorld2();
			return world != null && world.isClient() ? syncedEditToken : editToken;
		}

		@Nullable
		public BlockPos getNodeOverride(boolean back) {
			return back ? backNode : frontNode;
		}

		public void setNodeOverride(boolean back, @Nullable BlockPos node) {
			if (back && !isDoubleSided || Objects.equals(node, getNodeOverride(back)) || node != null && !SignalNodeConnection.inRange(getPos2(), node)) return;
			if (back) backNode = node;
			else frontNode = node;
			nodeSearchAngle = Float.NaN;
			onNodeChanged(back);
			markDirty2();
		}

		protected void onNodeChanged(boolean back) {
			if (back) lastOccupiedTime2 = 0;
			else lastOccupiedTime1 = 0;
		}

		/** A missing or unloaded override stays disconnected until that exact node returns. */
		@Nullable
		public BlockPos resolveNode(World world, boolean back, Direction facing) {
			final BlockPos override = getNodeOverride(back);
			return override == null ? findNode(world, BlockOverheadSection.signalOrigin(world, getPos2()), facing) : fixedNode(world, override);
		}

		@Nullable
		private static BlockPos fixedNode(World world, BlockPos override) {
			return SignalNodeConnection.available(world, override) ? override : null;
		}

		/** Share a single survey lookup between the housing, lights, support
		 * mesh and rail search. A late-loading truss can restore its angle. */
		@Nullable
		public SignalMount mount(World world) {
			final long tick = world.getTime();
			if (tick != mountTick) {
				mountTick = tick;
				final SignalMount current = SignalMount.find(world, getPos2(), getCachedState2());
				if (current == null || !current.same(mount)) mount = current;
			}
			return mount;
		}

		public float angle(World world) {
			final BlockState state = getCachedState2();
			final float model = getAngle(state);
			final SignalMount support = isAligned(state) ? mount(world) : null;
			// Keep the correction close to the baked variant across north.
			return support == null ? model : model + (float) Math.IEEEremainder(support.yaw(model) - model, 360);
		}

		// Minecraft 1.16 checks the squared distance on the block entity itself.
		@Override
		public double getRenderDistance2() {
			final double distance = InitClient.getRenderDistanceInBlocks();
			return distance * distance;
		}

		@Nullable
		public BlockPos getRenderNode(World world, boolean back) {
			return getRenderNodes(world, angle(world))[back ? 1 : 0];
		}

		/** Client render-thread lookup. Each face can have a cached null (no node). */
		public BlockPos[] getRenderNodes(World world, float angle) {
			final BlockPos pos = getPos2();
			final int minChunkX = (pos.getX() - NODE_RADIUS_XZ) >> 4, maxChunkX = (pos.getX() + NODE_RADIUS_XZ) >> 4;
			final int minChunkZ = (pos.getZ() - NODE_RADIUS_XZ) >> 4, maxChunkZ = (pos.getZ() + NODE_RADIUS_XZ) >> 4;
			if (renderNodes == null) {
				renderNodes = new BlockPos[isDoubleSided ? 2 : 1];
				nodeChunkRevisions = new Object[(maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1)];
			}

			// Exact targets may lie outside every chunk covered by the automatic cache.
			if (frontNode != null) renderNodes[0] = fixedNode(world, frontNode);
			if (backNode != null) renderNodes[1] = fixedNode(world, backNode);
			if (frontNode != null && (!isDoubleSided || backNode != null)) return renderNodes;

			boolean changed = angle != nodeSearchAngle;
			// Adding or removing a portal need not change any rail node. Check
			// for a mount change once a tick, retaining the cached search results.
			final long tick = world.getTime();
			if (changed || tick != lastMountCheck) {
				lastMountCheck = tick;
				final int height = BlockOverheadSection.signalOrigin(world, pos).getY();
				changed |= height != nodeSearchY;
				nodeSearchY = height;
			}
			final ChunkManager chunks = world.getChunkManager();
			int index = 0;
			for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
				for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
					final WorldChunk chunk = chunks.getWorldChunk(chunkX, chunkZ, false);
					final Object revision = chunk == null ? null : ((RailNodeChunk) chunk.data).mtr$getRailNodeIndex().getRevision();
					if (nodeChunkRevisions[index] != revision) {
						nodeChunkRevisions[index] = revision;
						changed = true;
					}
					index++;
				}
			}

			if (changed) {
				nodeSearchAngle = angle;
				for (int face = 0; face < renderNodes.length; face++) {
					if (getNodeOverride(face == 1) != null) continue;
					renderNodes[face] = findNode(world, pos.up(nodeSearchY - pos.getY()), Direction.fromRotation(angle + face * 180 + 90));
				}
			}
			return renderNodes;
		}

		@Override
		public void readCompoundTag(CompoundTag compoundTag) {
			syncedEditToken = compoundTag.getLong(KEY_EDIT_TOKEN);
			final BlockPos front = SignalNodeConnection.read(compoundTag, false, getPos2());
			final BlockPos back = isDoubleSided ? SignalNodeConnection.read(compoundTag, true, getPos2()) : null;
			if (!Objects.equals(frontNode, front) || !Objects.equals(backNode, back)) nodeSearchAngle = Float.NaN;
			frontNode = front;
			backNode = back;
			acceptRedstone = compoundTag.getBoolean(KEY_ACCEPT_REDSTONE);
			outputRedstone = compoundTag.getBoolean(KEY_OUTPUT_REDSTONE);
			signalColors1.clear();
			for (final int color : compoundTag.getIntArray(KEY_SIGNAL_COLORS_1)) {
				signalColors1.add(color);
			}
			signalColors2.clear();
			for (final int color : compoundTag.getIntArray(KEY_SIGNAL_COLORS_2)) {
				signalColors2.add(color);
			}
			super.readCompoundTag(compoundTag);
		}

		@Override
		public void writeCompoundTag(CompoundTag compoundTag) {
			compoundTag.putLong(KEY_EDIT_TOKEN, getEditToken());
			SignalNodeConnection.write(compoundTag, false, frontNode);
			SignalNodeConnection.write(compoundTag, true, backNode);
			compoundTag.putBoolean(KEY_ACCEPT_REDSTONE, acceptRedstone);
			compoundTag.putBoolean(KEY_OUTPUT_REDSTONE, outputRedstone);
			compoundTag.putIntArray(KEY_SIGNAL_COLORS_1, new ArrayList<>(signalColors1));
			compoundTag.putIntArray(KEY_SIGNAL_COLORS_2, new ArrayList<>(signalColors2));
			super.writeCompoundTag(compoundTag);
		}

		public void setData(boolean acceptRedstone, boolean outputRedstone, IntAVLTreeSet signalColors, boolean isBackSide) {
			this.acceptRedstone = acceptRedstone;
			this.outputRedstone = outputRedstone;
			getSignalColors(isBackSide).clear();
			getSignalColors(isBackSide).addAll(signalColors);
			markDirty2();
		}

		public boolean getAcceptRedstone() {
			return acceptRedstone;
		}

		public boolean getOutputRedstone() {
			return outputRedstone && !acceptRedstone;
		}

		public IntAVLTreeSet getSignalColors(boolean isBackSide) {
			return isBackSide ? signalColors2 : signalColors1;
		}

		public int getActualAspect(boolean occupied, boolean isBackSide) {
    		final long currentTime = System.currentTimeMillis();
   				if (occupied) {
        			if (isBackSide) {
            			lastOccupiedTime2 = currentTime;
        			} else {
            			lastOccupiedTime1 = currentTime;
        			}
        			return 1; // Aspect 1: Occupied
    			} else {
        			final long difference = currentTime - (isBackSide ? lastOccupiedTime2 : lastOccupiedTime1);
        			if (difference < COOLDOWN_1) {
            			return 2; // Aspect 2: Immediately after occupied
        			} else if (difference < COOLDOWN_2) {
            			return 3; // Aspect 3: After COOLDOWN_1
        			} else if (difference < COOLDOWN_3) {
            			return 4; // Aspect 4: After COOLDOWN_2
        			} else {
            			return 5; // Aspect 5: After COOLDOWN_3 (Final Clear State)
        			}
    			}
			}

		public int getRedstoneAspect(int displayedAspect, boolean isBackSide) {
			return displayedAspect;
		}

		public void checkForRedstoneUpdate(int redstoneLevel, ObjectArrayList<String> railIds1, ObjectArrayList<String> railIds2) {
			final int newRedstoneLevel = getOutputRedstone() ? redstoneLevel : 0;
			if (oldRedstoneLevel != newRedstoneLevel) {
				oldRedstoneLevel = newRedstoneLevel;
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketTurnOnBlockEntity(getPos2(), newRedstoneLevel));
			}

			final long currentTime = System.currentTimeMillis();
			final World world = getWorld2();

			if (getAcceptRedstone() && currentTime - lastAcceptedRedstoneTime > ACCEPT_REDSTONE_COOLDOWN && world != null) {
				lastAcceptedRedstoneTime = currentTime;
				for (final Direction direction : Direction.values()) {
					if (world.isEmittingRedstonePower(getPos2().offset(direction.getOpposite()), direction)) {
						if (!railIds1.isEmpty()) {
							InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketBlockRails(new BlockRails(railIds1, new IntArrayList(signalColors1))));
						}
						if (!railIds2.isEmpty()) {
							InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketBlockRails(new BlockRails(railIds2, new IntArrayList(signalColors2))));
						}
						break;
					}
				}
			}
		}
	}

	public enum EnumBooleanInverted implements StringIdentifiable {

		FALSE(false), TRUE(true);
		public final boolean booleanValue;

		EnumBooleanInverted(boolean booleanValue) {
			this.booleanValue = booleanValue;
		}

		@Nonnull
		@Override
		public String asString2() {
			return String.valueOf(booleanValue);
		}

		private static EnumBooleanInverted fromBoolean(boolean value) {
			return value ? TRUE : FALSE;
		}
	}
}
