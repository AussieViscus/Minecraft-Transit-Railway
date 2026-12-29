package org.mtr.mod.resource;

import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.Set;

/** Read one pack's preparation list without initializing the client or touching the GPU. */
final class VehiclePreloadPlan {

	final Set<String> vehicles = new LinkedHashSet<>();
	final Set<String> textures = new LinkedHashSet<>();

	VehiclePreloadPlan(JsonObject data) {
		read(data.get("vehicles"), vehicles);
		if (data.has("textures")) {
			read(data.get("textures"), textures);
			textures.removeIf(name -> !name.endsWith(".png"));
		}
	}

	private static void read(JsonElement values, Set<String> destination) {
		if (values == null || !values.isJsonArray()) {
			throw new IllegalArgumentException("Expected an array in vehicle_preload.json");
		}
		for (final JsonElement value : values.getAsJsonArray()) {
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Expected a string in vehicle_preload.json");
			}
			final String name = value.getAsString().trim();
			if (!name.isEmpty()) {
				destination.add(name);
			}
		}
	}
}
