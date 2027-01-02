package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.Data;
import org.mtr.core.data.Position;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.libraries.com.google.gson.JsonElement;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.com.google.gson.JsonParser;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class XTrapolis200Test {

	private static List<VehicleCar> set() throws IOException {
		final Path file = Path.of(Files.isDirectory(Path.of("resourcepacksforgpt")) ? "." : "..")
				.resolve("resourcepacksforgpt/MTR_VicTrains_RP-Balance/assets/mtr/mtr_custom_resources.json");
		final List<VehicleCar> result = new ArrayList<>();
		for (final JsonElement entry : JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonArray("vehicles")) {
			final JsonObject car = entry.getAsJsonObject();
			final String id = car.get("id").getAsString();
			if (!id.startsWith("melbourne_xt2_")) continue;
			result.add(new VehicleCar(id, car.get("length").getAsDouble(), car.get("width").getAsDouble(),
					car.get("bogie1Position").getAsDouble(), car.get("bogie2Position").getAsDouble(),
					car.get("couplingPadding1").getAsDouble(), car.get("couplingPadding2").getAsDouble()));
		}
		return result;
	}

	@Test
	void identifiesCompleteSetsInOrder() throws IOException {
		final List<VehicleCar> cars = set();
		assertTrue(XTrapolis200.isWholeFormation(cars));
		assertFalse(XTrapolis200.isWholeFormation(Collections.emptyList()));
		assertFalse(XTrapolis200.isWholeFormation(cars.subList(0, 5)));
		final ObjectArrayList<VehicleCar> pair = new ObjectArrayList<>(cars);
		pair.addAll(cars);
		assertTrue(XTrapolis200.isWholeFormation(pair));
		assertEquals(288.7, Siding.getTotalVehicleLength(pair), 1E-8);
		Collections.swap(pair, 7, 8);
		assertFalse(XTrapolis200.isWholeFormation(pair));
	}

	private static Siding siding(int blocks) {
		return new Siding(new Position(0, 0, 0), new Position(blocks, 0, 0), blocks, TransportMode.TRAIN, new Data() {});
	}

	@Test
	void manuallySelectedCarsAndPresetSurviveSavingAndReapplyingATemplate(@TempDir Path dir) throws IOException {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>(set());
		final Siding source = siding(145);
		source.setVehicleCars(cars);
		final TrainPreset preset = TrainPreset.XTRAPOLIS_200;
		source.setAcceleration(preset.acceleration / 1E6);
		source.setDeceleration(preset.braking / 1E6);
		source.setSpeedCurve(preset.curve());
		source.setMaxManualSpeed(130D / 3600);
		final Path file = dir.resolve("templates.json");
		SidingTemplate.write(file, Collections.singletonList(new SidingTemplate("XT2", source)));
		final SidingTemplate.Resolved saved = SidingTemplate.read(file).get(0).resolve(id ->
				cars.stream().filter(car -> car.getVehicleId().equals(id)).findFirst().orElse(null));
		assertEquals(145, saved.requiredBlocks());
		assertFalse(saved.apply(siding(144)));
		final Siding target = siding(145);
		assertTrue(saved.apply(target));
		assertEquals(6, target.getVehicleCars().size());
		assertTrue(XTrapolis200.isWholeFormation(target.getVehicleCars()));
		assertEquals(source.getAcceleration(), target.getAcceleration());
		assertEquals(source.getDeceleration(), target.getDeceleration());
		assertArrayEquals(preset.curve(), target.getSpeedCurve());
		assertEquals(source.getMaxManualSpeed(), target.getMaxManualSpeed());
	}

	@Test
	void stockHasItsOwnEditableCurve() {
		final TrainPreset profile = TrainPreset.XTRAPOLIS_200;
		assertEquals(1.20, profile.acceleration);
		assertEquals(1.15, profile.braking);
		assertNotEquals(TrainPreset.XTRAPOLIS.label, profile.label);
		final double[] rows = profile.curve();
		assertEquals(130, rows[6]);
		rows[6] = 80;
		assertEquals(130, profile.curve()[6]);
	}
}
