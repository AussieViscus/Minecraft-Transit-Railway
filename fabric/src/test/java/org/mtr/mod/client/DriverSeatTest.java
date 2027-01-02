package org.mtr.mod.client;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;

import static org.junit.jupiter.api.Assertions.*;

class DriverSeatTest {

	private static final String[][] CABS = {
			{"melbourne_hcmt_9001_cab_1", "melbourne_hcmt_9901_cab_2"},
			{"mtr_custom_train_melbourne_siemens_front_cab_1", "mtr_custom_train_melbourne_siemens_back_cab_2"},
			{"mtr_custom_train_melbourne_comeng_front_cab_1", "mtr_custom_train_melbourne_comeng_back_cab_2"},
			{"mtr_custom_train_melbourne_xtrapolis_front_cab_1", "mtr_custom_train_melbourne_xtrapolis_back_cab_2"},
			{"vline_vlocity_front", "vline_vlocity_rear"},
			{"melbourne_xt2_8105_cab_1", "melbourne_xt2_8605_cab_2"}
	};

	@Test
	void onlyTheDrivingCarsHaveActiveChairs() {
		for (String[] pair : CABS) {
			final DriverSeat front = DriverSeat.forCar(pair[0]), rear = DriverSeat.forCar(pair[1]);
			assertNotNull(front);
			assertNotNull(rear);
			assertEquals(-1, front.facing);
			assertEquals(1, rear.facing);
			assertEquals(-front.z, rear.z);
			assertEquals(-front.x, rear.x);
			assertEquals(front.drop, rear.drop);
			assertEquals(pair[0].equals("vline_vlocity_front") ? 0.31 : 0.20, front.drop, 1E-6);
		}
		for (String id : new String[]{"", "vline_vlocity_middle", "melbourne_hcmt_9101_trailer", "melbourne_hcmt_9001_cab_1_copy",
				"mtr_custom_train_melbourne_comeng_carriage_trailer", "mtr_custom_train_vline_sprinter_red_cab_3", "m_train_cab_1"}) {
			assertNull(DriverSeat.forCar(id));
		}
	}

	@Test
	void drivingEyesStartOverTheCushionAndStayInsideTheGlazingAtFullLean() {
		final double[] cushion = {10.387, 10.454, 11.149, 11.372, 10.277, 10.195};
		final double[] furthestEye = {11.322, 11.629, 12.364, 12.112, 10.677, 11.215};
		for (int i = 0; i < CABS.length; i++) for (String id : CABS[i]) {
			final DriverSeat seat = DriverSeat.forCar(id);
			assertEquals(cushion[i], seat.z * seat.facing, 1E-6, id);
			final double lean = seat.cameraShift(0, 0, seat.yaw(0), -60);
			assertEquals(furthestEye[i], (seat.z + lean) * seat.facing, 1E-6, id);
		}
	}

	@Test
	void cushionAndBackrestCanBeClickedInAPitchedTurningCar() {
		for (String[] pair : CABS) for (String id : pair) {
			final DriverSeat seat = DriverSeat.forCar(id);
			for (double yaw : new double[]{0, -0.7, Math.PI / 2, Math.PI}) for (double pitch : new double[]{-0.09, 0, 0.12}) {
				final double playerX = seat.x + 0.65;
				final double playerZ = seat.z - 0.4 * seat.facing;
				final Vector eye = new Vector(0, 1.62, 0).rotateX(-pitch).add(playerX, 0, playerZ);
				for (Vector target : new Vector[]{new Vector(seat.x, 0.5, seat.z), new Vector(seat.x, 1.1, seat.z - 0.25 * seat.facing)}) {
					final Vector look = target.add(-eye.x, -eye.y, -eye.z).normalize().rotateX(pitch).rotateY(yaw);
					assertTrue(seat.hit(playerX, playerZ, 1.62, look, yaw, pitch), id);
					assertFalse(seat.hit(playerX, playerZ, 1.62, look.multiply(-1, -1, -1), yaw, pitch));
				}
			}
		}
	}

	@Test
	void deskSaloonAndAdjacentChairDoNotInterceptUse() {
		final DriverSeat seat = DriverSeat.forCar(CABS[3][0]);
		final Vector down = new Vector(0, -1, 0);
		assertTrue(seat.hit(0, seat.z, 1.62, down, 0, 0));
		assertFalse(seat.hit(0.831, seat.z, 1.62, down, 0, 0));
		assertFalse(seat.hit(0, seat.z, 1.62, new Vector(0, -1, -2).normalize(), 0, 0));
		assertFalse(seat.hit(0, seat.z + 1, 1.62, new Vector(0, -1.12, -1).normalize(), 0, 0));
		assertFalse(seat.hit(3, seat.z, 1.62, new Vector(-3, -1.12, 0).normalize(), 0, 0));
	}

	@Test
	void firstPersonLeanIsSmoothAndOnlyTowardTheWindscreen() {
		for (String[] pair : CABS) for (String id : pair) {
			final DriverSeat seat = DriverSeat.forCar(id);
			final double yaw = Math.PI / 3;
			final float ahead = seat.yaw(yaw);
			assertEquals(0, seat.cameraShift(yaw, 0, ahead, 0), 1E-6);
			assertEquals(0, seat.cameraShift(yaw, 0, ahead, 35), 1E-6);
			assertEquals(0, seat.cameraShift(yaw, 0, ahead + 90, -45), 1E-6);
			assertEquals(0, seat.cameraShift(yaw, 0, ahead - 180, -45), 1E-6);
			assertEquals(0, seat.cameraShift(yaw, Math.toRadians(10) * seat.facing, ahead, -10), 1E-6);
			final double max = seat.cameraShift(yaw, 0, ahead, -60) * seat.facing;
			final double mid = seat.cameraShift(yaw, 0, ahead, -20) * seat.facing;
			assertTrue(mid > 0 && mid < max);
			assertEquals(max, seat.cameraShift(yaw, 0, ahead + 360, -40) * seat.facing, 1E-6);
		}
	}
}
