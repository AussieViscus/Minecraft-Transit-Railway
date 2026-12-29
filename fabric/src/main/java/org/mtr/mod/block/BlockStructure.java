package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.init.StructureBlockEntityBase;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mapping.mapper.BlockWithEntity;
import org.mtr.mod.BlockEntityTypes;
import org.mtr.mod.Init;
import org.mtr.mod.structure.StructureSettings;
import org.mtr.mod.structure.StructureSpan;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The centre deck block owns a span (at most eight metres), its original
 * terrain palette and the links for lifting a whole surveyed run. */
public final class BlockStructure extends BlockStructurePart implements BlockWithEntity {
	public static final int RENDER_DISTANCE = 256;

	@Nonnull
	@Override
	public BlockEntityExtension createBlockEntity(BlockPos pos, BlockState state) {
		return new BlockEntity(pos, state);
	}

	@Nullable
	static BlockEntity get(World world, BlockPos pos) {
		final org.mtr.mapping.holder.BlockEntity value = world.getBlockEntity(pos);
		return value != null && value.data instanceof BlockEntity ? (BlockEntity) value.data : null;
	}

	static int pack(BlockPos base, BlockPos p, int palette, boolean solid) {
		return (p.getX() - base.getX() + 32) << 26 | (p.getZ() - base.getZ() + 32) << 20 |
				(p.getY() - base.getY() + 512) << 10 | (solid ? 256 : 0) | palette;
	}

	static BlockPos unpack(BlockPos base, int value) {
		return base.add((value >>> 26) - 32, (value >> 10 & 1023) - 512, (value >> 20 & 63) - 32);
	}

	public static final class BlockEntity extends StructureBlockEntityBase {
		@Nullable private StructureSpan span;
		long run;
		@Nullable BlockPos previous, next;
		int[] changes = new int[0];
		final List<BlockState> palette = new ArrayList<>();

		public BlockEntity(BlockPos pos, BlockState state) {
			super(BlockEntityTypes.VR_STRUCTURE.get(), pos, state);
		}

		@Nullable
		public StructureSpan span() {
			return span;
		}

		/** Reuse the saved terrain when compiling the ground approach.
		 * Air beneath a raised span and water between piers stay open. */
		public Set<Position> bankCells() {
			if (span == null || span.settings.bridgeStart != StructureSettings.BridgeStart.GROUND) return Collections.emptySet();
			final boolean[] solid = new boolean[palette.size()];
			for (int i = 0; i < solid.length; i++) {
				final BlockState state = palette.get(i);
				solid[i] = !state.isAir() && !state.isOf(Blocks.getWaterMapped()) && !StructureConstruction.cover(state);
			}
			final Set<Position> result = new HashSet<>();
			final BlockPos base = getPos2();
			for (int cell : changes) {
				if ((cell & 256) != 0 && solid[cell & 255]) result.add(Init.blockPosToPosition(unpack(base, cell)));
			}
			return result;
		}

		void install(StructureSpan span, long id, @Nullable BlockPos previous, @Nullable BlockPos next, int[] changes, List<BlockState> palette) {
			this.span = span;
			run = id;
			this.previous = previous;
			this.next = next;
			this.changes = changes;
			this.palette.addAll(palette);
			markDirty2();
		}

		int cell(BlockPos target) {
			final BlockPos base = getPos2();
			if (Math.abs(target.getX() - base.getX()) > 15 || Math.abs(target.getZ() - base.getZ()) > 15 ||
					target.getY() < base.getY() - 512 || target.getY() > base.getY() + 24) return -1;
			final int offset = pack(base, target, 0, false) >>> 10;
			for (int entry : changes) if ((entry >>> 10) == offset) return entry & 511;
			return -1;
		}

		@Override
		protected int lowestPoint() {
			int y = getPos2().getY() - 8;
			if (span != null) for (int bottom : span.foundations) y = Math.min(y, bottom);
			return y;
		}

		@Override
		public double getRenderDistance2() {
			return RENDER_DISTANCE * RENDER_DISTANCE;
		}

		@Override
		public void writeCompoundTag(CompoundTag tag) {
			super.writeCompoundTag(tag);
			if (span == null) return;
			tag.putLongArray("rings", span.encode());
			tag.putIntArray("foundations", span.foundations);
			tag.putLong("run", run);
			saveLink(tag, "previous", previous);
			saveLink(tag, "next", next);
			tag.putIntArray("cells", changes);
			tag.putInt("materials", palette.size());
			for (int i = 0; i < palette.size(); i++) {
				final BlockState state = palette.get(i);
				tag.putString("material_" + i, key(state));
				tag.putInt("variant_" + i, variant(state));
			}
		}

		private void saveLink(CompoundTag tag, String key, @Nullable BlockPos target) {
			if (target == null) return;
			final BlockPos base = getPos2();
			tag.putLong(key, BlockPos.asLong(target.getX() - base.getX(), target.getY() - base.getY(), target.getZ() - base.getZ()));
		}

		@Nullable
		private BlockPos link(long relative) {
			final BlockPos delta = BlockPos.fromLong(relative);
			if (relative == 0 || Math.abs(delta.getX()) > 2048 || Math.abs(delta.getZ()) > 2048 || Math.abs(delta.getY()) > 512) return null;
			return getPos2().add(delta.getX(), delta.getY(), delta.getZ());
		}

		@Override
		public void readCompoundTag(CompoundTag tag) {
			super.readCompoundTag(tag);
			span = StructureSpan.decode(Init.blockPosToPosition(getPos2()), tag.getLongArray("rings"), tag.getIntArray("foundations"));
			run = tag.getLong("run");
			previous = link(tag.getLong("previous"));
			next = link(tag.getLong("next"));
			palette.clear();
			final int size = Math.min(256, tag.getInt("materials"));
			for (int i = 0; i < size; i++) {
				final BlockState state = restore(tag.getString("material_" + i), tag.getInt("variant_" + i));
				palette.add(state != null && StructureConstruction.natural(state) ? state : Blocks.getAirMapped().getDefaultState());
			}
			final int[] cells = tag.getIntArray("cells");
			changes = new int[0];
			if (span == null || cells.length > 16384 || size == 0) return;
			final BlockPos base = getPos2();
			boolean anchored = false;
			for (int cell : cells) {
				final BlockPos p = unpack(base, cell);
				if (Math.abs(p.getX() - base.getX()) > 15 || Math.abs(p.getZ() - base.getZ()) > 15 ||
						p.getY() > base.getY() + 24 || (cell & 255) >= size) return;
				if (p.asLong() == base.asLong() && (cell & 256) != 0) anchored = true;
			}
			if (anchored) changes = cells;
		}
	}
}
