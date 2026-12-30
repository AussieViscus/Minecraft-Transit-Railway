package org.mtr.mod.block;

import org.mtr.core.tool.Vector;
import org.mtr.init.StructureBlockEntityBase;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockStructure.BlockEntity;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureFootprint.Column;
import org.mtr.mod.structure.StructureSettings;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.StructureSpan.Frame;

import javax.annotation.Nullable;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

import static org.mtr.mod.block.BlockStructurePart.*;

/** Server-thread terrain transaction. A dry run builds every state and
 * restoration record before the first write. Neither tool settings nor
 * client-supplied coordinates are trusted as a list of blocks to destroy. */
public final class StructureConstruction {
	public enum Result { BUILT, REMOVED, OBSTRUCTED, PROTECTED, NO_GROUND, OVERLAP, INVALID }

	// Send clients every change, suppress shape cascades, drops, falling
	// gravel and fluid ticks on the untouched side of a tunnel lining.
	private static final int FLAGS = 2 | 16 | 32;
	private static final Set<String> COVER = new HashSet<>(Arrays.asList(
			"minecraft:grass", "minecraft:short_grass", "minecraft:tall_grass", "minecraft:fern", "minecraft:large_fern",
			"minecraft:snow", "minecraft:moss_carpet"
	));
	private static final Set<String> TERRAIN = new HashSet<>(Arrays.asList(
			"grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium", "mud", "clay", "gravel", "sand", "red_sand",
			"stone", "granite", "diorite", "andesite", "deepslate", "tuff", "calcite", "dripstone_block", "sandstone", "red_sandstone",
			"grass", "short_grass", "tall_grass", "fern", "large_fern", "snow", "snow_block", "moss_block", "moss_carpet", "water",
			"coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore", "diamond_ore", "emerald_ore",
			"deepslate_coal_ore", "deepslate_iron_ore", "deepslate_copper_ore", "deepslate_gold_ore", "deepslate_redstone_ore",
			"deepslate_lapis_ore", "deepslate_diamond_ore", "deepslate_emerald_ore", "raw_iron_block", "raw_copper_block"
	));
	private static final ThreadLocal<Boolean> EDITING = ThreadLocal.withInitial(() -> false);
	private final World world;
	private final PlayerEntity player;
	private final List<Piece> pieces = new ArrayList<>();
	private final Map<Long, Integer> anchors = new HashMap<>();
	private final Long2ObjectOpenHashMap<Frame> pierStarts = new Long2ObjectOpenHashMap<>();
	private final List<Change> edits = new ArrayList<>();
	private final Map<Object, Boolean> soils = new IdentityHashMap<>();
	private final BlockState air = Blocks.getAirMapped().getDefaultState();
	private BlockPos conflict;
	private int excavated;

	public StructureConstruction(World world, PlayerEntity player) {
		this.world = world;
		this.player = player;
	}

	public String conflict() {
		return conflict == null ? "" : conflict.toShortString();
	}

	public int excavated() {
		return excavated;
	}

	static boolean natural(BlockState state) {
		if (state.isAir()) return true;
		final String name = StructureBlockEntityBase.key(state);
		return name.startsWith("minecraft:") && TERRAIN.contains(name.substring(10));
	}

	static boolean cover(BlockState state) {
		return !state.isAir() && COVER.contains(StructureBlockEntityBase.key(state));
	}

	private boolean allowed(BlockPos p) {
		conflict = p;
		return player.isCreative() && !player.isSpectator() && world.canPlayerModifyAt(player, p);
	}

	public Result build(List<StructureSpan> spans, Collection<Column> footprint) {
		if (spans.isEmpty() || spans.size() > 256 || footprint.isEmpty()) return Result.INVALID;
		for (StructureSpan span : spans) {
			final Piece piece = new Piece(span);
			if (anchors.put(piece.root.asLong(), pieces.size()) != null) return Result.INVALID;
			pieces.add(piece);
			if (span.support >= 0) {
				for (Vector foot : span.feet()) {
					final long key = pierStart(foot).asLong();
					if (pierStarts.put(key, span.frames[span.support]) != null) return Result.OVERLAP;
				}
			}
			// A connecting run's anchor may be unloaded after a restart.
			// Resolve it once per end, before preparing any of the edits.
			if (span.touchesEnd()) {
				StructureBlockEntityBase.nearby(world, piece.root, true, entity -> {
					if (entity instanceof BlockEntity) {
						final BlockEntity other = (BlockEntity) entity;
						if (other.span() != null && span.joins(other.span())) piece.joints.add(other);
					}
				});
			}
		}
		for (Column c : footprint) {
			if (c.owner < 0 || c.owner >= spans.size() || c.low > c.high || (long) c.high - c.low > 24 || !Double.isFinite(c.rail)) return Result.INVALID;
			if (c.overlaps()) return Result.OVERLAP;
			final Result problem = column(c);
			if (problem != null) return problem;
		}
		for (Piece piece : pieces) {
			if (!piece.anchored) return Result.INVALID;
			if (piece.span.support >= 0) {
				final Result problem = pier(piece);
				if (problem != null) return problem;
			}
			if (piece.cells.size() > 16384) return Result.INVALID;
		}
		return commit(Collections.emptyMap());
	}

	@Nullable
	private Result column(Column c) {
		final Piece piece = pieces.get(c.owner);
		final StructureSpan span = piece.span;
		final StructureSettings settings = span.settings;
		final int side = c.side();
		final boolean tunnel = settings.tunnel();
		final boolean open = settings.open(side);
		final boolean wall = c.edge() && !open;
		final Frame frame = span.at(c.distance);
		final Direction out = Direction.fromRotation(Math.toDegrees(Math.atan2(-side * frame.nx, side * frame.nz)));
		final int deck = c.deck();
		final boolean joint = c.distance < 1.5 || c.distance > span.length - 1.5;
		final double offset = Math.abs(c.across) - frame.half;
		final boolean girder = Math.abs(offset) <= (settings.kind == StructureSettings.Kind.STEEL ? 1.48 : 1.85);
		// Elevated bridges retain their original end and node seats.
		// The ground option also allows natural material under the first
		// approach. Both go through the normal permission and palette checks.
		final boolean seat = !tunnel && (joint || Math.abs(offset) < 0.85 &&
				world.getBlockState(new BlockPos(c.x, deck + 1, c.z)).getBlock().data instanceof BlockNode);
		final int bottom = tunnel ? c.low : girder ? deck - 1 : deck;
		final int top = tunnel ? c.high : wall ? deck + 1 : deck;
		// A grass tuft or snow layer above the bank must not obstruct the
		// first parapet or stick up through a flush deck. Only those thin
		// layers may be removed above grade, never a solid block.
		final boolean approach = !tunnel && c.seatsInBank(deck - 1);
		final int limit = approach ? Math.max(top, deck + 2) : top;
		for (int y = bottom; y <= limit; y++) {
			final BlockPos p = new BlockPos(c.x, y, c.z);
			final Integer anchor = anchors.get(p.asLong());
			final boolean bank = approach && c.seatsInBank(y);
			final boolean surface = approach && !bank && c.seatsInBank(y - 2) && cover(world.getBlockState(p));
			if (y > top && !surface) continue;
			final int part;
			if (y > top) {
				part = -1;
			} else if (anchor != null || y == deck) {
				final boolean walkway = tunnel && settings.clearance == StructureSettings.Clearance.BORE && !open &&
						side == (settings.kind == StructureSettings.Kind.METRO ? -1 : 1) && offset > 2.48 && offset < 3.65;
				part = Math.min(16, c.sixteenths() - 16 + (walkway ? 10 : 0));
			} else if (y < deck) {
				part = tunnel ? -1 : GIRDER;
			} else if (!tunnel) {
				part = PARAPET;
			} else if (y == top) {
				part = Math.abs(offset) < 0.85 && Math.round(c.distance) % 6 == 0 ? LIGHT : ROOF;
			} else if (wall) {
				// Light the actual rail, vehicles and side-mounted signals too.
				part = y == deck + 4 && Math.abs(Math.IEEEremainder(c.distance - 1.45, 6)) <= 0.7 ? WALL_LIGHT : WALL;
			} else {
				part = -1;
			}
			final Piece owner = anchor == null ? piece : pieces.get(anchor);
			final Result problem = prepare(owner, p, part, out, anchor != null, joint, tunnel || seat && y <= deck || bank || surface);
			if (problem != null) return problem;
			// On a graded bend a trestle leg may round down into the girder
			// at the low side of its own crosshead. That voxel already has a
			// checked edit and a restoration record. Exclude unrelated levels.
			if (part == GIRDER) {
				final Frame support = pierStarts.get(p.asLong());
				if (support != null && Math.abs(support.s - c.distance) < 4) pierStarts.remove(p.asLong());
			}
		}
		return null;
	}

	private static BlockPos pierStart(Vector foot) {
		return Init.positionToBlockPos(OverheadSupport.blockAt(foot)).down(3);
	}

	@Nullable
	private Result pier(Piece piece) {
		final Vector[] feet = piece.span.feet();
		final int[] bases = new int[feet.length];
		for (int i = 0; i < feet.length; i++) {
			final BlockPos start = pierStart(feet[i]);
			BlockPos cursor = pierStarts.containsKey(start.asLong()) ? start : start.down();
			while (true) {
				conflict = cursor;
				final BlockState state = world.getBlockState(cursor);
				if (state.isOf(Blocks.getVoidAirMapped()) || piece.root.getY() - cursor.getY() >= 510) return Result.NO_GROUND;
				if (!state.isAir() && !state.isOf(Blocks.getWaterMapped()) && state.isSolidBlock(new BlockView(world.data), cursor)) break;
				final Result problem = prepare(piece, cursor, COLUMN, Direction.NORTH, false, false, true);
				if (problem != null) return problem;
				cursor = cursor.down();
			}
			bases[i] = cursor.getY() + 1;
		}
		piece.span = piece.span.supported(bases);
		return null;
	}

	private static boolean equipment(BlockState state) {
		final Object block = state.getBlock().data;
		return block instanceof BlockNode || block instanceof BlockOverhead || block instanceof BlockOverheadSection ||
				block instanceof BlockSignalBase || block instanceof BlockVictorianSignalExtension || block instanceof BlockVictorianPlatform ||
				block instanceof BlockMetroScreen || block instanceof PlatformHelper || state.isOf(org.mtr.mod.Blocks.SIGNAL_POLE.get());
	}

	@Nullable
	private Result prepare(Piece piece, BlockPos p, int part, Direction out, boolean anchor, boolean joint, boolean cut) {
		conflict = p;
		final BlockState before = world.getBlockState(p);
		if (before.isOf(Blocks.getVoidAirMapped())) return Result.OBSTRUCTED;
		if (part < 0 && equipment(before)) return null;
		final boolean structure = before.getBlock().data instanceof BlockStructurePart;
		if (joint && !anchor && (structure || before.isAir())) {
			// Both surveys own the shared half-cell, including any air the
			// first one excavated. Only the last removal restores the soil.
			for (BlockEntity existing : piece.joints) {
				final int cell = existing.cell(p);
				if (cell < (structure ? 256 : 0)) continue;
				if ((cell & 255) >= existing.palette.size()) return Result.INVALID;
				if (!allowed(p)) return Result.PROTECTED;
				if (part >= 0 && !structure) edits.add(new Change(p, before, state(false, part, out)));
				return piece.record(p, existing.palette.get(cell & 255), part >= 0) ? null : Result.INVALID;
			}
		}
		if (part < 0 && before.isAir()) return null;
		if (!allowed(p)) return Result.PROTECTED;
		if (!before.isAir()) {
			if (!cut || world.getBlockEntity(p) != null || !soils.computeIfAbsent(before.getBlock().data, k -> natural(before))) return Result.OBSTRUCTED;
			excavated++;
		}
		final BlockState after = part < 0 ? air : state(anchor, part, out);
		if (!piece.record(p, before, part >= 0)) return Result.INVALID;
		if (anchor) piece.anchored = true;
		edits.add(new Change(p, before, after));
		return null;
	}

	/** Keep the old anchor data alive until every removal has succeeded.
	 * A rejected write (e.g. a claim handler) rolls back in either direction. */
	private Result commit(Map<Long, BlockEntity> lifting) {
		final long run = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
		int written = 0;
		boolean done = false;
		EDITING.set(true);
		try {
			for (Change edit : edits) {
				conflict = edit.p;
				if (world.getBlockState(edit.p).data != edit.before.data || !world.setBlockState(edit.p, edit.after, FLAGS)) return Result.OBSTRUCTED;
				written++;
			}
			if (!lifting.isEmpty()) {
				done = true;
				return Result.REMOVED;
			}
			for (int i = 0; i < pieces.size(); i++) {
				final Piece piece = pieces.get(i);
				final BlockEntity entity = BlockStructure.get(world, piece.root);
				if (entity == null) return Result.INVALID;
				entity.install(piece.span, run, i == 0 ? null : pieces.get(i - 1).root, i + 1 == pieces.size() ? null : pieces.get(i + 1).root,
						piece.cells.toIntArray(), piece.palette);
			}
			done = true;
			return Result.BUILT;
		} finally {
			if (!done) {
				for (int i = written - 1; i >= 0; i--) {
					final Change edit = edits.get(i);
					world.setBlockState(edit.p, edit.before, FLAGS);
					final BlockEntity old = lifting.get(edit.p.asLong());
					if (old != null && old.span() != null) {
						final BlockEntity restored = BlockStructure.get(world, edit.p);
						if (restored != null) restored.install(old.span(), old.run, old.previous, old.next, old.changes, old.palette);
					}
				}
			}
			EDITING.remove();
		}
	}

	@Nullable
	static BlockEntity owner(World world, BlockPos p) {
		final BlockEntity direct = BlockStructure.get(world, p);
		if (direct != null) return direct;
		final BlockEntity[] found = {null};
		StructureBlockEntityBase.nearby(world, p, false, e -> {
			if (found[0] == null && e instanceof BlockEntity && ((BlockEntity) e).cell(p) >= 256) found[0] = (BlockEntity) e;
		});
		return found[0];
	}

	public static long run(World world, BlockPos p) {
		final BlockEntity owner = owner(world, p);
		return owner == null ? 0 : owner.run;
	}

	/** Sneak-use twice to restore a whole run, including its excavated
	 * terrain. Leave any later player-built blocks and surviving joins. */
	public Result remove(BlockPos p, long run) {
		final BlockEntity root = owner(world, p);
		if (root == null || run == 0 || root.run != run) return Result.INVALID;
		final List<BlockEntity> group = new ArrayList<>();
		group.add(root);
		for (boolean forward : new boolean[]{false, true}) {
			BlockEntity current = root;
			while (true) {
				final BlockPos target = forward ? current.next : current.previous;
				if (target == null) break;
				if (!allowed(target)) return Result.PROTECTED;
				final BlockEntity next = BlockStructure.get(world, target);
				if (next == null || next.run != run || group.contains(next) || group.size() >= 256) return Result.INVALID;
				group.add(next);
				current = next;
			}
		}
		final Map<Long, Boolean> shared = others(world, group);
		final Map<Long, BlockEntity> lifting = new HashMap<>();
		for (BlockEntity piece : group) {
			if (piece.span() == null || piece.changes.length == 0) return Result.INVALID;
			lifting.put(piece.getPos2().asLong(), piece);
			for (int cell : piece.changes) {
				final BlockPos target = BlockStructure.unpack(piece.getPos2(), cell);
				final Boolean keep = shared.get(target.asLong());
				if (Boolean.TRUE.equals(keep)) continue;
				if (!allowed(target)) return Result.PROTECTED;
				final BlockState state = world.getBlockState(target);
				if (!((cell & 256) != 0 ? state.getBlock().data instanceof BlockStructurePart : state.isAir())) continue;
				if ((cell & 255) >= piece.palette.size()) return Result.INVALID;
				final BlockState after = keep == null ? piece.palette.get(cell & 255) : air;
				if (state.data != after.data) edits.add(new Change(target, state, after));
			}
		}
		return commit(lifting);
	}

	/** Dismantling a single piece with the pickaxe never fills a tunnel
	 * with terrain. Preserve the links on either side for the removal tool. */
	static void broken(World world, BlockPos p) {
		if (EDITING.get()) return;
		final BlockEntity piece = owner(world, p);
		if (piece == null) return;
		final Map<Long, Boolean> shared = others(world, Collections.singletonList(piece));
		if (piece.previous != null) {
			final BlockEntity prev = BlockStructure.get(world, piece.previous);
			if (prev != null && prev.run == piece.run) {
				prev.next = piece.next;
				prev.markDirty2();
			}
		}
		if (piece.next != null) {
			final BlockEntity next = BlockStructure.get(world, piece.next);
			if (next != null && next.run == piece.run) {
				next.previous = piece.previous;
				next.markDirty2();
			}
		}
		EDITING.set(true);
		try {
			for (int cell : piece.changes) {
				if ((cell & 256) == 0) continue;
				final BlockPos target = BlockStructure.unpack(piece.getPos2(), cell);
				if (target.asLong() != p.asLong() && !Boolean.TRUE.equals(shared.get(target.asLong())) && world.getBlockState(target).getBlock().data instanceof BlockStructurePart) {
					world.setBlockState(target, Blocks.getAirMapped().getDefaultState(), FLAGS);
				}
			}
		} finally {
			EDITING.remove();
		}
	}

	private static Map<Long, Boolean> others(World world, List<BlockEntity> group) {
		final Map<Long, Boolean> result = new HashMap<>();
		final Set<BlockEntity> seen = new HashSet<>(group);
		for (BlockEntity piece : group) {
			StructureBlockEntityBase.nearby(world, piece.getPos2(), piece.span() != null && piece.span().touchesEnd(), e -> {
				if (e instanceof BlockEntity && seen.add((BlockEntity) e)) {
					for (int cell : ((BlockEntity) e).changes) {
						final long key = BlockStructure.unpack(e.getPos2(), cell).asLong();
						if ((cell & 256) != 0) result.put(key, true);
						else result.putIfAbsent(key, false);
					}
				}
			});
		}
		return result;
	}

	private static final class Piece {
		final BlockPos root;
		final IntArrayList cells = new IntArrayList();
		final List<BlockState> palette = new ArrayList<>();
		final List<BlockEntity> joints = new ArrayList<>();
		StructureSpan span;
		boolean anchored;

		Piece(StructureSpan span) {
			this.span = span;
			root = Init.positionToBlockPos(span.anchor);
		}

		boolean record(BlockPos p, BlockState state, boolean solid) {
			if (Math.abs(p.getX() - root.getX()) > 15 || Math.abs(p.getZ() - root.getZ()) > 15 ||
					p.getY() > root.getY() + 24 || p.getY() < root.getY() - 512) return false;
			int index = 0;
			while (index < palette.size() && palette.get(index).data != state.data) index++;
			if (index >= 256) return false;
			if (index == palette.size()) palette.add(state);
			cells.add(BlockStructure.pack(root, p, index, solid));
			return true;
		}
	}

	private static final class Change {
		final BlockPos p;
		final BlockState before, after;

		Change(BlockPos p, BlockState before, BlockState after) {
			this.p = p;
			this.before = before;
			this.after = after;
		}
	}
}
