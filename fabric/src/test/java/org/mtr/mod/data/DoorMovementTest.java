package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.TransportMode;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mod.resource.DoorAnimationType;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DoorMovementTest {

	@Test
	void preservesTheOriginalHistoryKeysAcrossReversals() throws Exception {
		final PersistentVehicleData data = new PersistentVehicleData(ObjectImmutableList.of(), TransportMode.TRAIN);
		final Field field = PersistentVehicleData.class.getDeclaredField("doorMovementInterpolations");
		field.setAccessible(true);
		final Map<?, ?> states = (Map<?, ?>) field.get(data);
		final Map<String, Object> reference = new HashMap<>();
		for (int pass = 0; pass < 4; pass++) {
			for (final double multiplier : new double[]{0, -0.0, 1, -1, Math.nextUp(1.0), Math.nextDown(1.0), 2.375, Double.MIN_VALUE, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN, Double.longBitsToDouble(0x7FF8000000000001L)}) {
				for (final DoorAnimationType type : DoorAnimationType.values()) {
					for (final boolean flipped : new boolean[]{false, true}) {
						data.getInterpolatedDoorValue(type, multiplier, flipped, pass * 0.1, pass % 2 == 1);
						final String key = multiplier + "_" + type + "_" + flipped;
						final Object[] variants = (Object[]) states.get(Double.doubleToLongBits(multiplier));
						final Object history = variants[2 * type.ordinal() + (flipped ? 1 : 0)];
						assertNotNull(history);
						reference.putIfAbsent(key, history);
						assertSame(reference.get(key), history);
					}
				}
			}
		}
		assertEquals(reference.size(), new HashSet<>(reference.values()).size());
	}

	@Test
	void closingCurvesAndManualOverridesPreserveTheFloatResult() throws Exception {
		final PersistentVehicleData data = new PersistentVehicleData(ObjectImmutableList.of(), TransportMode.TRAIN);
		final Field progress = PersistentVehicleData.class.getDeclaredField("doorValue");
		progress.setAccessible(true);
		for (int tick = 100; tick >= 0; tick--) {
			final double value = tick / 100.0;
			progress.setDouble(data, value);
			for (final DoorAnimationType type : DoorAnimationType.values()) {
				for (final double multiplier : new double[]{0, -0.0, 1, -1, 10.5, -9.375}) {
					for (final boolean flipped : new boolean[]{false, true}) {
						for (final double override : new double[]{0, 0.2, -0.7, 1}) {
							final float normal = (float) type.getDoorAnimationZ(multiplier, flipped, value, false);
							final float forced = (float) (override * multiplier) * (flipped ? -1 : 1);
							final float expected = Math.abs(forced) > Math.abs(normal) ? forced : normal;
							assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(data.getInterpolatedDoorValue(type, multiplier, flipped, override, false)));
						}
					}
				}
			}
		}
	}
}
