package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.mod.resource.DoorAnimationType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** The server cannot load a player's pack. Check its table against the
 * shipped model files so a pack edit cannot silently desynchronise doors. */
class VicTrainDoorsTest {
	private static final Path PACK = Path.of(Files.isDirectory(Path.of("resourcepacksforgpt")) ? "." : "..")
			.resolve("resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr");

	private static JsonObject file(String name) throws IOException {
		return JsonParser.parseString(Files.readString(PACK.resolve(name.substring(4)))).getAsJsonObject();
	}

	@Test
	void bothSidesAndTheDoorAnimationMatchEveryCarInBalance() throws IOException {
		int checked = 0;
		for (JsonElement entry : file("mtr:mtr_custom_resources.json").getAsJsonArray("vehicles")) {
			final JsonObject car = entry.getAsJsonObject();
			final String id = car.get("id").getAsString();
			final VicTrainDoors fleet = Arrays.stream(VicTrainDoors.values()).filter(f -> f.centres(id) != null).findFirst().orElse(null);
			if (id.contains("sprinter")) {
				assertNull(fleet);
				continue;
			}
			assertNotNull(fleet, id);
			boolean checkedModel = false, checkedLeaf = false;
			for (JsonElement element : car.getAsJsonArray("models")) {
				final JsonObject model = element.getAsJsonObject();
				final String resource = model.get("modelResource").getAsString();
				if (resource.endsWith(".bbmodel")) {
					final JsonObject pose = file(model.get("positionDefinitionsResource").getAsString())
							.getAsJsonArray("positionDefinitions").get(0).getAsJsonObject();
					assertEquals("pose", pose.get("name").getAsString());
					checkCentres(file(resource), id, fleet, pose.has("positionsFlipped"));
					checkedModel = true;
				} else if (!checkedLeaf) {
					for (JsonElement part : file(model.get("modelPropertiesResource").getAsString()).getAsJsonArray("parts")) {
						final JsonObject leaf = part.getAsJsonObject();
						if (!leaf.has("doorAnimationType") || !leaf.has("doorZMultiplier")) continue;
						final DoorAnimationType animation = DoorAnimationType.valueOf(leaf.get("doorAnimationType").getAsString());
						final double travel = Math.abs(leaf.get("doorZMultiplier").getAsDouble());
						for (boolean opening : new boolean[]{true, false}) for (double time : new double[]{0, 0.1, 0.4, 0.65, 1}) {
							assertEquals(animation.getDoorAnimationZ(travel, false, time, opening) / travel, fleet.slide(time, opening), 1E-6, id);
						}
						checkedLeaf = true;
						break;
					}
				}
			}
			assertTrue(checkedModel && checkedLeaf, id);
			checked++;
		}
		assertEquals(19, checked);
	}

	private static void checkCentres(JsonObject model, String id, VicTrainDoors fleet, boolean flipped) {
		final Set<String> doorways = new HashSet<>();
		for (JsonElement group : model.getAsJsonArray("outliner")) {
			final JsonObject object = group.getAsJsonObject();
			if ("doorways".equals(object.get("name").getAsString())) {
				for (JsonElement child : object.getAsJsonArray("children")) doorways.add(child.getAsString());
			}
		}
		final double[] expected = Arrays.stream(fleet.centres(id)).sorted().toArray();
		for (int side : new int[]{-1, 1}) {
			final List<Double> centres = new ArrayList<>();
			for (JsonElement element : model.getAsJsonArray("elements")) {
				final JsonObject cube = element.getAsJsonObject();
				if (!doorways.contains(cube.get("uuid").getAsString()) || cube.getAsJsonArray("from").get(0).getAsDouble() * side < 0) continue;
				final double z = cube.getAsJsonArray("from").get(2).getAsDouble() + cube.getAsJsonArray("to").get(2).getAsDouble();
				centres.add((flipped ? -z : z) / 32);
			}
			assertArrayEquals(expected, centres.stream().mapToDouble(Double::doubleValue).sorted().toArray(), 1E-5, id);
		}
	}
}
