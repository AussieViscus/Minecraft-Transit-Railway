package org.mtr.mod.data;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance.Layout;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

import static org.mtr.mod.data.SignalProfiles.DEFAULT_ROUTE;
import static org.mtr.mod.data.SignalProfiles.DYE_COLORS;

/** A brush stores a snapshot, never a reference to the signal that was copied. */
public final class SignalBrush {

	public enum Scope { PATH, FACE, FULL }

	public enum Result { READY, COPIED, APPLIED, STALE, LAYOUT, INVALID, DIMENSION, JUNCTION, APPROACH, CHOICE, LOCAL }

	private static final String PREFIX = "mtr_signal_face_";
	private static final String ACTIVE = PREFIX + "active";
	private static final String LAYOUT = PREFIX + "layout";
	private static final String MASK = PREFIX + "mask";
	private static final String SOURCE = PREFIX + "source";
	private static final String DIMENSION = PREFIX + "dimension";
	private static final int LINK = 1, APPROACH = 2, MANUAL = 4, LOCAL_NODE = 8;

	public final Scope scope;
	public final int path;
	public final Layout layout;
	public final int overrides;
	@Nullable public final SignalRouteSource source;
	public final String dimension;
	@Nullable private final Position localNode;
	private final SignalProfiles profiles;

	private SignalBrush(Scope scope, int path, SignalProfiles profiles, int mask, @Nullable SignalRouteSource source, String dimension, @Nullable Position localNode) {
		this.scope = scope;
		this.path = path;
		this.profiles = profiles;
		layout = profiles.get(DEFAULT_ROUTE).layout;
		overrides = Integer.bitCount(mask);
		this.source = source;
		this.dimension = dimension;
		this.localNode = localNode;
	}

	public static void copyPath(CompoundTag tag, int path, SignalAppearance appearance) {
		if (!SignalProfiles.isRouteColor(path)) throw new IllegalArgumentException("Invalid signal path");
		appearance.copyToBrush(tag, path);
		// Keep the whole-face snapshot available from the editor. Crouch-click now pastes just this path.
		tag.remove(ACTIVE);
	}

	public static boolean bulkActive(@Nullable CompoundTag tag) {
		return tag != null && tag.getBoolean(ACTIVE);
	}

	@Nullable
	public static SignalBrush readPath(@Nullable CompoundTag tag, Layout destination) {
		if (tag == null) return null;
		final SignalAppearance appearance = destination.fromBrush(tag);
		final int path = destination.getBrushRoute(tag);
		return appearance == null || !SignalProfiles.isRouteColor(path) ? null :
				new SignalBrush(Scope.PATH, path, new SignalProfiles(appearance), 0, null, "", null);
	}

	/** Explicit empty arrays encode the layout defaults. Absent keys mean inheritance. */
	public static void copyFace(CompoundTag tag, SignalProfiles profiles, @Nullable SignalRouteSource source, String dimension, @Nullable Position node) {
		tag.putBoolean(ACTIVE, true);
		tag.putString(LAYOUT, profiles.get(DEFAULT_ROUTE).layout.name());
		tag.putIntArray(PREFIX + DEFAULT_ROUTE, profiles.get(DEFAULT_ROUTE).encode());
		int mask = 0;
		for (int i = 0; i < DYE_COLORS.length; i++) {
			if (profiles.hasOverride(DYE_COLORS[i])) {
				mask |= 1 << i;
				tag.putIntArray(PREFIX + i, profiles.get(DYE_COLORS[i]).encode());
			} else tag.remove(PREFIX + i);
		}
		tag.putInt(MASK, mask);
		if (source == null) {
			tag.remove(SOURCE);
			tag.remove(DIMENSION);
			return;
		}

		// Bind local connector choices to directed rails, including their start node.
		final boolean localChoices = source.junction == null && !source.choices.isEmpty();
		final long[] rows = new long[3 + 2 * source.choices.size()];
		if (source.junction != null) {
			rows[0] = LINK | (source.approach == null ? 0 : APPROACH) | (source.manual ? MANUAL : 0);
			rows[1] = source.junction.asLong();
			if (source.approach != null) rows[2] = source.approach.asLong();
		} else if (localChoices && node != null) {
			rows[0] = LOCAL_NODE;
			rows[1] = Init.positionToBlockPos(node).asLong();
		}
		int index = 3;
		for (Map.Entry<Position, Integer> choice : source.choices.entrySet()) {
			rows[index++] = Init.positionToBlockPos(choice.getKey()).asLong();
			rows[index++] = choice.getValue();
		}
		tag.putLongArray(SOURCE, rows);
		tag.putString(DIMENSION, dimension);
	}

	/** Reject a partial or malformed snapshot as a unit. A lenient save migration could erase good data here. */
	@Nullable
	public static SignalBrush readFace(@Nullable CompoundTag tag) {
		if (tag == null || !tag.contains(LAYOUT, 8) || !tag.contains(MASK, 3)) return null;
		final Layout layout;
		try {
			layout = Layout.valueOf(tag.getString(LAYOUT));
		} catch (IllegalArgumentException e) {
			return null;
		}
		final int mask = tag.getInt(MASK);
		if ((mask & ~SignalPaths.ALL) != 0) return null;
		final SignalProfiles profiles = new SignalProfiles(layout.defaults);
		for (int i = -1; i < DYE_COLORS.length; i++) {
			final String key = PREFIX + i;
			if (i >= 0 && (mask & (1 << i)) == 0) {
				if (tag.contains(key)) return null;
				continue;
			}
			if (!tag.contains(key, 11)) return null;
			final SignalAppearance appearance = layout.decode(tag.getIntArray(key));
			if (appearance == null) return null;
			profiles.set(i < 0 ? DEFAULT_ROUTE : DYE_COLORS[i], appearance);
		}
		if (!tag.contains(SOURCE) && !tag.contains(DIMENSION)) {
			return new SignalBrush(Scope.FACE, DEFAULT_ROUTE, profiles, mask, null, "", null);
		}
		final String dimension = tag.getString(DIMENSION);
		final long[] rows = tag.getLongArray(SOURCE);
		if (dimension.isEmpty() || rows.length < 3 || rows.length % 2 != 1 || rows[0] < 0 || rows[0] > LOCAL_NODE) return null;
		final int flags = (int) rows[0];
		final boolean linked = (flags & LINK) != 0;
		if (!linked && flags != 0 && flags != LOCAL_NODE) return null;
		final BlockPos junction = linked ? BlockPos.fromLong(rows[1]) : null;
		final BlockPos approach = (flags & APPROACH) == 0 ? null : BlockPos.fromLong(rows[2]);
		final Position local = flags == LOCAL_NODE ? Init.blockPosToPosition(BlockPos.fromLong(rows[1])) : null;
		if (junction != null && junction.equals(approach)) return null;
		final Map<Position, Integer> choices = new HashMap<>();
		for (int i = 3; i < rows.length; i += 2) {
			final long color = rows[i + 1];
			final Position end = Init.blockPosToPosition(BlockPos.fromLong(rows[i]));
			if (color < 0 || color > 0xFFFFFF || SignalPaths.bit((int) color) == 0 || choices.put(end, (int) color) != null) return null;
		}
		final SignalRouteSource source = new SignalRouteSource(junction, approach, (flags & MANUAL) != 0, choices);
		return new SignalBrush(Scope.FULL, DEFAULT_ROUTE, profiles, mask, source, dimension, local);
	}

	public boolean compatible(Layout destination) {
		// The two three-lamp heads share the original brush slot. Preserve their actual RGB values.
		return layout == destination || layout.lampCount == 3 && destination.lampCount == 3;
	}

	/** Copy only choices that still identify an outgoing rail. Lamp overrides are independent of this test. */
	public static SignalRouteSource relevant(SignalRouteSource source, SignalPaths paths, IntAVLTreeSet filter) {
		final Map<Position, Integer> retained = new HashMap<>();
		source.choices.forEach((exit, dye) -> {
			if ((paths.colors.getOrDefault(exit, 0) & SignalPaths.bit(dye)) != 0 &&
					(source.junction != null || filter.isEmpty() || filter.contains(dye))) retained.put(exit, dye);
		});
		return retained.size() == source.choices.size() ? source : new SignalRouteSource(source.junction, source.approach, source.manual, retained);
	}

	public Result validateSource(String world, @Nullable Position node, SignalPaths paths, IntAVLTreeSet filter) {
		if (source == null) return Result.INVALID;
		if (!world.equals(dimension)) return Result.DIMENSION;
		if (source.junction == null) {
			if (source.choices.isEmpty()) return Result.READY;
			if (node == null || !node.equals(localNode) || paths.missing) return Result.LOCAL;
		} else if (paths.missing || paths.colors.isEmpty()) {
			return source.approach == null ? Result.JUNCTION : Result.APPROACH;
		}
		return relevant(source, paths, filter) == source ? Result.READY : Result.CHOICE;
	}

	public void pasteAppearances(SignalProfiles destination) {
		final Layout target = destination.get(DEFAULT_ROUTE).layout;
		if (!compatible(target)) throw new IllegalArgumentException("Incompatible signal layout");
		if (scope == Scope.PATH) {
			final SignalAppearance appearance = profiles.get(DEFAULT_ROUTE);
			destination.set(path, layout == target ? appearance : target.fromArray(appearance.toArray()));
		} else if (layout == target) {
			destination.replaceWith(profiles);
		} else {
			final SignalProfiles converted = new SignalProfiles(target.fromArray(profiles.get(DEFAULT_ROUTE).toArray()));
			for (int dye : DYE_COLORS) {
				if (profiles.hasOverride(dye)) converted.set(dye, target.fromArray(profiles.get(dye).toArray()));
			}
			destination.replaceWith(converted);
		}
	}
}
