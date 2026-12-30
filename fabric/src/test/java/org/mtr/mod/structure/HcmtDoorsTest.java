package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.*;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class HcmtDoorsTest {

	@Test
	void serverDoorwaysMatchTheSevenCarLayoutForEitherLeadingCabAndAllBearings() {
		for (boolean alongX : new boolean[]{true, false}) {
			for (int sign : new int[]{1, -1}) {
				for (boolean reverse : new boolean[]{true, false}) {
					final List<HcmtDoors.Opening> openings = new ArrayList<>();
					final TestTrain train = train(alongX, sign, false);
					train.move(440, 0, reverse);
					HcmtDoors.sample(train, openings);
					assertEquals(21, openings.size());
					final List<Double> distances = new ArrayList<>();
					for (HcmtDoors.Opening opening : openings) {
						assertEquals(-42, opening.y, 1E-6);
						assertEquals(0.5, alongX ? opening.z : opening.x, 1E-6);
						assertEquals(1, Math.abs(alongX ? opening.acrossZ : opening.acrossX), 1E-6);
						assertFalse(opening.release);
						distances.add(80 - sign * ((alongX ? opening.x : opening.z) - 0.5));
					}
					Collections.sort(distances);
					for (int i = 0; i < openings.size(); i++) assertEquals(HcmtDoors.distance(i), distances.get(i), 1E-6);
				}
			}
		}
	}

	@Test
	void movingDepotAndMixedTrainsNeverReleaseAnOpening() {
		final List<HcmtDoors.Opening> openings = new ArrayList<>();
		final TestTrain train = train(true, 1, false);
		train.move(440, 0.001, false);
		HcmtDoors.sample(train, openings);
		train.move(0, 0, false);
		HcmtDoors.sample(train, openings);
		final TestTrain mixed = train(false, -1, true);
		mixed.move(440, 0, false);
		HcmtDoors.sample(mixed, openings);
		assertTrue(openings.isEmpty());
	}

	@Test
	void screenFollowsTheHcmtPlugAndSlidingPhases() {
		assertEquals(0, HcmtDoors.slide(0.04, true), 1E-6);
		assertEquals(1, HcmtDoors.slide(0.5, true), 1E-6);
		assertEquals(1, HcmtDoors.slide(1, false), 1E-6);
		assertEquals(2 / 12.3, HcmtDoors.slide(0.4, false), 1E-6);
		assertEquals(0, HcmtDoors.slide(0, false), 1E-6);
	}

	private static TestTrain train(boolean alongX, int sign, boolean mixed) {
		final Position a = new Position(alongX ? -360 * sign : 0, -42, alongX ? 0 : -360 * sign);
		final Position b = new Position(alongX ? 80 * sign : 0, -42, alongX ? 0 : 80 * sign);
		final Angle heading = alongX ? sign == 1 ? Angle.E : Angle.W : sign == 1 ? Angle.S : Angle.N;
		final Rail rail = Rail.newPlatformRail(a, heading, b, heading.getOpposite(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
		final PathData path = new PathData(rail, 0, 0, 1, 0, 440, a, heading, b, heading.getOpposite());
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		for (String suffix : new String[]{"9001_cab_1", "9101_trailer", "9201_trailer", "9301_trailer", "9701_trailer", "9801_trailer", "9901_cab_2"}) {
			final boolean cab = suffix.contains("cab");
			final String id = mixed && suffix.equals("9301_trailer") ? "other_train" : "melbourne_hcmt_" + suffix;
			final double bogie = cab ? 8.1 : 7.55;
			cars.add(new VehicleCar(id, cab ? 24.648 : 22.18, 3.04, -bogie, bogie, 0, 0));
		}
		return new TestTrain(VehicleExtraData.create(1, 2, 170, cars, new ObjectArrayList<>(), new ObjectArrayList<>(),
				new ObjectArrayList<>(), path, false, 0.000004, 0.000004, true, 0.03, 10000));
	}

	private static final class TestTrain extends Vehicle {
		TestTrain(VehicleExtraData data) {
			super(data, null, TransportMode.TRAIN, new ClientData());
		}

		void move(double progress, double velocity, boolean reverse) {
			railProgress = progress;
			speed = velocity;
			reversed = reverse;
		}
	}
}
