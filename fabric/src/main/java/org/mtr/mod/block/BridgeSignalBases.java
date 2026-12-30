package org.mtr.mod.block;

import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Blocks;
import org.mtr.mod.client.BridgeSignalChunk;
import org.mtr.mod.client.RailNodeIndex;
import org.mtr.mod.structure.BridgeSignalFoot;
import org.mtr.mod.structure.StructureMesh;
import org.mtr.mod.structure.StructureSpan;

import javax.annotation.Nullable;

/** Client-side fittings for an existing bridge. Only keep revision tokens
 * and geometry here. A chunk, its index or the span itself would keep
 * the weakly keyed renderer cache alive after leaving the area. */
public final class BridgeSignalBases {
	private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
	private final int minX, minY, minZ, maxX, maxY, maxZ;
	private final int firstX, firstZ, lastX, lastZ;
	private final Object[] revisions;
	@Nullable private StructureMesh mesh;

	public BridgeSignalBases(StructureSpan span) {
		int x1 = Integer.MAX_VALUE, y1 = Integer.MAX_VALUE, z1 = Integer.MAX_VALUE;
		int x2 = Integer.MIN_VALUE, y2 = Integer.MIN_VALUE, z2 = Integer.MIN_VALUE;
		for (StructureSpan.Frame f : span.frames) {
			final double dx = f.width() * Math.abs(f.nx), dz = f.width() * Math.abs(f.nz);
			x1 = Math.min(x1, (int) Math.floor(f.centre.x - dx));
			x2 = Math.max(x2, (int) Math.floor(f.centre.x + dx));
			y1 = Math.min(y1, (int) Math.floor(f.centre.y - Math.abs(f.rise)/2));
			y2 = Math.max(y2, (int) Math.floor(f.centre.y + Math.abs(f.rise)/2));
			z1 = Math.min(z1, (int) Math.floor(f.centre.z - dz));
			z2 = Math.max(z2, (int) Math.floor(f.centre.z + dz));
		}
		// Include the block beside the edge and its possible neighbours,
		// even when the deck and the signal are in different chunks.
		minX = x1 - 1;
		minY = y1 - 1;
		minZ = z1 - 1;
		maxX = x2 + 1;
		maxY = y2 + 1;
		maxZ = z2 + 1;
		firstX = (minX - 1) >> 4;
		firstZ = (minZ - 1) >> 4;
		lastX = (maxX + 1) >> 4;
		lastZ = (maxZ + 1) >> 4;
		revisions = new Object[(lastX - firstX + 1) * (lastZ - firstZ + 1)];
	}

	@Nullable
	public StructureMesh get(BlockStructure.BlockEntity entity, StructureSpan span) {
		final World world = entity.getWorld2();
		if (world == null) return null;
		final ChunkManager chunks = world.getChunkManager();
		boolean changed = false;
		int i = 0;
		for (int x = firstX; x <= lastX; x++) {
			for (int z = firstZ; z <= lastZ; z++) {
				final RailNodeIndex poles = index(chunks, x, z);
				final Object revision = poles == null ? null : poles.getRevision();
				if (revisions[i] != revision) {
					revisions[i] = revision;
					changed = true;
				}
				i++;
			}
		}
		if (changed) mesh = build(entity, span, world);
		return mesh;
	}

	@Nullable
	private static RailNodeIndex index(ChunkManager chunks, int x, int z) {
		final WorldChunk chunk = chunks.getWorldChunk(x, z, false);
		return chunk == null ? null : ((BridgeSignalChunk) chunk.data).mtr$getBridgeSignalIndex();
	}

	@Nullable
	private StructureMesh build(BlockStructure.BlockEntity entity, StructureSpan span, World world) {
		final ChunkManager chunks = world.getChunkManager();
		final BlockPos origin = entity.getPos2();
		StructureMesh result = null;
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
			final RailNodeIndex poles = index(chunks, cx, cz);
			if (poles == null) continue;
			for (int cy = minY >> 4; cy <= maxY >> 4; cy++) for (int local : poles.getOrBuild(cy)) {
				final int x = (cx << 4) + (local & 15), y = (cy << 4) + (local >> 8), z = (cz << 4) + (local >> 4 & 15);
				if (x < minX || x > maxX || y < minY || y > maxY || z < minZ || z > maxZ) continue;
				final BlockPos post = new BlockPos(x, y, z);
				final BlockState signal = world.getBlockState(post);
				final boolean pole = signal.isOf(Blocks.SIGNAL_POLE.get());
				if (!pole && !(signal.getBlock().data instanceof BlockSignalBase) && !(signal.getBlock().data instanceof BlockVictorianSignalExtension)) continue;
				final BlockPos below = post.down();
				final BlockState support = world.getBlockState(below);
				final boolean standing = deck(support);
				final double trim = trim(signal);
				final BlockPos base;
				if (standing) {
					base = below;
				} else {
					// Only the first bare pole or the shortened bottom of
					// an upright assembly can sit against the side beam.
					if (support.isOf(Blocks.SIGNAL_POLE.get()) || !pole && !(signal.getBlock().data instanceof BlockVictorianSignal && trim > 0)) continue;
					base = side(world, post);
				}
				if (base == null || entity.cell(base) < 256) continue;
				if (!standing && !pole && SignalMount.find(world, post, signal) != null) continue;
				if (result == null) result = new StructureMesh(new Vector(origin.getX(), origin.getY(), origin.getZ()));
				BridgeSignalFoot.add(result, span, x + 0.5, y + trim, z + 0.5, pole);
			}
		}
		return result == null || result.size() == 0 ? null : result.finish();
	}

	private static boolean deck(BlockState state) {
		if (!(state.getBlock().data instanceof BlockStructurePart)) return false;
		final int part = IBlock.getStatePropertySafe(state, BlockStructurePart.PART);
		return part <= 16 || part == BlockStructurePart.PARAPET;
	}

	// Pick a single owner at a staircase corner. Prefer the outward face
	// of the parapet, but a click on its short return is valid too.
	@Nullable
	private static BlockPos side(World world, BlockPos post) {
		BlockPos other = null;
		for (Direction direction : SIDES) {
			final BlockPos neighbour = post.offset(direction);
			final BlockState state = world.getBlockState(neighbour);
			if (!deck(state)) continue;
			if (IBlock.getStatePropertySafe(state, BlockStructurePart.FACING) == direction.getOpposite()) return neighbour;
			other = neighbour;
		}
		return other;
	}

	private static double trim(BlockState state) {
		final BlockVictorianSignal.Variant variant;
		if (state.getBlock().data instanceof BlockVictorianSignal) {
			variant = ((BlockVictorianSignal) state.getBlock().data).variant;
			if (!variant.extendsUp || !BlockVictorianSignal.isExtended(state)) return 0;
		} else if (state.getBlock().data instanceof BlockVictorianSignalExtension) {
			variant = IBlock.getStatePropertySafe(state, BlockVictorianSignalExtension.VARIANT);
			if (variant.extendsUp) return 0;
		} else return 0;
		return IBlock.getStatePropertySafe(state, BlockVictorianSignal.SHORT_POLE) ? variant.shortPoleBottom() / 16 : 0;
	}
}
