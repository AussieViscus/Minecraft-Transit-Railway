package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.MessagePackReader;
import org.mtr.core.serializer.MessagePackWriter;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonArray;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.org.msgpack.core.MessagePack;
import org.mtr.mod.data.TrainPreset;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class TrainPerformanceTest {

	/** Reuse the real, cached rails of a non-repeating test route with a capped speed curve. */
	static VehicleExtraData withProfile(VehicleExtraData route, TrainPreset preset, int capKmh) {
		final var path = route.immutablePath;
		final int last = path.size() - 1;
		final VehicleExtraData data = VehicleExtraData.create(route.getDepotId(), route.getSidingId(), route.getRailLength(),
				new ObjectArrayList<>(route.immutableVehicleCars), ObjectArrayList.of(path.get(0)), new ObjectArrayList<>(path.subList(1, last)),
				ObjectArrayList.of(path.get(last)), path.get(0), false, preset.acceleration / 1E6, preset.braking / 1E6,
				route.getIsManualAllowed(), capKmh / 3600D, route.getManualToAutomaticTime());
		data.setSpeedCurve(preset.curve());
		return data;
	}

	@Test
	void magicCanStillRedirectBothOriginalSpeedLimitCalls() throws IOException {
		// MAGIC 1.1.0 targets moving vehicles. 1.7.1 also caps the timetable planner.
		assertSpeedHooks(Vehicle.class, "simulateMoving");
		assertSpeedHooks(Siding.class, "generatePathDistancesAndTimeSegments");
	}

	private static void assertSpeedHooks(Class<?> type, String name) throws IOException {
		final ClassNode node = new ClassNode();
		try (InputStream stream = type.getResourceAsStream(type.getSimpleName() + ".class")) {
			new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		}
		final var movement = node.methods.stream().filter(method -> name.equals(method.name)).findFirst().orElseThrow();
		boolean upcoming = false;
		boolean posted = false;
		for (final var instruction : movement.instructions) {
			if (instruction instanceof MethodInsnNode) {
				final MethodInsnNode call = (MethodInsnNode) instruction;
				upcoming |= call.owner.equals("org/mtr/core/data/Siding") && call.name.equals("getUpcomingSlowerSpeed") && call.desc.equals("(Lorg/mtr/libraries/it/unimi/dsi/fastutil/objects/ObjectList;IDDD)D");
				posted |= call.owner.equals("org/mtr/core/data/PathData") && call.name.equals("getSpeedLimitMetersPerMillisecond") && call.desc.equals("()D");
			}
		}
		assertTrue(upcoming, "Missing MAGIC's Siding.getUpcomingSlowerSpeed target");
		assertTrue(posted, "Missing MAGIC's PathData.getSpeedLimitMetersPerMillisecond target");
	}

	@Test
	void fleetCurvesPassThroughTheTableAndMatchNumericalBrakingDistances() {
		for (TrainPreset preset : TrainPreset.values()) {
			final double[] points = preset.curve();
			final TrainPerformance curve = new TrainPerformance(preset.acceleration / 1E6, preset.braking / 1E6, points);
			assertEquals(preset.acceleration, curve.acceleration(0) * 1E6, 1E-9);
			assertEquals(preset.braking, curve.deceleration(0) * 1E6, 1E-9);
			for (int i = 0; i < points.length; i += 3) {
				final double v = points[i] / 3600;
				assertEquals(points[i + 1], curve.acceleration(v) * 1E6, 1E-9);
				assertEquals(points[i + 2], curve.deceleration(v) * 1E6, 1E-9);
				assertEquals(curve.acceleration(v - 1E-8), curve.acceleration(v + 1E-8), 1E-15);
				assertEquals(curve.deceleration(v - 1E-8), curve.deceleration(v + 1E-8), 1E-15);
			}
			assertEquals(points[7], curve.acceleration(200D / 3600) * 1E6, 1E-9);
			final double step = 0.01 / 3600;
			double distance = 0;
			for (int i = 1; i <= 20000; i++) {
				final double v = i * step;
				distance += step * (v - step / 2) / curve.deceleration(v - step / 2);
				if (i % 100 == 0) {
					assertEquals(distance, curve.stoppingDistance(v), 1E-5);
					assertEquals(v, curve.brakingSpeed(distance), 1E-9);
				}
			}
		}
	}

	@Test
	void vlocityMatchesTheLevelTrackAccelerationRun() {
		// Cumulative times in VRIOGS 009.3 Rev B. The fit must also
		// work between the editor's rows on an ordinary 50 ms tick.
		final TrainPreset preset = TrainPreset.VLOCITY;
		final TrainPerformance curve = new TrainPerformance(preset.acceleration / 1E6, preset.braking / 1E6, preset.curve());
		double speed = 0, distance = 0;
		int elapsed = 0, target = 0;
		for (double seconds : new double[]{7, 15.3, 27, 44, 67, 93.2, 125, 177}) {
			target += 20;
			while (speed * 3600 < target && elapsed < 200000) {
				speed += 50 * curve.acceleration(speed);
				distance += 50 * speed;
				elapsed += 50;
			}
			assertEquals(seconds, elapsed / 1000D, 1.1, target + " km/h");
		}
		assertEquals(5294.5, distance, 18);
	}

	@Test
	void oldDataAndInvalidInputsCannotCreateZeroOrNonFiniteRates() {
		final TrainPerformance flat = new TrainPerformance(1.2E-6, 0.9E-6);
		assertFalse(flat.scaled());
		assertEquals(1.2E-6, flat.acceleration(0.04));
		assertEquals(0.9E-6, flat.deceleration(0.04));
		assertEquals(500, flat.stoppingDistance(0.03), 1E-9);
		assertEquals(0.03, flat.brakingSpeed(500), 1E-9);
		assertFalse(TrainPerformance.valid(new double[]{30, 1, 1}));
		for (double invalid : new double[]{0, -1, 21, Double.NaN, Double.POSITIVE_INFINITY}) {
			final double[] points = TrainPreset.COMENG.curve();
			points[4] = invalid;
			assertFalse(TrainPerformance.valid(points));
		}
		final double[] points = TrainPreset.SIEMENS.curve();
		points[3] = points[0];
		assertFalse(TrainPerformance.valid(points));
	}

	@Test
	void networkWorldAndClientCopiesKeepTheCurveAndCanResetIt() throws IOException {
		final Data data = new ClientData();
		final Siding siding = new Siding(new Position(0, 0, 0), new Position(30, 0, 0), 30, TransportMode.TRAIN, data);
		final double[] points = TrainPreset.VLOCITY.curve();
		siding.setSpeedCurve(points);
		final JsonObject json = Utilities.getJsonObjectFromData(siding);
		assertArrayEquals(points, new Siding(new JsonReader(json), data).getSpeedCurve());
		try (final var out = MessagePack.newDefaultBufferPacker()) {
			final MessagePackWriter writer = new MessagePackWriter(out);
			siding.serializeFullData(writer);
			writer.serialize();
			try (final var in = MessagePack.newDefaultUnpacker(out.toByteArray())) {
				assertArrayEquals(points, new Siding(new MessagePackReader(in), data).getSpeedCurve());
			}
		}
		final JsonArray path = new JsonArray();
		final JsonObject section = new JsonObject();
		section.addProperty("startDistance", 0);
		section.addProperty("endDistance", 5000);
		section.addProperty("speedLimit", 160);
		path.add(section);
		json.add("path", path);
		final VehicleExtraData extra = new VehicleExtraData(new JsonReader(json));
		final VehicleExtraData client = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(extra.copy(0))));
		assertEquals(0.09E-6, client.getPerformance().acceleration(160D / 3600), 1E-15);
		siding.setSpeedCurve();
		extra.updateData(new JsonReader(Utilities.getJsonObjectFromData(siding)));
		assertFalse(extra.getPerformance().scaled());
		json.remove("speedCurve");
		assertEquals(0, new Siding(new JsonReader(json), data).getSpeedCurve().length);
		json.add("speedCurve", new JsonArray());
		assertFalse(new VehicleExtraData(new JsonReader(json)).getPerformance().scaled());
	}
}
