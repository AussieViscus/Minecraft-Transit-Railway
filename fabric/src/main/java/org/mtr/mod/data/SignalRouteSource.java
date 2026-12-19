package org.mtr.mod.data;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Immutable per-face routing settings. Connector choices never change the physical signal blocks. */
public final class SignalRouteSource {

	public static final SignalRouteSource LOCAL = new SignalRouteSource(null, null, false, Collections.emptyMap());

	@Nullable public final BlockPos junction;
	@Nullable public final BlockPos approach;
	public final boolean manual;
	public final Map<Position, Integer> choices;

	public SignalRouteSource(@Nullable BlockPos junction, @Nullable BlockPos approach, boolean manual, Map<Position, Integer> choices) {
		this.junction = junction;
		this.approach = junction == null ? null : approach;
		this.manual = junction != null && manual;
		this.choices = choices.isEmpty() ? Collections.emptyMap() : Collections.unmodifiableMap(new HashMap<>(choices));
	}

	public SignalRouteSource withMode(boolean manual) {
		return new SignalRouteSource(junction, approach, manual, choices);
	}

	public SignalRouteSource withChoice(Position exit, int color) {
		if (manual || !SignalProfiles.isRouteColor(color)) throw new IllegalArgumentException("Invalid connector choice");
		final Map<Position, Integer> updated = new HashMap<>(choices);
		if (color == SignalProfiles.DEFAULT_ROUTE) updated.remove(exit);
		else updated.put(exit, color);
		return new SignalRouteSource(junction, approach, false, updated);
	}

	/** Old saves with a linked node only ever used the dimension's manually assigned labels. */
	public static SignalRouteSource read(CompoundTag tag, boolean back) {
		final String key = back ? "back_route_" : "front_route_";
		final BlockPos junction = tag.contains(key + "junction", 4) ? BlockPos.fromLong(tag.getLong(key + "junction")) : null;
		final BlockPos approach = tag.contains(key + "approach", 4) ? BlockPos.fromLong(tag.getLong(key + "approach")) : null;
		final long[] rows = tag.getLongArray(key + "choices");
		final Map<Position, Integer> choices = new HashMap<>();
		for (int i = 0; i + 1 < rows.length; i += 2) {
			final long color = rows[i + 1];
			if (color < 0 || color > 0xFFFFFF || !SignalProfiles.isRouteColor((int) color)) continue;
			final BlockPos end = BlockPos.fromLong(rows[i]);
			if (!end.equals(junction)) choices.put(new Position(end.getX(), end.getY(), end.getZ()), (int) color);
		}
		return new SignalRouteSource(junction, approach, !tag.getBoolean(key + "automatic"), choices);
	}

	public void write(CompoundTag tag, boolean back) {
		final String key = back ? "back_route_" : "front_route_";
		if (junction == null) tag.remove(key + "junction");
		else tag.putLong(key + "junction", junction.asLong());
		if (junction != null && !manual) tag.putBoolean(key + "automatic", true);
		else tag.remove(key + "automatic");
		if (approach == null) tag.remove(key + "approach");
		else tag.putLong(key + "approach", approach.asLong());
		if (choices.isEmpty()) {
			tag.remove(key + "choices");
		} else {
			final long[] rows = new long[choices.size() * 2];
			int i = 0;
			for (Map.Entry<Position, Integer> choice : choices.entrySet()) {
				final Position end = choice.getKey();
				rows[i++] = BlockPos.asLong((int) end.getX(), (int) end.getY(), (int) end.getZ());
				rows[i++] = choice.getValue();
			}
			tag.putLongArray(key + "choices", rows);
		}
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) return true;
		if (!(other instanceof SignalRouteSource)) return false;
		final SignalRouteSource source = (SignalRouteSource) other;
		return manual == source.manual && Objects.equals(junction, source.junction) && Objects.equals(approach, source.approach) && choices.equals(source.choices);
	}

	@Override
	public int hashCode() {
		return Objects.hash(junction, approach, manual, choices);
	}
}
