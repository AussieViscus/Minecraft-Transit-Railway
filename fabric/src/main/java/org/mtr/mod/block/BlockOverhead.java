package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.init.OverheadBlockEntityBase;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mapping.mapper.EntityHelper;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.HolderBase;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.overhead.OverheadSupport.Kind;
import org.mtr.mod.overhead.OverheadSupport.Lane;
import org.mtr.mod.overhead.OverheadWire;
import org.mtr.mod.overhead.OverheadContact;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;

import static org.mtr.mod.overhead.OverheadSupport.MAX_LINK;
import static org.mtr.mod.overhead.OverheadSupport.MAX_NEIGHBOURS;

/** A single creative block item installs the complete mast or portal. Only
 * the foot has persistent data. The upper hit targets have no separate item. */
public final class BlockOverhead extends BlockExtension implements BlockWithEntity {

	private static final IntegerProperty ROTATION = IntegerProperty.of("rotation", 0, 15);
	public final Kind kind;

	public BlockOverhead(Kind kind) {
		super(Blocks.createDefaultBlockSettings(true).dynamicBounds().nonOpaque());
		this.kind = kind;
	}

	@Override
	public void addBlockProperties(List<HolderBase<?>> properties) {
		properties.add(ROTATION);
	}

	@Nullable
	@Override
	public BlockState getPlacementState2(ItemPlacementContext context) {
		final BlockPos pos = context.getBlockPos();
		final PlayerEntity player = context.getPlayer();
		final OverheadSupport support = player != null && player.isSneaking() ?
				OverheadSupport.atYaw(kind, Init.blockPosToPosition(pos), context.getPlayerYaw()) :
				OverheadSupport.manual(kind, Init.blockPosToPosition(pos), context.getPlayerYaw());
		if (!OverheadConstruction.roomForSections(context.getWorld(), context.getPlayer(), support)) return null;
		return getDefaultState2().with(new Property<>(ROTATION.data), Math.floorMod(Math.round(context.getPlayerYaw() / 22.5F), 16));
	}

	@Override
	public void onPlaced2(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.onPlaced2(world, pos, state, placer, stack);
		if (world.isClient()) return;
		final BlockEntity entity = get(world, pos);
		if (entity == null) {
			world.removeBlock(pos, false);
			return;
		}
		// A Ctrl-picked block can carry the original pole's survey and wire
		// offsets. A newly placed item must own only its new footprint.
		entity.links.clear();
		entity.profiles.clear();
		entity.contacts = Collections.emptyMap();
		entity.assembled = false;
		final PlayerEntity player = placer != null && PlayerEntity.isInstance(placer) ? PlayerEntity.cast(placer) : null;
		final float yaw = player != null && player.isSneaking() ? EntityHelper.getYaw(new Entity(player.data)) : IBlock.getStatePropertySafe(state, ROTATION) * 22.5F;
		entity.setGeometry(OverheadSupport.atYaw(kind, Init.blockPosToPosition(pos), yaw));
		OverheadConstruction.installSections(world, player, entity);
	}

	@Override
	public void onStateReplaced2(BlockState state, World world, BlockPos pos, BlockState replacement, boolean moved) {
		if (!world.isClient() && !replacement.isOf(new Block(this))) {
			final BlockEntity entity = get(world, pos);
			if (entity != null) entity.removeAssembly(world);
		}
		super.onStateReplaced2(state, world, pos, replacement, moved);
	}

	// Dynamic selection shapes can look across a chunk boundary. The light
	// worker must never resolve a support or load a chunk to test opacity.
	@Override
	public boolean isTranslucent2(BlockState state, BlockView world, BlockPos pos) {
		return true;
	}

	// Open steelwork hides no adjacent face. Chunk meshes have only a
	// local block view, which may not include the root of a wide truss.
	@Nonnull
	@Override
	public VoxelShape getCullingShape2(BlockState state, BlockView view, BlockPos pos) {
		return VoxelShapes.empty();
	}

	@Nonnull
	@Override
	public VoxelShape getOutlineShape2(BlockState state, BlockView view, BlockPos pos, ShapeContext context) {
		final org.mtr.mapping.holder.BlockEntity holder = view.getBlockEntity(pos);
		if (holder != null && holder.data instanceof BlockEntity) return ((BlockEntity) holder.data).base;
		return Block.createCuboidShape(3, 0, 3, 13, 16, 13);
	}

	@Override
	public void addTooltips(ItemStack stack, @Nullable BlockView world, List<MutableText> tooltip, TooltipContext options) {
		tooltip.add(TextHelper.translatable("tooltip.mtr." + kind.id).formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable("tooltip.mtr.vr_overhead_precise").formatted(TextFormatting.GRAY));
		if (kind.isGantry()) tooltip.add(TextHelper.translatable("tooltip.mtr.vr_signal_gantry").formatted(TextFormatting.GRAY));
		tooltip.add(TextHelper.translatable(kind.isWired() ? "tooltip.mtr.vr_overhead_support" : "gui.mtr.overhead_unwired").formatted(TextFormatting.DARK_AQUA));
	}

	@Nonnull
	@Override
	public BlockEntityExtension createBlockEntity(BlockPos pos, BlockState state) {
		return new BlockEntity(kind, pos, state);
	}

	@Nullable
	public static BlockEntity get(World world, BlockPos pos) {
		final org.mtr.mapping.holder.BlockEntity entity = world.getBlockEntity(pos);
		return entity != null && entity.data instanceof BlockEntity ? (BlockEntity) entity.data : null;
	}

	public static final class BlockEntity extends OverheadBlockEntityBase {
		private final Map<Long, Long> links = new LinkedHashMap<>();
		private final Map<Long, Map<Long, OverheadWire>> profiles = new LinkedHashMap<>();
		private Map<Integer, OverheadContact> contacts = Collections.emptyMap();
		private final Set<Long> view = Collections.unmodifiableSet(links.keySet());
		private OverheadSupport support;
		private VoxelShape base;
		private boolean assembled;

		public BlockEntity(Kind kind, BlockPos pos, BlockState state) {
			super(BlockEntityTypes.OVERHEADS.get(kind).get(), pos, state);
			setGeometry(OverheadSupport.manual(kind, Init.blockPosToPosition(pos), IBlock.getStatePropertySafe(state, ROTATION) * 22.5F));
		}

		public OverheadSupport support() {
			return support;
		}

		@Override
		public Set<Long> links() {
			return view;
		}

		void setGeometry(OverheadSupport support) {
			this.support = support;
			final double x = (support.foot.x - getPos2().getX()) * 16;
			final double z = (support.foot.z - getPos2().getZ()) * 16;
			base = Block.createCuboidShape(x - 5, 0, z - 5, x + 5, 16, z + 5);
		}

		void assembled() {
			assembled = true;
			markDirty2();
		}

		public long lanes(long other) {
			return links.getOrDefault(other, 0L);
		}

		void connect(BlockPos other, long lanes) {
			if (!support.kind.isWired()) return;
			final long key = other.asLong();
			final long previous = lanes(key);
			if ((previous & lanes) != lanes) {
				links.put(key, previous | lanes);
				markDirty2();
			}
		}

		/** Values are immutable snapshots. The renderer uses their identity
		 * to discard stale meshes after a survey, reload or disconnect. */
		public Map<Long, OverheadWire> wires(long other) {
			return profiles.getOrDefault(other, Collections.emptyMap());
		}

		void setWires(long other, Map<Long, OverheadWire> surveyed) {
			if (wires(other).entrySet().containsAll(surveyed.entrySet())) return;
			final Map<Long, OverheadWire> updated = new LinkedHashMap<>(wires(other));
			updated.putAll(surveyed);
			profiles.put(other, Collections.unmodifiableMap(updated));
			markDirty2();
		}

		public Map<Integer, OverheadContact> contacts() {
			return contacts;
		}

		void setContacts(Map<Integer, OverheadContact> values) {
			if (contacts.equals(values)) return;
			contacts = Collections.unmodifiableMap(new LinkedHashMap<>(values));
			markDirty2();
		}

		private void pruneContacts() {
			if (contacts.isEmpty()) return;
			long lanes = 0;
			for (long mask : links.values()) lanes |= mask;
			final Map<Integer, OverheadContact> active = new LinkedHashMap<>();
			for (Map.Entry<Integer, OverheadContact> entry : contacts.entrySet()) {
				for (int i = 0; i < OverheadSupport.SLOTS; i++) {
					if ((lanes & OverheadSupport.lanePair(entry.getKey(), i)) != 0) active.put(entry.getKey(), entry.getValue());
				}
			}
			if (!active.equals(contacts)) contacts = Collections.unmodifiableMap(active);
		}

		/** Retire just the surveyed direct diagonal once it is suspended
		 * from an intermediate arm. Leave other routes on the pair intact. */
		void removeDirect(long key, long mask) {
			final long previous = lanes(key);
			final long keep = previous & ~mask;
			if (keep == previous) return;
			if (keep == 0) links.remove(key);
			else links.put(key, keep);
			final Map<Long, OverheadWire> updated = new LinkedHashMap<>(wires(key));
			updated.keySet().removeIf(bit -> (bit & mask) != 0);
			if (updated.isEmpty()) profiles.remove(key);
			else profiles.put(key, Collections.unmodifiableMap(updated));
			markDirty2();
		}

		void disconnect(BlockPos other) {
			profiles.remove(other.asLong());
			if (links.remove(other.asLong()) != null) {
				pruneContacts();
				markDirty2();
			}
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			super.writeCompoundTag(tag);
			final BlockPos pos = getPos2();
			// Relative coordinates keep the entire assembly portable.
			tag.putDouble("foot_x", support.foot.x - pos.getX());
			tag.putDouble("foot_y", support.foot.y - pos.getY());
			tag.putDouble("foot_z", support.foot.z - pos.getZ());
			tag.putDouble("cross_x", support.dx);
			tag.putDouble("cross_z", support.dz);
			tag.putDouble("spacing", support.spacing);
			tag.putDouble("rise", support.rise);
			if (support.reach != OverheadSupport.OFFSET) tag.putDouble("reach", support.reach);
			if (support.farReach != support.reach) tag.putDouble("far_reach", support.farReach);
			tag.putDouble("shift_0", support.shift0);
			tag.putDouble("shift_1", support.shift1);
			if (support.kind.paired()) {
				for (int i = 0; i < support.kind.lanes; i++) {
					final Lane lane = support.lane(i);
					tag.putDouble("distance_" + i, lane.distance);
					tag.putDouble("level_" + i, lane.level);
					tag.putDouble("along_" + i, lane.along);
					if (i >= 2) tag.putDouble("shift_" + i, lane.shift);
				}
			}
			if (support.kind.isGantry()) tag.putInt("beam_height", support.beamHeight);
			tag.putBoolean("assembled", assembled);
			final long[] offsets = new long[links.size()];
			int index = 0;
			int lanes = 0;
			final long[] channels = new long[links.size()];
			// Keep the legacy arrays byte-compatible. Only a turnout on a
			// 3/4-track gantry needs the additional 20 slots.
			final long[] extra = new long[links.size()];
			boolean extended = false, wide = false;
			for (Map.Entry<Integer, OverheadContact> entry : contacts.entrySet()) {
				final String key = "arm_" + entry.getKey();
				final OverheadContact contact = entry.getValue();
				tag.putBoolean(key, true);
				tag.putDouble(key + "_x", contact.point.x - pos.getX());
				tag.putDouble(key + "_y", contact.point.y - pos.getY());
				tag.putDouble(key + "_z", contact.point.z - pos.getZ());
				tag.putDouble(key + "_angle", contact.angle);
			}
			for (long link : view) {
				long shaped = 0;
				for (Map.Entry<Long, OverheadWire> entry : wires(link).entrySet()) {
					shaped |= entry.getKey();
					tag.putLongArray("wire_" + index + "_" + entry.getKey(), entry.getValue().encode(support.block));
				}
				channels[index] = lanes(link) & 0xFFFF | (shaped & 0xFFFF) << 16;
				extra[index] = lanes(link) >>> 16 | (shaped >>> 16) << 20;
				wide |= extra[index] != 0;
				extended |= channels[index] > 15;
				lanes |= (int) (lanes(link) & 15) << (index * 4);
				final BlockPos other = BlockPos.fromLong(link);
				offsets[index++] = new BlockPos(other.getX() - pos.getX(), other.getY() - pos.getY(), other.getZ() - pos.getZ()).asLong();
			}
			tag.putLongArray("spans", offsets);
			tag.putInt("lanes", lanes);
			if (extended || wide) tag.putLongArray("channels", channels);
			if (wide) tag.putLongArray("wide_channels", extra);
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			super.readCompoundTag(tag);
			final BlockPos pos = getPos2();
			final Position position = Init.blockPosToPosition(pos);
			final Vector foot = new Vector(pos.getX() + tag.getDouble("foot_x"), pos.getY() + tag.getDouble("foot_y"), pos.getZ() + tag.getDouble("foot_z"));
			// Pre-shortening saves have their beam sections and signal stacks
			// two blocks higher. Keep the owner, sockets and removal in sync.
			final int height = tag.getInt("beam_height");
			// Existing manual trusses have only the uniform spacing field.
			final Lane[] geometry = new Lane[support.kind.paired() && tag.contains("distance_0") ? support.kind.lanes : 0];
			for (int i = 0; i < geometry.length; i++) {
				geometry[i] = new Lane(tag.getDouble("distance_" + i), tag.getDouble("level_" + i), tag.getDouble("along_" + i), tag.getDouble("shift_" + i));
			}
			final OverheadSupport loaded = new OverheadSupport(support.kind, foot, tag.getDouble("cross_x"), tag.getDouble("cross_z"),
					tag.getDouble("spacing"), tag.getDouble("rise"), tag.getDouble("shift_0"), tag.getDouble("shift_1"),
					height == 0 && tag.getBoolean("assembled") ? OverheadSupport.LEGACY_BEAM : height, tag.getDouble("reach"), tag.getDouble("far_reach"), geometry);
			if (loaded.valid() && position.equals(loaded.block)) setGeometry(loaded);
			assembled = tag.getBoolean("assembled");
			links.clear();
			profiles.clear();
			contacts = Collections.emptyMap();
			if (!support.kind.isWired()) return;
			final Map<Integer, OverheadContact> heads = new LinkedHashMap<>();
			for (int lane = support.kind.firstArm(); lane < support.kind.limit(); lane++) {
				final String key = "arm_" + lane;
				if (!tag.getBoolean(key)) continue;
				final Vector point = new Vector(pos.getX() + tag.getDouble(key + "_x"), pos.getY() + tag.getDouble(key + "_y"), pos.getZ() + tag.getDouble(key + "_z"));
				final OverheadContact contact = new OverheadContact(point, tag.getDouble(key + "_angle"));
				if (contact.fits(support)) heads.put(lane, contact);
			}
			contacts = Collections.unmodifiableMap(heads);
			// Old saves only carry the low four through bits per neighbour.
			final long[] channels = tag.getLongArray("channels");
			final long[] extra = tag.getLongArray("wide_channels");
			final long[] offsets = tag.getLongArray("spans");
			final int lanes = tag.getInt("lanes");
			for (int index = 0; index < Math.min(MAX_NEIGHBOURS, offsets.length); index++) {
				final long offset = offsets[index];
				final long channel = index < channels.length ? channels[index] : lanes >>> (4 * index) & 15;
				final long wide = index < extra.length ? extra[index] : 0;
				final long mask = channel & 0xFFFF | (wide & 0xFFFFF) << 16;
				final BlockPos delta = BlockPos.fromLong(offset);
				if (mask == 0 || offset == 0 || Math.hypot(Math.hypot(delta.getX(), delta.getZ()), delta.getY()) > MAX_LINK) continue;
				final long link = pos.add(delta.getX(), delta.getY(), delta.getZ()).asLong();
				links.put(link, mask);
				if (index >= channels.length) continue;
				final long shaped = (channel >>> 16 & 0xFFFF | (wide >>> 20 & 0xFFFFF) << 16) & mask;
				if (shaped == 0) continue;
				final Map<Long, OverheadWire> profile = new LinkedHashMap<>();
				for (long bits = shaped; bits != 0; bits &= bits - 1) {
					final long bit = Long.lowestOneBit(bits);
					final OverheadWire wire = OverheadWire.decode(position, tag.getLongArray("wire_" + index + "_" + bit));
					if (wire != null) profile.put(bit, wire);
				}
				if (!profile.isEmpty()) profiles.put(link, Collections.unmodifiableMap(profile));
			}
			pruneContacts();
		}

		private void removeAssembly(World world) {
			for (long link : view) {
				final BlockEntity other = get(world, BlockPos.fromLong(link));
				if (other != null) other.disconnect(getPos2());
			}
			if (!assembled) return;
			// Remove from the root outward. A broken chain cannot cause a second
			// removal or drop, and a different block in the footprint is untouched.
			for (final OverheadSupport.Section section : support.sections()) {
				final BlockPos pos = Init.positionToBlockPos(section.position);
				if (BlockOverheadSection.matches(world.getBlockState(pos), section.part)) world.removeBlock(pos, false);
			}
		}

		@Override
		public double getRenderDistance2() {
			final double distance = support.kind.renderDistance(InitClient.getRenderDistanceInBlocks());
			return distance * distance;
		}
	}
}
