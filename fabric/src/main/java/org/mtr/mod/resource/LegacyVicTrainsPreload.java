package org.mtr.mod.resource;

import org.mtr.core.data.TransportMode;
import org.mtr.mapping.mapper.ResourceManagerHelper;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** The original Vic Trains through HCMT-Traction packs predate vehicle_preload.json. */
final class LegacyVicTrainsPreload {

	private static final String[] SUBURBAN = {"melbourne_xtrapolis", "melbourne_comeng", "melbourne_siemens"};

	enum Layout { ORIGINAL, HCMT, METRO }

	private LegacyVicTrainsPreload() {
	}

	static Map<String, String> carFolders() {
		final Map<String, String> folders = new LinkedHashMap<>();
		for (final String folder : SUBURBAN) {
			for (final String suffix : new String[]{"front_cab_1", "back_cab_2", "carriage_trailer"}) {
				folders.put("mtr_custom_train_" + folder + "_" + suffix, folder);
			}
		}
		for (final String suffix : new String[]{"9001_cab_1", "9101_trailer", "9201_trailer", "9301_trailer", "9701_trailer", "9801_trailer", "9901_cab_2"}) {
			folders.put("melbourne_hcmt_" + suffix, "melbourne_hcmt");
		}
		for (final String suffix : new String[]{"front", "middle", "rear"}) {
			folders.put("vline_vlocity_" + suffix, "vline_vlocity");
		}
		return folders;
	}

	// Require an exact inventory, including the older suburban materials.
	// Start the four large VLocity decodes first, as the pack builder does.
	static Set<String> legacyTextures(Layout layout) {
		final Set<String> textures = new LinkedHashSet<>();
		addTextures(textures, "vline_vlocity", "interior", "exterior", "exterior_middle", "interior_middle", "black", "cab_amber", "cab_blue",
				"cab_charcoal", "cab_desk_base", "cab_desk_edge", "cab_desk_grey", "cab_green", "cab_panel", "cab_red", "cab_rubber",
				"cab_silver", "glass", "head_light", "saloon_light", "tail_light");
		addTextures(textures, "melbourne_hcmt", "saloon_floor_mid", "saloon_floor_tc", "saloon_floor_dmp", "cab_mask", "cab_speed_idle",
				"door_decal", "door_inside", "door_outside", "exterior_palette", "fleet_numbers", "gangway_ceiling", "gangway_floor",
				"gangway_outer", "gangway_side", "gear", "saloon", "skin_intermediate", "skin_tc");
		if (layout != Layout.ORIGINAL) {
			addTextures(textures, "melbourne_hcmt", "saloon_floor_dt", "cab_desk", "detail", "glass", "signs");
		}
		if (layout == Layout.METRO) {
			for (final String folder : SUBURBAN) {
				addTextures(textures, folder, "deck_trailer", "deck_motor", "decals", "desk", "detail", "front", "gangway_ceiling", "gangway_floor",
						"gangway_outer", "gangway_side", "glass", "skin_motor", "skin_trailer", "trim", "vinyl");
			}
		} else {
			for (final String folder : SUBURBAN) {
				addTextures(textures, folder, "badak", "black", "blue", "canmagi_1", "chair", "cheonjang", "darkgray", "driverwall_in", "dt138", "dt71", "front",
						"gray", "habu", "headlight", "item1", "jibung", "led", "lightgray", "linemap", "mak", "priorityseat", "red", "sadari",
						"side_m", "side_m_1", "side_mc", "side_mc_1", "sidemirror", "silver", "white", "wiper1", "wiper2", "yellow", folder);
			}
			addTextures(textures, "melbourne_xtrapolis", "back_in", "chair_yellow", "door", "door_in", "frontside", "frontside_1", "lcda", "lime");
			addTextures(textures, "melbourne_siemens", "busanair", "chair_yellow", "doorside", "inside");
			addTextures(textures, "melbourne_comeng", "aircon", "door", "door_in", "doorfront", "doormiddle", "lime", "paechal");
		}
		return textures;
	}

	private static void addTextures(Set<String> textures, String folder, String... names) {
		for (final String name : names) {
			textures.add("mtr:" + folder + "/" + name + ".png");
		}
	}

	static void resolve(Set<VehicleResource> cars, Set<String> textures) {
		// Require the complete fixed fleet in its original folders. Never
		// opt unrelated packs or resource pack creator previews into baking.
		final Map<String, String> folders = carFolders();
		final Set<VehicleResource> resolved = new LinkedHashSet<>();
		for (final Map.Entry<String, String> entry : folders.entrySet()) {
			final int previousSize = resolved.size();
			CustomResourceLoader.getVehicleById(TransportMode.TRAIN, entry.getKey(), vehicle -> {
				if (!vehicle.rightBoolean() && vehicle.left().hasFixedObjIn("mtr:" + entry.getValue() + "/")) {
					resolved.add(vehicle.left());
				}
			});
			if (previousSize == resolved.size()) {
				return;
			}
		}
		// Match the pack builder's five texture directories. OBJ materials
		// reference many PNGs that are absent from the car definitions.
		final Set<String> found = new LinkedHashSet<>();
		for (final String folder : new LinkedHashSet<>(folders.values())) {
			ResourceManagerHelper.readDirectory(folder, (id, stream) -> {
				final String path = id.data.toString();
				if (path.startsWith("mtr:" + folder + "/") && path.endsWith(".png")) {
					found.add(path);
				}
			});
		}
		for (final Layout layout : Layout.values()) {
			final Set<String> expected = legacyTextures(layout);
			if (found.equals(expected)) {
				Init.LOGGER.info("Preparing legacy Vic Trains models without a preload list ({})", layout);
				cars.addAll(resolved);
				textures.addAll(expected);
				return;
			}
		}
	}
}
