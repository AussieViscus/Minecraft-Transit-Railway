package org.mtr.mod.block;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Blocks;
import org.mtr.mod.Init;
import org.mtr.mod.overhead.OverheadLayout;
import org.mtr.mod.overhead.OverheadWire;
import org.mtr.mod.overhead.OverheadContact;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.overhead.OverheadSupport.Kind;
import org.mtr.mod.overhead.OverheadSupport.Section;

import javax.annotation.Nullable;
import java.util.*;

import static org.mtr.mod.overhead.OverheadSupport.*;

/** World edits run on the server thread. Prepare all posts and links first,
 * check every occupied cell, then install the assemblies and finally the spans. */
public final class OverheadConstruction {

	public enum Result { BUILT, LINKED, UNLINKED, UNCHANGED, OBSTRUCTED, PROTECTED, TOO_FAR, TOO_MANY, UNWIRED, NO_CLEARANCE, INVALID }

	private final World world;
	private final PlayerEntity player;
	private final Map<Position, OverheadSupport> additions = new LinkedHashMap<>();
	private static final class Pending {
		long mask, retire;
		final Map<Long, OverheadWire> profiles = new LinkedHashMap<>();
	}

	private final Map<Position, Map<Position, Pending>> links = new LinkedHashMap<>();
	private final Map<Position, OverheadSupport> adjustments = new HashMap<>();
	private final Map<Position, Map<Integer, OverheadContact>> contacts = new HashMap<>();
	private final Set<Position> occupied = new HashSet<>();
	@Nullable private BlockPos conflict;
	private int linkCount;

	public OverheadConstruction(World world, PlayerEntity player) {
		this.world = world;
		this.player = player;
	}

	public int count() {
		return additions.size();
	}

	public int linkCount() {
		return linkCount;
	}

	@Nullable
	public BlockPos conflict() {
		return conflict;
	}

	private static boolean clear(World world, @Nullable PlayerEntity player, BlockPos pos, BlockState state) {
		final BlockState existing = world.getBlockState(pos);
		return existing.isAir() && !existing.isOf(org.mtr.mapping.holder.Blocks.getVoidAirMapped()) &&
				(player == null || world.canPlayerModifyAt(player, pos)) && world.canPlace(state, pos, ShapeContext.absent());
	}

	static boolean roomForSections(World world, @Nullable PlayerEntity player, OverheadSupport support) {
		for (Section section : support.sections()) {
			final BlockPos pos = Init.positionToBlockPos(section.position);
			if (!clear(world, player, pos, BlockOverheadSection.state(world, pos, section.part))) return false;
		}
		return true;
	}

	static boolean installSections(World world, @Nullable PlayerEntity player, BlockOverhead.BlockEntity entity) {
		final List<Section> placed = new ArrayList<>();
		for (Section section : entity.support().sections()) {
			final BlockPos pos = Init.positionToBlockPos(section.position);
			final BlockState state = BlockOverheadSection.state(world, pos, section.part);
			if (!clear(world, player, pos, state) || !world.setBlockState(pos, state)) {
				world.removeBlock(entity.getPos2(), false);
				for (Section previous : placed) {
					final BlockPos cell = Init.positionToBlockPos(previous.position);
					if (BlockOverheadSection.matches(world.getBlockState(cell), previous.part)) world.removeBlock(cell, false);
				}
				return false;
			}
			placed.add(section);
		}
		entity.assembled();
		return true;
	}

	private static boolean inRange(BlockPos a, BlockPos b) {
		return Math.hypot(Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()), a.getY() - b.getY()) <= MAX_LINK;
	}

	public Result manual(BlockPos first, BlockPos second, boolean remove) {
		if (world.isClient() || player.isSpectator() || first.asLong() == second.asLong()) return Result.INVALID;
		if (!inRange(first, second)) return Result.TOO_FAR;
		final BlockOverhead.BlockEntity a = BlockOverhead.get(world, first);
		final BlockOverhead.BlockEntity b = BlockOverhead.get(world, second);
		if (a == null || b == null) return Result.INVALID;
		if (!a.support().kind.isWired() || !b.support().kind.isWired()) return Result.UNWIRED;
		if (!world.canPlayerModifyAt(player, first) || !world.canPlayerModifyAt(player, second)) return Result.PROTECTED;
		final boolean connected = a.links().contains(second.asLong()) && b.links().contains(first.asLong());
		if (remove) {
			a.disconnect(second);
			b.disconnect(first);
			return connected ? Result.UNLINKED : Result.UNCHANGED;
		}
		final long lanes = a.support().connections(b.support());
		final long reverse = reverseLanes(lanes);
		if ((a.lanes(second.asLong()) & lanes) == lanes && (b.lanes(first.asLong()) & reverse) == reverse) return Result.UNCHANGED;
		if ((!a.links().contains(second.asLong()) && a.links().size() >= MAX_NEIGHBOURS) ||
				(!b.links().contains(first.asLong()) && b.links().size() >= MAX_NEIGHBOURS)) return Result.TOO_MANY;
		a.connect(second, lanes);
		b.connect(first, reverse);
		return Result.LINKED;
	}

	/** The nearest contact may belong to a different support type, or the
	 * far leg of a portal. On a diagonal, rounding the parallel rail nodes
	 * can put a shared foot one cell off the nominal three-block offset. */
	@Nullable
	private OverheadSupport existing(OverheadSupport proposed, int lane) {
		// A middle lane can lie well beyond the normal leg search, especially
		// where a single mast survey meets a skewed four-track truss.
		final Vector wire = proposed.alignment(lane);
		final BlockView view = new BlockView(world.data);
		// A staggered terminal clamp need not be directly under its beam
		// or either foot. A repeated survey knows the exact owner already.
		final OverheadSupport owner = existing(proposed, lane, view, Init.positionToBlockPos(proposed.block));
		if (owner != null) return owner;
		for (int height : new int[]{BEAM, LEGACY_BEAM}) {
			final BlockPos beam = Init.positionToBlockPos(blockAt(wire.add(0, height - CONTACT, 0)));
			final OverheadSupport match = existing(proposed, lane, view, beam);
			if (match != null) return match;
		}
		final OverheadSupport normal = existing(proposed, lane, OFFSET);
		if (normal != null) return normal;
		// A previous junction survey can have shifted a foot farther out.
		for (double reach = OFFSET + 2; reach <= MAX_PORTAL_REACH + 1; reach += 2) {
			final OverheadSupport extended = existing(proposed, lane, reach);
			if (extended != null) return extended;
		}
		// A narrower continuation may meet a wider truss with a different
		// centre. Trace the short length of the projecting arm back to the
		// beam. The exact rail registration still has to match.
		for (double d = 0.5; d <= OverheadSupport.maxStagger(4) + 0.5; d += 0.5) {
			for (int side = -1; side <= 1; side += 2) {
				final Position cell = blockAt(wire.add(proposed.dz * d * side, BEAM - CONTACT, -proposed.dx * d * side));
				final OverheadSupport match = existing(proposed, lane, view, Init.positionToBlockPos(cell));
				if (match != null) return match;
			}
		}
		return null;
	}

	@Nullable
	private OverheadSupport existing(OverheadSupport proposed, int lane, double reach) {
		final Vector wire = proposed.alignment(lane);
		final BlockView view = new BlockView(world.data);
		final Position left = blockAt(wire.add(-reach * proposed.dx, -CONTACT, -reach * proposed.dz));
		final Position right = blockAt(wire.add(reach * proposed.dx, -CONTACT, reach * proposed.dz));
		// First check the two nominal cells, then the eight neighbours of
		// each. Probe one block up so a fractional grade on either track
		// resolves to the post even when the two foot heights round apart.
		for (int i = 0; i < 9; i++) {
			final int index = (i + 4) % 9;
			final int x = index % 3 - 1;
			final int z = index / 3 - 1;
			for (int side = 0; side < 2; side++) {
				final BlockPos pos = Init.positionToBlockPos((side == 0 ? left : right).offset(x, 1, z));
				final OverheadSupport match = existing(proposed, lane, view, pos);
				if (match != null) return match;
			}
		}
		return null;
	}

	@Nullable
	private OverheadSupport existing(OverheadSupport proposed, int lane, BlockView view, BlockPos pos) {
		final BlockPos root = BlockOverheadSection.root(view, pos);
		if (root == null) return null;
		final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, root);
		if (entity == null || !entity.support().kind.isWired()) return null;
		final OverheadSupport support = adjustments.getOrDefault(entity.support().block, entity.support());
		final Vector wire = proposed.alignment(lane);
		final double dot = support.dx * proposed.dx + support.dz * proposed.dz;
		final int index = support.laneAt(wire);
		if (Math.abs(dot) < 0.65 || support.alignment(index).distanceTo(wire) >= 0.16) return null;
		// At a straight-to-curve join keep the larger adjustment, regardless
		// of build order or which end owns the existing beam.
		final double shift = proposed.shift(lane) * (dot < 0 ? -1 : 1);
		if (Math.abs(shift) <= Math.abs(support.shift(index)) + 1E-6) return support;
		final OverheadSupport adjusted = support.withShift(index, shift);
		adjustments.put(support.block, adjusted);
		return adjusted;
	}

	private OverheadSupport add(OverheadSupport support) {
		final OverheadSupport other = additions.putIfAbsent(support.block, support);
		if (other == null) return support;
		if (!other.matches(support)) conflict = Init.positionToBlockPos(support.block);
		return other;
	}

	private OverheadSupport[] resolve(OverheadSupport support, OverheadLayout.Plan plan) {
		final OverheadSupport left = existing(support, 0);
		if (!support.kind.paired()) {
			if (left != null) return new OverheadSupport[]{left};
			final BlockOverhead.BlockEntity neighbour = BlockOverhead.get(world, Init.positionToBlockPos(support.block));
			if (neighbour != null && neighbour.support().kind.isWired() && !neighbour.support().kind.paired() &&
					Math.abs(neighbour.support().alignment(0).distanceTo(support.alignment(0)) - TRACK_CENTRES) <= 1.25) {
				// Surveying two parallel roads individually can request the
				// median twice. Keep the existing pole and use the other verge.
				final OverheadSupport outside = plan.safe(support.oppositeSide());
				if (outside == null || outside.block.equals(support.block)) return new OverheadSupport[]{null};
				return new OverheadSupport[]{add(outside)};
			}
			return new OverheadSupport[]{add(support)};
		}
		final OverheadSupport[] parts = new OverheadSupport[support.kind.lanes];
		parts[0] = left;
		boolean reuse = left != null;
		for (int lane = 1; lane < parts.length; lane++) {
			parts[lane] = existing(support, lane);
			reuse |= parts[lane] != null;
		}
		if (!reuse) {
			Arrays.fill(parts, add(support));
			return parts;
		}
		// A previous survey may only cover part of the group. Complete
		// the missing lanes with individual posts at this transition.
		for (int lane = 0; lane < parts.length; lane++) {
			if (parts[lane] != null) continue;
			final boolean near = lane * 2 < parts.length;
			final double side = near ? -OFFSET : OFFSET;
			final Vector foot = support.alignment(lane).add(side * support.dx, -CONTACT, side * support.dz);
			final OverheadSupport single = plan.safe(new OverheadSupport(near ? Kind.LEFT : Kind.RIGHT, foot, support.dx, support.dz, TRACK_CENTRES, 0, support.shift(lane), 0));
			if (single != null) parts[lane] = add(single);
		}
		return parts;
	}

	/** Resolve auxiliary slots after reusing real-world structures. A portal
	 * might be facing the other way or have been built as two single poles. */
	private int terminal(OverheadSupport host, Vector main, @Nullable OverheadContact contact) {
		if (contact == null) return host.laneAt(main);
		if (!contact.fits(host)) return -1;
		final Map<Integer, OverheadContact> heads = contacts.computeIfAbsent(host.block, key -> {
			final BlockOverhead.BlockEntity existing = BlockOverhead.get(world, Init.positionToBlockPos(key));
			return existing == null ? new LinkedHashMap<>() : new LinkedHashMap<>(existing.contacts());
		});
		for (Map.Entry<Integer, OverheadContact> entry : heads.entrySet()) {
			if (entry.getValue().same(contact)) return entry.getKey();
		}
		for (int i = host.kind.firstArm(); i < host.kind.limit(); i++) {
			if (heads.putIfAbsent(i, contact) == null) return i;
		}
		return -1;
	}

	private Pending pending(Position a, Position b) {
		return links.computeIfAbsent(a, k -> new LinkedHashMap<>()).computeIfAbsent(b, k -> new Pending());
	}

	private void join(Position a, Position b, long bit, OverheadWire wire) {
		final Pending pending = pending(a, b);
		pending.mask |= bit;
		if (wire != OverheadWire.STRAIGHT) pending.profiles.put(bit, wire);
	}

	/** Only follow matching, reciprocal turnout profiles. Never mistake an
	 * ordinary through wire or the other half of a scissors for this route. */
	private static boolean branch(BlockOverhead.BlockEntity a, int first, BlockOverhead.BlockEntity b, int second) {
		final long mask = lanePair(first, second);
		final long start = a.getPos2().asLong(), end = b.getPos2().asLong();
		final OverheadWire wire = a.wires(end).get(mask);
		return wire != null && wire.branch && (a.lanes(end) & mask) != 0 && (b.lanes(start) & reverseLanes(mask)) != 0 &&
				wire.reverse().equals(b.wires(start).get(reverseLanes(mask)));
	}

	/** Track each contact separately. A scissors can carry two
	 * independent arms on the same beam. Queue each arm at most once. */
	private boolean viaArms(BlockOverhead.BlockEntity a, int first, BlockOverhead.BlockEntity b, int second) {
		final Deque<Map.Entry<BlockOverhead.BlockEntity, Integer>> queue = new ArrayDeque<>();
		final Map<Long, Integer> visited = new HashMap<>();
		queue.add(new AbstractMap.SimpleImmutableEntry<>(a, first));
		while (!queue.isEmpty()) {
			final Map.Entry<BlockOverhead.BlockEntity, Integer> step = queue.remove();
			final BlockOverhead.BlockEntity current = step.getKey();
			final int lane = step.getValue();
			if (current != a && branch(current, lane, b, second)) return true;
			long arms = 0;
			for (int i = 2; i < SLOTS; i++) arms |= lanePair(lane, i);
			for (long other : current.links()) {
				if ((current.lanes(other) & arms) == 0 || other == a.getPos2().asLong() || other == b.getPos2().asLong()) continue;
				final BlockPos pos = BlockPos.fromLong(other);
				if (!inRange(current.getPos2(), pos)) continue;
				final BlockOverhead.BlockEntity middle = BlockOverhead.get(world, pos);
				if (middle == null) continue;
				int seen = visited.getOrDefault(other, 0);
				for (int arm : middle.contacts().keySet()) {
					if ((seen & 1 << arm) != 0 || !branch(current, lane, middle, arm)) continue;
					if (seen == 0 && visited.size() >= OverheadLayout.MAX_FRAMES) return false;
					seen |= 1 << arm;
					visited.put(other, seen);
					queue.add(new AbstractMap.SimpleImmutableEntry<>(middle, arm));
				}
			}
		}
		return false;
	}

	/** A centre-pole survey can span a turnout in one bay while the
	 * outside and gantry surveys have a clamp in the middle. Only count a
	 * complete chain of straight spans on the same line, on the same lane.
	 * Never use a diagonal, a shaped wire or a one-ended saved link. */
	private boolean subdivided(OverheadSupport a, int from, OverheadSupport b, int to, boolean proposed, int depth) {
		final Vector origin = a.wire(from), end = b.wire(to);
		final double length = end.distanceTo(origin);
		if (depth >= 8 || length < 0.5) return false;
		final Map<Position, Long> options = new LinkedHashMap<>();
		if (proposed) {
			links.getOrDefault(a.block, Collections.emptyMap()).forEach((next, link) -> {
				long bits = link.mask & 0xFFFF;
				for (long profile : link.profiles.keySet()) bits &= ~profile;
				if (bits != 0) options.put(next, bits);
			});
		} else {
			final BlockOverhead.BlockEntity current = BlockOverhead.get(world, Init.positionToBlockPos(a.block));
			if (current == null) return false;
			for (long id : current.links()) {
				long bits = current.lanes(id) & 0xFFFF;
				for (long profile : current.wires(id).keySet()) bits &= ~profile;
				final BlockPos pos = BlockPos.fromLong(id);
				if (bits == 0 || !inRange(current.getPos2(), pos)) continue;
				final BlockOverhead.BlockEntity other = BlockOverhead.get(world, pos);
				if (other == null) continue;
				final long back = current.getPos2().asLong();
				bits &= reverseLanes(other.lanes(back));
				for (long profile : other.wires(back).keySet()) bits &= ~reverseLanes(profile);
				if (bits != 0) options.put(other.support().block, bits);
			}
		}
		for (Map.Entry<Position, Long> edge : options.entrySet()) {
			final Position key = edge.getKey();
			if (key.equals(b.block)) {
				if (depth > 0 && (edge.getValue() & lanePair(from, to)) != 0) return true;
				continue;
			}
			OverheadSupport mid = additions.get(key);
			if (mid == null) {
				final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, Init.positionToBlockPos(key));
				if (entity == null) continue;
				mid = adjustments.getOrDefault(key, entity.support());
			}
			for (int lane = 0; lane < mid.kind.lanes; lane++) {
				if ((edge.getValue() & lanePair(from, lane)) == 0) continue;
				final Vector p = mid.wire(lane);
				final double fraction = p.distanceTo(origin) / length;
				if (fraction <= 0.001 || fraction >= 0.999) continue;
				final Vector projected = origin.add((end.x - origin.x) * fraction, (end.y - origin.y) * fraction, (end.z - origin.z) * fraction);
				if (p.distanceTo(projected) < 0.004 && subdivided(mid, lane, b, to, proposed, depth + 1)) return true;
			}
		}
		return false;
	}

	/** Only retire a through link when this survey replaces its entire
	 * length. Other lanes on the same posts, including turnout arms, stay. */
	private void splitThroughWires() {
		for (Position key : new ArrayList<>(links.keySet())) {
			if (additions.containsKey(key)) continue;
			final BlockOverhead.BlockEntity a = BlockOverhead.get(world, Init.positionToBlockPos(key));
			if (a == null) continue;
			for (long id : a.links()) {
				final Position target = Init.blockPosToPosition(BlockPos.fromLong(id));
				if (key.compareTo(target) >= 0 || !links.containsKey(target)) continue;
				final BlockOverhead.BlockEntity b = BlockOverhead.get(world, BlockPos.fromLong(id));
				if (b == null) continue;
				final long back = a.getPos2().asLong();
				final long both = a.lanes(id) & reverseLanes(b.lanes(back)) & 0xFFFF;
				final OverheadSupport left = adjustments.getOrDefault(key, a.support()), right = adjustments.getOrDefault(target, b.support());
				left.connections(right, both, (first, second) -> {
					final long bit = lanePair(first, second);
					if (a.wires(id).containsKey(bit) || b.wires(back).containsKey(reverseLanes(bit))) return;
					if (!subdivided(left, first, right, second, true, 0)) return;
					pending(key, target).retire |= bit;
					pending(target, key).retire |= reverseLanes(bit);
				});
			}
		}
	}

	/** A player can select the diagonal before or after the two through
	 * roads. Upgrade a simple span to a suspended run exactly once. A
	 * later single-track survey must not lay another wire across the arms. */
	private boolean reconcile(List<OverheadLayout.Span> spans, int index, Map<OverheadSupport, OverheadSupport[]> resolved) {
		final OverheadLayout.Span start = spans.get(index);
		if (start.wire == OverheadWire.STRAIGHT) {
			final OverheadSupport a = resolved.get(start.a)[start.first], b = resolved.get(start.b)[start.second];
			return !additions.containsKey(a.block) && !additions.containsKey(b.block) &&
					subdivided(a, a.laneAt(start.from()), b, b.laneAt(start.to()), false, 0);
		}
		if (!start.wire.branch || start.fromArm != null) return false;
		OverheadLayout.Span end = start;
		while (end.toArm != null) {
			if (++index >= spans.size() || spans.get(index).fromArm != end.toArm) return false;
			end = spans.get(index);
		}
		final OverheadSupport a = resolved.get(start.a)[start.first], b = resolved.get(end.b)[end.second];
		if (additions.containsKey(a.block) || additions.containsKey(b.block)) return false;
		final BlockOverhead.BlockEntity left = BlockOverhead.get(world, Init.positionToBlockPos(a.block));
		final BlockOverhead.BlockEntity right = BlockOverhead.get(world, Init.positionToBlockPos(b.block));
		if (left == null || right == null) return false;
		final int first = a.laneAt(start.from()), second = b.laneAt(end.to());
		if (start == end) return viaArms(left, first, right, second);
		if (branch(left, first, right, second)) {
			pending(a.block, b.block).retire |= lanePair(first, second);
			pending(b.block, a.block).retire |= lanePair(second, first);
		}
		return false;
	}

	@Nullable
	private Result preflight() {
		if (conflict != null) return Result.OBSTRUCTED;
		for (OverheadSupport support : additions.values()) {
			if (!support.valid() || !support.kind.isWired()) return Result.INVALID;
			final BlockPos pos = Init.positionToBlockPos(support.block);
			conflict = pos;
			if (!occupied.add(support.block) || !clear(world, player, pos, Blocks.OVERHEADS.get(support.kind).get().getDefaultState())) return Result.OBSTRUCTED;
			for (Section section : support.sections()) {
				conflict = Init.positionToBlockPos(section.position);
				if (!occupied.add(section.position) || !clear(world, player, conflict, BlockOverheadSection.state(world, conflict, section.part))) return Result.OBSTRUCTED;
			}
		}
		for (Map.Entry<Position, Map<Position, Pending>> entry : links.entrySet()) {
			final Position key = entry.getKey();
			final BlockPos a = Init.positionToBlockPos(key);
			conflict = a;
			final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, a);
			if (!world.canPlayerModifyAt(player, a)) return Result.PROTECTED;
			if (entity == null && !additions.containsKey(key)) return Result.INVALID;
			int count = entity == null ? 0 : entity.links().size();
			for (Map.Entry<Position, Pending> link : entry.getValue().entrySet()) {
				final Position target = link.getKey();
				final BlockPos b = Init.positionToBlockPos(target);
				if (a.asLong() == b.asLong()) return Result.INVALID;
				if (!inRange(a, b)) return Result.TOO_FAR;
				final long current = entity == null ? 0 : entity.lanes(b.asLong());
				final Pending pending = link.getValue();
				final long updated = (current & ~pending.retire) | pending.mask;
				if (current == 0 && updated != 0) count++;
				if (current != 0 && updated == 0) count--;
				if (key.compareTo(target) < 0 && (updated != current ||
						entity == null || !entity.wires(b.asLong()).entrySet().containsAll(pending.profiles.entrySet()))) linkCount++;
			}
			if (count > MAX_NEIGHBOURS) return Result.TOO_MANY;
		}
		conflict = null;
		return null;
	}

	public Result build(OverheadLayout.Plan plan) {
		if (world.isClient() || player.isSpectator() || !player.isCreative()) return Result.PROTECTED;
		if (plan.failure != null || plan.runs.isEmpty() || !links.isEmpty()) return Result.INVALID;
		final Map<OverheadSupport, OverheadSupport[]> resolved = new IdentityHashMap<>();
		for (List<OverheadSupport> run : plan.runs) {
			for (OverheadSupport support : run) {
				final OverheadSupport[] parts = resolve(support, plan);
				for (OverheadSupport part : parts) {
					// A pre-existing mast may predate the new turnout. Never hide
					// the conflict or move a player's structure without asking.
					if (part == null || !plan.clear(part)) return Result.NO_CLEARANCE;
				}
				resolved.put(support, parts);
			}
		}
		for (int index = 0; index < plan.spans.size(); index++) {
			if (reconcile(plan.spans, index, resolved)) continue;
			final OverheadLayout.Span span = plan.spans.get(index);
			// Reusing a portal may swap left and right or provide two
			// independent poles. Keep the surveyed contacts in either case.
			final OverheadSupport a = resolved.get(span.a)[span.first];
			final OverheadSupport b = resolved.get(span.b)[span.second];
			final int from = terminal(a, span.a.wire(span.first), span.fromArm);
			final int to = terminal(b, span.b.wire(span.second), span.toArm);
			if (from < 0 || to < 0) return Result.NO_CLEARANCE;
			join(a.block, b.block, lanePair(from, to), span.wire);
			join(b.block, a.block, lanePair(to, from), span.wire.reverse());
		}
		splitThroughWires();
		adjustments.keySet().retainAll(links.keySet());
		final Result error = preflight();
		if (error != null) return error;

		final List<BlockOverhead.BlockEntity> placed = new ArrayList<>();
		boolean success = false;
		try {
			for (OverheadSupport support : additions.values()) {
				final BlockPos pos = Init.positionToBlockPos(support.block);
				conflict = pos;
				final BlockState state = Blocks.OVERHEADS.get(support.kind).get().getDefaultState();
				if (!clear(world, player, pos, state) || !world.setBlockState(pos, state)) return Result.OBSTRUCTED;
				final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, pos);
				if (entity == null) {
					if (world.getBlockState(pos).isOf(state.getBlock())) world.removeBlock(pos, false);
					return Result.INVALID;
				}
				entity.setGeometry(support);
				placed.add(entity);
				if (!installSections(world, player, entity)) return Result.OBSTRUCTED;
			}

			// Resolve all endpoints again after neighbour updates. A failed
			// build cannot disturb pre-existing supports or their connections.
			final Map<Position, BlockOverhead.BlockEntity> endpoints = new HashMap<>();
			for (Position key : links.keySet()) {
				final BlockOverhead.BlockEntity entity = BlockOverhead.get(world, Init.positionToBlockPos(key));
				if (entity == null || !entity.support().kind.isWired()) return Result.INVALID;
				endpoints.put(key, entity);
			}
			adjustments.forEach((key, support) -> {
				final BlockOverhead.BlockEntity entity = endpoints.get(key);
				entity.setGeometry(support);
				entity.markDirty2();
			});
			contacts.forEach((key, values) -> endpoints.get(key).setContacts(values));
			links.forEach((key, values) -> values.forEach((value, pending) -> {
				final BlockPos target = endpoints.get(value).getPos2();
				if (pending.retire != 0) endpoints.get(key).removeDirect(target.asLong(), pending.retire & ~pending.mask);
				if (pending.mask != 0) endpoints.get(key).connect(target, pending.mask);
				if (!pending.profiles.isEmpty()) endpoints.get(key).setWires(target.asLong(), pending.profiles);
			}));
			conflict = null;
			success = true;
			return placed.isEmpty() && adjustments.isEmpty() && linkCount == 0 ? Result.UNCHANGED : Result.BUILT;
		} finally {
			if (!success) {
				for (BlockOverhead.BlockEntity entity : placed) {
					if (BlockOverhead.get(world, entity.getPos2()) == entity) world.removeBlock(entity.getPos2(), false);
				}
			}
		}
	}
}
