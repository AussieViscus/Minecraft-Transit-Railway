package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.Direction;
import org.mtr.mod.data.XTrapolis200;
import org.mtr.mod.structure.PlatformPlan.Failure;
import org.mtr.mod.structure.PlatformSettings.Finish;
import org.mtr.mod.structure.PlatformSettings.Screens;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlatformPlanTest {
	private static Position pos(int x, int z) {
		return new Position(x, -42, z);
	}

	private static Rail rail(Position a, Position b) {
		final Angle heading = a.getX() == b.getX() ? a.getZ() < b.getZ() ? Angle.S : Angle.N : a.getX() < b.getX() ? Angle.E : Angle.W;
		final Rail rail = Rail.newPlatformRail(a, heading, b, heading.getOpposite(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
		assertTrue(rail.isValid());
		return rail;
	}

	@Test
	void eitherDiagonalWorksInEitherOrderAndOnlyTheFirstSideGetsSingleSidedCoping() {
		for (boolean alongX : new boolean[]{true, false}) {
			for (int length : new int[]{2, 5, 27}) {
				for (boolean single : new boolean[]{true, false}) {
					for (int i = 0; i < 4; i++) {
						final int dx = (alongX ? length : 5) - 1, dz = (alongX ? 5 : length) - 1;
						final Position a = pos((i & 1) == 0 ? 0 : -dx, (i & 2) == 0 ? 0 : -dz);
						final Position b = pos((i & 1) == 0 ? -dx : 0, (i & 2) == 0 ? -dz : 0);
						final List<Rail> tracks = alongX ?
								Arrays.asList(rail(pos(-50, 2), pos(15, 2)), rail(pos(1, -6), pos(-31, -6))) :
								Arrays.asList(rail(pos(2, -50), pos(2, 15)), rail(pos(-6, 1), pos(-6, -31)));
						final PlatformPlan plan = new PlatformPlan(a, b, new PlatformSettings(single, Finish.REGIONAL, Screens.NONE), tracks);
						assertNull(plan.failure);
						assertEquals(length, plan.length());
						assertEquals(5, plan.width());
						assertEquals(-42, plan.y);
						int edges = 0;
						for (int x = -dx; x <= 0; x++) {
							for (int z = -dz; z <= 0; z++) {
								final int across = alongX ? z : x;
								final Direction expected = single && across != (alongX ? a.getZ() : a.getX()) ? null :
										across == 0 ? alongX ? Direction.SOUTH : Direction.EAST :
												across == -4 ? alongX ? Direction.NORTH : Direction.WEST : null;
								assertEquals(expected, plan.edgeFacing(x, z));
								if (expected != null) edges++;
							}
						}
						assertEquals((single ? 1 : 2) * length, edges);
						assertEquals(0, plan.doorCount());
					}
				}
			}
		}
	}

	@Test
	void rejectsInvalidOrAmbiguousSelectionsAndUnmarkedCrossings() {
		final Position a = pos(0, 0), b = pos(6, 45);
		final Rail track = rail(pos(-2, 0), pos(-2, 45));
		assertEquals(Failure.LEVEL, plan(a, b.offset(0, 1, 0), track).failure);
		assertEquals(Failure.CORNERS, plan(a, pos(0, 77), track).failure);
		assertEquals(Failure.SIZE, plan(a, pos(2048, 1), track).failure);
		assertEquals(Failure.SIZE, plan(a, pos(128, 128), track).failure);
		assertEquals(Failure.NO_RAIL, plan(a, b).failure);
		assertEquals(Failure.NO_RAIL, plan(a, b, rail(pos(-2, 47), pos(-2, 78))).failure);
		assertEquals(Failure.NO_RAIL, plan(a, b, rail(pos(-2, 0).offset(0, 10, 0), pos(-2, 45).offset(0, 10, 0))).failure);
		assertEquals(Failure.AMBIGUOUS, plan(a, b, track, rail(pos(-1, -2), pos(7, -2))).failure);
		assertEquals(Failure.CROSSING, plan(a, b, track, rail(pos(-100, 25), pos(100, 25))).failure);
		assertEquals(Failure.CROSSING, plan(a, b, rail(pos(-1, 0), pos(-1, 45))).failure);
		assertNull(plan(a, b, track, rail(pos(-100, 25).offset(0, 10, 0), pos(100, 25).offset(0, 10, 0))).failure);
	}

	private static PlatformPlan plan(Position a, Position b, Rail... rails) {
		return new PlatformPlan(a, b, PlatformSettings.DEFAULT, Arrays.asList(rails));
	}

	@Test
	void bothScreenRowsFollowTheirOwnExitNodeWithSubBlockPrecision() {
		for (Screens mode : new Screens[]{Screens.RIGHT, Screens.LEFT}) {
			final PlatformSettings settings = new PlatformSettings(false, Finish.METRO_TUNNEL, mode);
			final PlatformPlan plan = new PlatformPlan(pos(2, 181), pos(8, -5), settings, Arrays.asList(
					rail(pos(0, 172), pos(0, 0)), rail(pos(10, 5), pos(10, 175))));
			assertNull(plan.failure);
			assertEquals(42, plan.doorCount());
			for (Direction facing : new Direction[]{Direction.WEST, Direction.EAST}) {
				final int right = facing == Direction.WEST ? -1 : 1;
				final int travel = mode == Screens.RIGHT ? right : -right;
				final int stop = facing == Direction.WEST ? travel > 0 ? 172 : 0 : travel > 0 ? 175 : 5;
				int count = 0;
				for (int z = -5; z <= 181; z++) {
					final Integer shift = plan.doorShift(facing, facing == Direction.WEST ? 2 : 8, z);
					if (shift == null) continue;
					final int index = travel > 0 ? 20 - count : count;
					assertEquals(stop - travel * HcmtDoors.distance(index), z + right * shift / 16D, 1.0 / 32);
					assertTrue(z > plan.minZ && z < plan.maxZ);
					count++;
				}
				assertEquals(21, count);
			}
		}
	}

	@Test
	void shortScreenRunsClipWholeOpeningsAndKeepGlassBetweenThem() {
		final Rail track = rail(pos(-7, -2), pos(160, -2));
		final PlatformSettings settings = new PlatformSettings(true, Finish.METRO_TUNNEL, Screens.RIGHT);
		final PlatformPlan plan = new PlatformPlan(pos(160, 0), pos(135, 5), settings, Collections.singletonList(track));
		assertNull(plan.failure);
		assertEquals(3, plan.doorCount());
		assertNull(plan.doorShift(Direction.SOUTH, 154, 5));
		assertEquals(Failure.NO_DOORS, new PlatformPlan(pos(160, 0), pos(159, 5), settings, Collections.singletonList(track)).failure);
	}

	@Test
	void ordinaryTrackUsesTheSelectedEndButAPlatformRailTakesPrecedenceInEitherOrder() {
		final Position a = pos(-20, 0), b = pos(160, 4);
		final PlatformSettings settings = new PlatformSettings(true, Finish.METRO_TUNNEL, Screens.RIGHT);
		final Rail ordinary = Rail.newRail(pos(-100, -2), Angle.E, pos(0, -2), Angle.W, Rail.Shape.QUADRATIC, 0,
				new ObjectArrayList<>(), 100, 100, false, false, true, false, true, TransportMode.TRAIN);
		final PlatformPlan noStop = new PlatformPlan(a, b, settings, Collections.singletonList(ordinary));
		assertNull(noStop.failure);
		assertEquals(21, noStop.doorCount());
		assertNotNull(noStop.doorShift(Direction.NORTH, 154, 0));
		final Rail platform = rail(pos(0, -2), pos(150, -2));
		for (List<Rail> rails : Arrays.asList(Arrays.asList(ordinary, platform), Arrays.asList(platform, ordinary))) {
			final PlatformPlan withStop = new PlatformPlan(a, b, settings, rails);
			assertNull(withStop.failure);
			assertNull(withStop.doorShift(Direction.NORTH, 154, 0));
			assertNotNull(withStop.doorShift(Direction.NORTH, 144, 0));
			assertEquals(21, withStop.doorCount());
		}
	}

	@Test
	void multipleStopsOnOneEdgeAreAmbiguousOnlyWhenFittingScreens() {
		final Position a = pos(2, 0), b = pos(5, 320);
		final List<Rail> rails = Arrays.asList(rail(pos(0, 0), pos(0, 160)), rail(pos(0, 160), pos(0, 320)));
		final PlatformSettings settings = new PlatformSettings(true, Finish.METRO_TUNNEL, Screens.LEFT);
		assertEquals(Failure.AMBIGUOUS, new PlatformPlan(a, b, settings, rails).failure);
		assertNull(new PlatformPlan(a, b, new PlatformSettings(true, Finish.METRO_TUNNEL, Screens.NONE), rails).failure);
	}

	@Test
	void exactHcmtIdentityRejectsLookalikesAndMixedConsists() {
		final VehicleCar cab = car("melbourne_hcmt_9001_cab_1");
		assertTrue(HcmtDoors.accepts(Arrays.asList(cab, car("melbourne_hcmt_9101_trailer"), car("melbourne_hcmt_9901_cab_2"))));
		assertFalse(HcmtDoors.accepts(Collections.emptyList()));
		assertFalse(HcmtDoors.accepts(Arrays.asList(cab, car("mtr_custom_train_melbourne_comeng_front_cab_1"))));
		assertFalse(HcmtDoors.accepts(Collections.singletonList(car("melbourne_hcmt_9001_cab_1_fake"))));
		assertEquals(160.196, HcmtDoors.LENGTH, 1E-6);
		for (int i = 0; i < HcmtDoors.COUNT; i++) {
			assertEquals(HcmtDoors.LENGTH, HcmtDoors.distance(i) + HcmtDoors.distance(20 - i), 1E-6);
			if (i > 0) assertTrue(HcmtDoors.distance(i) - HcmtDoors.distance(i - 1) > 6);
		}
	}

	private static VehicleCar car(String id) {
		return new VehicleCar(id, 22.18, 3.04, -7.55, 7.55, 0, 0);
	}

	@Test
	void xt2FollowsBothStoppingEndsAndIncludesTheSecondUnitOnLongDecks() {
		for (Screens mode : new Screens[]{Screens.XT2_RIGHT, Screens.XT2_LEFT}) {
			for (int length : new int[]{145, 162, 288, 289, 305}) {
				final PlatformSettings settings = new PlatformSettings(false, Finish.METRO_TUNNEL, mode);
				final PlatformPlan plan = new PlatformPlan(pos(2, 0), pos(8, length - 1), settings, Arrays.asList(
						rail(pos(0, length - 1), pos(0, 0)), rail(pos(10, 0), pos(10, length - 1))));
				assertNull(plan.failure);
				final int count = length >= 289 ? 36 : 18;
				assertEquals(count * 2, plan.doorCount());
				for (Direction facing : new Direction[]{Direction.WEST, Direction.EAST}) {
					final int right = facing == Direction.WEST ? -1 : 1;
					final int travel = mode == Screens.XT2_RIGHT ? right : -right;
					final int stop = travel > 0 ? length - 1 : 0;
					for (int i = 0; i < count; i++) {
						final double centre = stop - travel * XTrapolis200.doorDistance(i);
						final int column = (int) Math.round(centre);
						final Integer shift = plan.doorShift(facing, facing == Direction.WEST ? 2 : 8, column);
						assertNotNull(shift);
						assertEquals(centre, column + right * shift / 16D, 1D / 32);
					}
				}
			}
		}
	}

	@Test
	void settingsRoundTripAndInvalidPacketsAreRejected() {
		for (Finish finish : Finish.values()) for (Screens screens : Screens.values()) for (boolean single : new boolean[]{true, false}) {
			final PlatformSettings value = PlatformSettings.decode(new PlatformSettings(single, finish, screens).encode());
			assertNotNull(value);
			assertEquals(finish, value.finish);
			assertEquals(screens, value.screens);
			assertEquals(single, value.singleSided);
		}
		assertEquals(Screens.RIGHT, PlatformSettings.decode(8).screens);
		assertEquals(Screens.LEFT, PlatformSettings.decode(16).screens);
		assertEquals(Screens.XT2_RIGHT, PlatformSettings.decode(24).screens);
		assertEquals(Screens.XT2_LEFT, PlatformSettings.decode(32).screens);
		for (int value : new int[]{-1, 6, 7, 30, 38, 40, Integer.MAX_VALUE}) assertNull(PlatformSettings.decode(value));
	}
}
