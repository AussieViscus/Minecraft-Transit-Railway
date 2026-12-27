package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.mapper.PersistenceStateExtension;
import org.mtr.mod.data.SignalAppearance.Layout;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.*;

/** Server-thread storage in the overworld so a player's choices travel between dimensions. */
public final class SignalPresets extends PersistenceStateExtension {

	private static final String ID = "mtr_signal_presets";
	public static final int MAX_NAMES = 32;
	public static final int NAME_LENGTH = 40;
	public static final String MOD_DEFAULT = "";
	private final Map<UUID, Map<Layout, Library>> players = new HashMap<>();

	public enum Operation {
		READ, SAVE, UPDATE, RENAME, DELETE, SELECT_NEW, APPLY_FACE
	}

	SignalPresets() {
		super(ID);
	}

	public static SignalPresets get(MinecraftServer server) {
		return (SignalPresets) register(server.getOverworld(), SignalPresets::new, ID);
	}

	public Library getLibrary(UUID player, Layout layout) {
		final Library library = players.getOrDefault(player, Collections.emptyMap()).get(layout);
		return library == null ? new Library(layout, 0, MOD_DEFAULT, Collections.emptyMap()) : library;
	}

	private void put(UUID player, Library library) {
		players.computeIfAbsent(player, ignored -> new EnumMap<>(Layout.class)).put(library.layout, library);
	}

	public boolean edit(UUID player, Layout layout, long revision, Operation operation, String name, String newName, @Nullable SignalLampPreset lamps) {
		final Library current = getLibrary(player, layout);
		if (revision != current.revision) return false;
		final Map<String, SignalLampPreset> saved = new LinkedHashMap<>(current.saved);
		String placement = current.placement;
		switch (operation) {
			case SAVE:
				if (saved.size() >= MAX_NAMES || !current.canName(name, null) || lamps == null || lamps.layout != layout) return false;
				saved.put(name, lamps);
				break;
			case UPDATE:
				if (!saved.containsKey(name) || lamps == null || lamps.layout != layout) return false;
				saved.put(name, lamps);
				break;
			case RENAME:
				if (!saved.containsKey(name) || !current.canName(newName, name)) return false;
				saved.put(newName, saved.remove(name));
				if (placement.equals(name)) placement = newName;
				break;
			case DELETE:
				if (saved.remove(name) == null) return false;
				if (placement.equals(name)) placement = MOD_DEFAULT;
				break;
			case SELECT_NEW:
				if (current.find(name) == null) return false;
				placement = name;
				break;
			default:
				return false;
		}
		put(player, new Library(layout, revision + 1, placement, saved));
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
			final Map<String, SignalLampPreset> saved = new LinkedHashMap<>();
			final int size = Math.min(MAX_NAMES, tag.getInt(key + "size"));
			for (int j = 0; j < size; j++) {
				saved.put(tag.getString(key + "name_" + j), SignalLampPreset.decode(layout, tag.getIntArray(key + "colors_" + j)));
			}
			put(tag.getUuid(key + "player"), new Library(layout, tag.getLong(key + "revision"), tag.getString(key + "placement"), saved));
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
				tag.putString(key + "placement", library.placement);
				tag.putInt(key + "size", library.saved.size());
				int row = 0;
				for (Map.Entry<String, SignalLampPreset> entry : library.saved.entrySet()) {
					tag.putString(key + "name_" + row, entry.getKey());
					tag.putIntArray(key + "colors_" + row++, entry.getValue().encode());
				}
			}
		}
		tag.putInt("count", index);
		return tag;
	}

	/** Immutable server snapshot, also used for local previews without touching a placed block. */
	public static final class Library {
		public final Layout layout;
		public final long revision;
		public final String placement;
		public final Map<String, SignalLampPreset> saved;

		public Library(Layout layout, long revision, String placement, Map<String, SignalLampPreset> entries) {
			this.layout = layout;
			this.revision = revision;
			final Map<String, SignalLampPreset> valid = new LinkedHashMap<>();
			saved = Collections.unmodifiableMap(valid);
			entries.forEach((name, lamps) -> {
				if (valid.size() < MAX_NAMES && canName(name, null) && lamps != null && lamps.layout == layout) valid.put(name, lamps);
			});
			this.placement = saved.containsKey(placement) ? placement : MOD_DEFAULT;
		}

		public boolean canName(String name, @Nullable String replacing) {
			if (name.isEmpty() || !name.trim().equals(name) || name.length() > NAME_LENGTH || name.equalsIgnoreCase("Mod default") ||
					name.chars().anyMatch(c -> c == '\u00A7' || Character.isISOControl(c))) return false;
			for (String existing : saved.keySet()) if (!existing.equals(replacing) && name.equalsIgnoreCase(existing)) return false;
			return true;
		}

		@Nullable
		public SignalLampPreset find(String name) {
			return MOD_DEFAULT.equals(name) ? SignalLampPreset.capture(layout.defaults) : saved.get(name);
		}

		@Nullable
		public String matchingName(SignalAppearance current) {
			if (SignalLampPreset.capture(layout.defaults).matches(current)) return MOD_DEFAULT;
			for (Map.Entry<String, SignalLampPreset> entry : saved.entrySet()) if (entry.getValue().matches(current)) return entry.getKey();
			return null;
		}

		@Nullable
		public SignalAppearance apply(String name, long expectedRevision, SignalLampPreset expected, SignalAppearance current) {
			final SignalLampPreset preset = find(name);
			if (preset == null || layout != current.layout || revision != expectedRevision || !expected.matches(current)) return null;
			return preset.apply(current);
		}

		/** Ctrl-pick stacks include signal_distances even when a Mod default front has no aspect_lamps key. */
		public SignalAppearance forPlacement(SignalAppearance current, boolean back, @Nullable CompoundTag blockEntityData) {
			if (placement.isEmpty() || current != layout.defaults) return current;
			if (blockEntityData != null) {
				if (blockEntityData.contains("signal_distances") || blockEntityData.contains(back ? "aspect_lamps_back" : "aspect_lamps")) return current;
				final String routePrefix = back ? "back_route_" : "front_route_";
				for (String key : blockEntityData.getKeys()) if (key.startsWith(routePrefix)) return current;
			}
			return saved.get(placement).apply(current);
		}
	}
}
