package org.mtr.mod.data;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.PersistenceStateExtension;
import org.mtr.mod.Init;
import org.mtr.mod.item.ItemBrush;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Directed exit labels stored in the current dimension. The simulator reads immutable snapshots. */
public final class SignalJunctions extends PersistenceStateExtension {

	private static final String ID = "mtr_signal_junctions";
	private static final String EXITS = "exits";
	private static final String BRUSH_JUNCTION = "mtr_route_junction";
	private static final String BRUSH_APPROACH = "mtr_route_junction_approach";
	private static final String BRUSH_WORLD = "mtr_route_junction_world";
	private final Map<Long, Map<Position, Integer>> junctions = new HashMap<>();

	SignalJunctions() {
		super(ID);
	}

	public static SignalJunctions get(ServerWorld world) {
		return (SignalJunctions) register(world, SignalJunctions::new, ID);
	}

	public Map<Position, Integer> getExits(BlockPos junction) {
		return junctions.getOrDefault(junction.asLong(), Collections.emptyMap());
	}

	public void setExit(BlockPos junction, Position end, int color) {
		final long start = junction.asLong();
		if (junction.getX() == end.getX() && junction.getY() == end.getY() && junction.getZ() == end.getZ() || !SignalProfiles.isRouteColor(color)) return;
		final Map<Position, Integer> previous = getExits(junction);
		if (previous.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE) == color) return;
		final Map<Position, Integer> updated = new HashMap<>(previous);
		if (color == SignalProfiles.DEFAULT_ROUTE) updated.remove(end);
		else updated.put(end, color);
		if (updated.isEmpty()) junctions.remove(start);
		else junctions.put(start, Collections.unmodifiableMap(updated));
		markDirty2();
	}

	@Override
	public void readNbt(CompoundTag tag) {
		junctions.clear();
		final long[] rows = tag.getLongArray(EXITS);
		for (int i = 0; i + 2 < rows.length; i += 3) {
			final long start = rows[i];
			final long end = rows[i + 1];
			final long color = rows[i + 2];
			if (start == end || color < 0 || color > 0xFFFFFF || !SignalProfiles.isRouteColor((int) color)) continue;
			final BlockPos pos = BlockPos.fromLong(end);
			junctions.computeIfAbsent(start, ignored -> new HashMap<>()).put(new Position(pos.getX(), pos.getY(), pos.getZ()), (int) color);
		}
		junctions.replaceAll((start, exits) -> Collections.unmodifiableMap(exits));
	}

	@Nonnull
	@Override
	public CompoundTag writeNbt2(CompoundTag tag) {
		final long[] rows = new long[3 * junctions.values().stream().mapToInt(Map::size).sum()];
		int index = 0;
		for (final Map.Entry<Long, Map<Position, Integer>> junction : junctions.entrySet()) {
			for (final Map.Entry<Position, Integer> exit : junction.getValue().entrySet()) {
				final Position end = exit.getKey();
				rows[index++] = junction.getKey();
				rows[index++] = BlockPos.asLong((int) end.getX(), (int) end.getY(), (int) end.getZ());
				rows[index++] = exit.getValue();
			}
		}
		tag.putLongArray(EXITS, rows);
		return tag;
	}

	@Nullable
	public static ItemStack heldBrush(PlayerEntity player) {
		final ItemStack main = player.getMainHandStack();
		if (main.getItem().data instanceof ItemBrush) return main;
		final ItemStack off = player.getOffHandStack();
		return off.getItem().data instanceof ItemBrush ? off : null;
	}

	public static void remember(ItemStack brush, World world, BlockPos junction, BlockPos approach) {
		final CompoundTag tag = brush.getOrCreateTag();
		tag.putLong(BRUSH_JUNCTION, junction.asLong());
		tag.putLong(BRUSH_APPROACH, approach.asLong());
		tag.putString(BRUSH_WORLD, Init.getWorldId(world));
	}

	@Nullable
	public static BlockPos remembered(ItemStack brush, World world) {
		final CompoundTag tag = brush.getTag();
		return tag != null && tag.contains(BRUSH_JUNCTION, 4) && Init.getWorldId(world).equals(tag.getString(BRUSH_WORLD)) ? BlockPos.fromLong(tag.getLong(BRUSH_JUNCTION)) : null;
	}

	/** The far end of the incoming rail. Older brushes only stored a junction. */
	@Nullable
	public static BlockPos rememberedApproach(ItemStack brush, World world) {
		final CompoundTag tag = brush.getTag();
		return tag != null && tag.contains(BRUSH_APPROACH, 4) && remembered(brush, world) != null ? BlockPos.fromLong(tag.getLong(BRUSH_APPROACH)) : null;
	}
}
