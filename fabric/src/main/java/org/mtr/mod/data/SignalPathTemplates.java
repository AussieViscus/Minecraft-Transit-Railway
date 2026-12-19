package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.mapper.PersistenceStateExtension;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalPresets.Operation;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Player-owned connector appearances. No route colours, face preferences or block references are stored. */
public final class SignalPathTemplates extends PersistenceStateExtension {

	private static final String ID = "mtr_signal_path_templates";
	private final Map<UUID, Map<Layout, Library>> players = new HashMap<>();

	SignalPathTemplates() {
		super(ID);
	}

	public static SignalPathTemplates get(MinecraftServer server) {
		return (SignalPathTemplates) register(server.getOverworld(), SignalPathTemplates::new, ID);
	}

	public static SignalAppearance apply(SignalAppearance template, SignalAppearance current) {
		SignalAppearance result = SignalLampPreset.capture(template).apply(current);
		if (current.layout == Layout.VR_INDICATOR) {
			for (int row = 0; row < SignalLampPreset.ROWS; row++) {
				final State state = State.forDistance(row);
				final String left = template.getLeftDisplay(state), right = template.getRightDisplay(state);
				if (!left.equals(current.getLeftDisplay(state)) || !right.equals(current.getRightDisplay(state))) {
					result = result.withDisplays(state, left, right);
				}
			}
		}
		return result;
	}

	public static int encodedSize(Layout layout) {
		return SignalLampPreset.ROWS * (layout.lampCount + (layout == Layout.VR_INDICATOR ? 2 : 0));
	}

	/** Four RGB/unlit rows followed, on indicator heads, by four glyph/number pairs in the signal's native format. */
	public static int[] encode(SignalAppearance appearance) {
		final Layout layout = appearance.layout;
		final int[] colors = SignalLampPreset.capture(appearance).encode();
		if (layout != Layout.VR_INDICATOR) return colors;
		final int[] compact = Arrays.copyOf(colors, encodedSize(layout));
		if (appearance != layout.defaults) {
			final int[] full = appearance.encode();
			for (int row = 0; row < SignalLampPreset.ROWS; row++) {
				System.arraycopy(full, layout.colorCount() + 2 * State.forDistance(row).ordinal(), compact, colors.length + 2 * row, 2);
			}
		}
		return compact;
	}

	@Nullable
	public static SignalAppearance decode(Layout layout, int[] compact) {
		if (compact.length != encodedSize(layout)) return null;
		final int[] full = Arrays.copyOf(layout.defaults.toArray(), layout.encodedSize());
		for (int row = 0; row < SignalLampPreset.ROWS; row++) {
			final int index = State.forDistance(row).ordinal();
			System.arraycopy(compact, row * layout.lampCount, full, index * layout.lampCount, layout.lampCount);
			if (layout == Layout.VR_INDICATOR) {
				System.arraycopy(compact, SignalLampPreset.ROWS * layout.lampCount + 2 * row, full, layout.colorCount() + 2 * index, 2);
			}
		}
		// Use the same RGB, symbol and numeric validation as a placed path appearance.
		return layout.decode(full);
	}

	public Library getLibrary(UUID player, Layout layout) {
		final Library library = players.getOrDefault(player, Collections.emptyMap()).get(layout);
		return library == null ? new Library(layout, 0, Collections.emptyMap()) : library;
	}

	private void put(UUID player, Library library) {
		players.computeIfAbsent(player, ignored -> new EnumMap<>(Layout.class)).put(library.layout, library);
	}

	public boolean edit(UUID player, Layout layout, long revision, Operation operation, String name, String newName, @Nullable SignalAppearance appearance) {
		final Library current = getLibrary(player, layout);
		if (revision != current.revision) return false;
		final Map<String, SignalAppearance> saved = new LinkedHashMap<>(current.saved);
		switch (operation) {
			case SAVE:
			case UPDATE:
				if (appearance == null || appearance.layout != layout) return false;
				if (operation == Operation.SAVE ? saved.size() >= SignalPresets.MAX_NAMES || !current.canName(name, null) : !saved.containsKey(name)) return false;
				saved.put(name, appearance);
				break;
			case RENAME:
				if (!saved.containsKey(name) || !current.canName(newName, name)) return false;
				saved.put(newName, saved.remove(name));
				break;
			case DELETE:
				if (saved.remove(name) == null) return false;
				break;
			default:
				return false;
		}
		put(player, new Library(layout, revision + 1, saved));
		markDirty2();
		return true;
	}

	@Override
	public void readNbt(CompoundTag tag) {
		players.clear();
		final int count = Math.min(tag.getSize(), tag.getInt("count"));
		for (int i = 0; i < count; i++) {
			final String key = i + "_";
			if (!tag.containsUuid(key + "player")) continue;
			final Layout layout;
			try {
				layout = Layout.valueOf(tag.getString(key + "layout"));
			} catch (IllegalArgumentException ignored) {
				continue;
			}
			final Map<String, SignalAppearance> saved = new LinkedHashMap<>();
			final int size = Math.min(SignalPresets.MAX_NAMES, tag.getInt(key + "size"));
			for (int j = 0; j < size; j++) {
				final SignalAppearance appearance = decode(layout, tag.getIntArray(key + "rows_" + j));
				if (appearance != null) saved.put(tag.getString(key + "name_" + j), appearance);
			}
			put(tag.getUuid(key + "player"), new Library(layout, tag.getLong(key + "revision"), saved));
		}
	}

	@Nonnull
	@Override
	public CompoundTag writeNbt2(CompoundTag tag) {
		int index = 0;
		for (Map.Entry<UUID, Map<Layout, Library>> player : players.entrySet()) {
			for (Library library : player.getValue().values()) {
				final String key = index++ + "_";
				tag.putUuid(key + "player", player.getKey());
				tag.putString(key + "layout", library.layout.name());
				tag.putLong(key + "revision", library.revision);
				tag.putInt(key + "size", library.saved.size());
				int row = 0;
				for (Map.Entry<String, SignalAppearance> entry : library.saved.entrySet()) {
					tag.putString(key + "name_" + row, entry.getKey());
					tag.putIntArray(key + "rows_" + row++, encode(entry.getValue()));
				}
			}
		}
		tag.putInt("count", index);
		return tag;
	}

	public static final class Library {
		public final Layout layout;
		public final long revision;
		public final Map<String, SignalAppearance> saved;

		public Library(Layout layout, long revision, Map<String, SignalAppearance> entries) {
			this.layout = layout;
			this.revision = revision;
			final Map<String, SignalAppearance> valid = new LinkedHashMap<>();
			saved = Collections.unmodifiableMap(valid);
			entries.forEach((name, appearance) -> {
				if (valid.size() < SignalPresets.MAX_NAMES && canName(name, null) && appearance != null && appearance.layout == layout) {
					// Normalise even editor drafts, so no custom cooldowns enter a library snapshot.
					valid.put(name, apply(appearance, layout.defaults));
				}
			});
		}

		public boolean canName(String name, @Nullable String replacing) {
			if (name.isEmpty() || !name.trim().equals(name) || name.length() > SignalPresets.NAME_LENGTH ||
					name.chars().anyMatch(c -> c == '\u00A7' || Character.isISOControl(c))) return false;
			for (String existing : saved.keySet()) if (!existing.equals(replacing) && name.equalsIgnoreCase(existing)) return false;
			return true;
		}
	}
}
