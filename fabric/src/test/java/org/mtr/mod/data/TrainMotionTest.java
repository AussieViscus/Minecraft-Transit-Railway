package org.mtr.mod.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mtr.core.operation.VehicleLiftResponse;
import org.mtr.core.operation.VehicleUpdate;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateVehiclesLifts;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TrainMotionTest {

	private static final double STOP = 400;
	private static final double EPSILON = 1E-9;

	@BeforeEach
	@AfterEach
	void reset() {
		MinecraftClientData.reset();
	}

	@Test
	void lateBrakingUpdateSettlesAtTheStopWithoutReversing() {
		for (final int frame : new int[]{4, 7, 16, 33, 50}) {
			reset();
			double previous = render(update(399.3, 0.0024, -1), 0);
			final VehicleExtension train = update(399, Math.sqrt(2 * 0.000004), -1);
			assertEquals(previous, render(train, 0), EPSILON);
			for (int elapsed = 0; elapsed < 2000 && train.isMoving(); elapsed += frame) {
				final double head = render(train, frame);
				assertTrue(head >= previous - EPSILON, "Backwards step at " + head);
				assertTrue(head <= STOP + EPSILON, "Past the stop at " + head);
				assertEquals(head, render(train, 0), EPSILON);
				previous = head;
			}
			assertEquals(STOP, train.getRailProgress(), EPSILON);
			assertEquals(STOP, previous, EPSILON);
		}
	}

	@Test
	void latePacketCannotPushAnAlreadyArrivedTrainThroughTheStop() {
		assertEquals(STOP, render(update(STOP, 0, 0), 0), EPSILON);
		final VehicleExtension train = update(399.98, 0.00045, -1);
		assertEquals(STOP, render(train, 16), EPSILON);
		assertTrue(train.getRailProgress() < STOP);
		assertEquals(STOP, render(update(STOP, 0, 0), 16), EPSILON);
	}

	@Test
	void stoppedUpdateClosesAForwardGapGraduallyBeforeDoorRelease() {
		double previous = render(update(399.8, 0.001, -1), 0);
		final VehicleExtension train = update(STOP, 0, 0);
		for (int elapsed = 0; elapsed < 1000; elapsed += 16) {
			final double head = render(train, 16);
			assertTrue(head >= previous && head <= STOP + EPSILON);
			assertTrue(head - previous <= Math.sqrt(2 * 0.000004 * Math.max(0, STOP - previous)) * 16 + EPSILON);
			previous = head;
		}
		assertEquals(STOP, previous, EPSILON);
	}

	@Test
	void smallCorrectionsAtCruiseSettleWithoutSpeedSpikes() {
		double previous = render(update(100, 0.02, 0.02), 0);
		for (final double correction : new double[]{0.1, -0.1, 0.02}) {
			final VehicleExtension train = update(previous + correction, 0.02, 0.02);
			for (int i = 0; i < 10; i++) {
				final double head = render(train, 10);
				assertEquals(0.2, head - previous, 0.005);
				previous = head;
			}
			assertTrue(Math.abs(train.getRailProgress() - previous) < Math.abs(correction));
		}
	}

	@Test
	void turnbackChangesTheLeadingEndWithoutMovingTheCar() {
		assertEquals(STOP, render(update(STOP, 0, 0), 0), EPSILON);
		// The opposite cab leads on the return rail. Progress advances by a car length.
		final VehicleExtension departing = update(420.000004, 0.000004, 0.02, true);
		assertEquals(STOP - 0.000004, render(departing, 0), EPSILON);
		assertTrue(render(departing, 16) < STOP);
	}

	@Test
	void returnToSidingKeepsTheCarInPlaceAcrossTheRouteReset() {
		double previous = render(update(759.3, 0.0024, -1, true), 0);
		final VehicleExtension train = update(759, Math.sqrt(2 * 0.000004), -1, true);
		for (int i = 0; i < 125 && train.isMoving(); i++) {
			final double head = render(train, 16);
			assertTrue(head <= previous + EPSILON && head >= 60 - EPSILON);
			previous = head;
		}
		assertEquals(760, train.getRailProgress(), EPSILON);
		assertEquals(60, previous, EPSILON);
		assertEquals(previous, render(train, 16), EPSILON);
		assertEquals(60, train.getRailProgress(), EPSILON);
	}

	private static VehicleExtension update(double progress, double speed, double target) {
		return update(progress, speed, target, false);
	}

	private static VehicleExtension update(double progress, double speed, double target, boolean reversed) {
		final MinecraftClientData client = MinecraftClientData.getInstance();
		final JsonObject snapshot = Utilities.parseJson("{\"vehicle\":{\"id\":1,\"transportMode\":\"TRAIN\"},\"data\":{" +
				"\"railLength\":100,\"totalVehicleLength\":20,\"totalDistance\":800,\"defaultPosition\":60,\"acceleration\":0.000004,\"deceleration\":0.000004," +
				"\"vehicleCars\":[{\"vehicleId\":\"test\",\"length\":20,\"width\":3,\"bogie1Position\":-6,\"bogie2Position\":6}]," +
				"\"path\":[{\"startPosition\":{\"x\":0},\"endPosition\":{\"x\":400},\"startAngle\":\"E\",\"endAngle\":\"W\",\"endDistance\":400,\"speedLimit\":100}," +
				"{\"startPosition\":{\"x\":400},\"endPosition\":{\"x\":0},\"startAngle\":\"W\",\"endAngle\":\"E\",\"startDistance\":400,\"endDistance\":800,\"speedLimit\":100}]}}");
		snapshot.getAsJsonObject("vehicle").addProperty("reversed", reversed);
		snapshot.getAsJsonObject("vehicle").addProperty("railProgress", progress);
		snapshot.getAsJsonObject("vehicle").addProperty("speed", speed);
		snapshot.getAsJsonObject("data").addProperty("speedTarget", target);
		snapshot.getAsJsonObject("data").addProperty("stoppingPoint", reversed ? 760 : STOP);
		final VehicleLiftResponse packet = new VehicleLiftResponse(UUID.randomUUID(), client);
		packet.addVehicleToUpdate(new VehicleUpdate(new JsonReader(snapshot)));
		new PacketUpdateVehiclesLifts(packet).runClient();
		return client.vehicles.iterator().next();
	}

	private static double render(VehicleExtension train, long millis) {
		if (millis > 0) train.simulate(millis, null, null);
		final double progress = train.getRailProgress();
		final ObjectObjectImmutablePair<Vector, Vector> bogie = train.getSmoothedVehicleCarsAndPositions(millis).get(0).right().get(0);
		assertEquals(progress, train.getRailProgress());
		// Follow the same cab on both legs. Its bogie is four blocks west of the cab end.
		return (bogie.left().x + bogie.right().x) / 2 + 4 - 0.5;
	}
}
