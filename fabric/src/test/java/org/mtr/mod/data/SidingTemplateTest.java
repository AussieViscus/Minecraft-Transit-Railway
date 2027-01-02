package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.core.data.TransportMode.TRAIN;

class SidingTemplateTest {

	private static Siding siding(TransportMode mode, double length) {
		return new Siding(new Position(0, 0, 0), new Position(100, 0, 0), length, mode, new Data() {});
	}

	private static VehicleCar car(String id) {
		return new VehicleCar(id, 20, 3, 6, -6, 0.25, 0.5);
	}

	private static Siding source() {
		final Siding source = siding(TRAIN, 200);
		source.setName("Yard-47");
		source.setVehicleCars(ObjectArrayList.of(car("cab_1"), car("trailer"), car("trailer"), car("cab_2")));
		source.setMaxVehicles(7);
		source.setAcceleration(1.3E-6);
		source.setDeceleration(1.4E-6);
		source.setSpeedCurve(TrainPreset.SIEMENS.curve());
		source.setMaxManualSpeed(130.5 / 3600);
		source.setDelayedVehicleSpeedIncreasePercentage(25);
		source.setDelayedVehicleReduceDwellTimePercentage(85);
		source.setEarlyVehicleIncreaseDwellTime(true);
		source.setCbtcEnabled(true);
		source.setManualToAutomaticTime(62500);
		return source;
	}

	@Test
	void savedTemplatesKeepSettingsAndOrderedCarsButExcludeTheSidingNumber(@TempDir Path dir) throws IOException {
		final Siding source = source();
		final SidingTemplate limited = new SidingTemplate("Limited", source);
		source.setIsManual(true);
		final SidingTemplate manual = new SidingTemplate("Manual", source);
		source.setUnlimitedVehicles(true);
		final SidingTemplate unlimited = new SidingTemplate("Unlimited", source);
		source.getVehicleCars().clear();
		final Path file = dir.resolve("templates.json");
		SidingTemplate.write(file, Arrays.asList(limited, manual, unlimited));
		assertFalse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8).contains("Yard-47"));
		final List<SidingTemplate> templates = SidingTemplate.read(file);
		assertEquals(Arrays.asList("Limited", "Manual", "Unlimited"), templates.stream().map(template -> template.name).sorted().collect(Collectors.toList()));

		for (final SidingTemplate template : templates) {
			final Siding target = siding(TRAIN, 100);
			target.setName("12B");
			target.setEarlyVehicleIncreaseDwellTime(false);
			assertEquals(TRAIN, template.transportMode);
			assertTrue(template.resolve(SidingTemplateTest::car).apply(target));
			assertEquals("12B", target.getName());
			assertEquals(Arrays.asList("cab_1", "trailer", "trailer", "cab_2"), target.getVehicleCars().stream().map(VehicleCar::getVehicleId).collect(Collectors.toList()));
			assertEquals("Manual".equals(template.name), target.getIsManual());
			assertEquals("Unlimited".equals(template.name), target.getIsUnlimited());
			if ("Limited".equals(template.name)) assertEquals(7, target.getMaxVehicles());
			assertEquals(source.getAcceleration(), target.getAcceleration());
			assertEquals(source.getDeceleration(), target.getDeceleration());
			assertArrayEquals(source.getSpeedCurve(), target.getSpeedCurve());
			assertEquals(source.getMaxManualSpeed(), target.getMaxManualSpeed());
			assertEquals(25, target.getDelayedVehicleSpeedIncreasePercentage());
			assertEquals(85, target.getDelayedVehicleReduceDwellTimePercentage());
			assertTrue(target.getEarlyVehicleIncreaseDwellTime());
			assertTrue(target.isCbtcEnabled());
			assertEquals(62500, target.getManualToAutomaticTime());
		}
	}

	@Test
	void applyingLegacyTemplateClearsPreviousCurve(@TempDir Path dir) throws IOException {
		final Siding target = source();
		final Path file = dir.resolve("old.json");
		SidingTemplate.write(file, Arrays.asList(new SidingTemplate("Old", target)));
		final String old = Files.readString(file).replaceFirst("\"speedCurve\"\\s*:\\s*\\[[^\\]]*\\],", "");
		Files.writeString(file, old.replace("\"cbtcEnabled\": true,", ""));
		assertTrue(SidingTemplate.read(file).get(0).resolve(SidingTemplateTest::car).apply(target));
		assertEquals(0, target.getSpeedCurve().length);
		assertFalse(target.isCbtcEnabled());
	}

	@Test
	void fitIncludesOnlyInteriorCouplingsAndUsesCurrentModelDimensions() {
		final SidingTemplate template = new SidingTemplate("Four cars", source());
		final SidingTemplate.Resolved original = template.resolve(SidingTemplateTest::car);
		final Siding target = siding(TRAIN, 82.25);
		assertEquals(4 * 20 + 3 * 0.75, original.length);
		assertEquals(83, original.requiredBlocks());
		assertTrue(original.canApply(target));
		assertTrue(original.apply(target));
		assertEquals(4, target.getVehicleCars().size());
		assertRejected(original, siding(TRAIN, 82.249));

		final SidingTemplate.Resolved longer = template.resolve(id -> "trailer".equals(id) ? new VehicleCar(id, 21, 3, 6, -6, 0.25, 0.5) : car(id));
		assertEquals(84.25, longer.length);
		assertRejected(longer, target);
		final Siding longerTarget = siding(TRAIN, 84.25);
		assertTrue(longer.apply(longerTarget));
		assertEquals(21, longerTarget.getVehicleCars().get(1).getLength());
	}

	@Test
	void missingModelsAndIncompatibleTransportLeaveTheSidingAlone() {
		final SidingTemplate template = new SidingTemplate("Four cars", source());
		final SidingTemplate.Resolved missing = template.resolve(id -> "trailer".equals(id) ? null : car(id));
		assertTrue(missing.missingVehicle);
		assertRejected(missing, siding(TRAIN, 200));

		final Siding oneCar = source();
		oneCar.setVehicleCars(ObjectArrayList.of(car("cab_1")));
		final SidingTemplate.Resolved single = new SidingTemplate("Single car", oneCar).resolve(SidingTemplateTest::car);
		assertEquals(20, single.length);
		assertEquals(20, single.requiredBlocks());
		assertRejected(single, siding(TransportMode.BOAT, 200));
	}

	private static void assertRejected(SidingTemplate.Resolved resolved, Siding target) {
		target.setVehicleCars(ObjectArrayList.of(car("original")));
		target.setName("15");
		target.setMaxVehicles(3);
		final JsonObject before = Utilities.getJsonObjectFromData(target);
		assertFalse(resolved.canApply(target));
		assertFalse(resolved.apply(target));
		assertEquals(before, Utilities.getJsonObjectFromData(target));
	}

	@Test
	void anInvalidSaveLeavesTheExistingLibraryIntact(@TempDir Path dir) throws IOException {
		final Path file = dir.resolve("config/templates.json");
		assertTrue(SidingTemplate.read(file).isEmpty());
		SidingTemplate.write(file, Arrays.asList(new SidingTemplate("First", source())));
		SidingTemplate.write(file, Arrays.asList(new SidingTemplate("Second", source())));
		assertThrows(IOException.class, () -> SidingTemplate.write(file, Arrays.asList(new SidingTemplate("  ", source()))));
		assertEquals("Second", SidingTemplate.read(file).get(0).name);
	}

	@Test
	void malformedJsonReportsAnError(@TempDir Path dir) throws IOException {
		final Path file = dir.resolve("templates.json");
		Files.write(file, "[{".getBytes(StandardCharsets.UTF_8));
		assertThrows(IOException.class, () -> SidingTemplate.read(file));
	}
}
