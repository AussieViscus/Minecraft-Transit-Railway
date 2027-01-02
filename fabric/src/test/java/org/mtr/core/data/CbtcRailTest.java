package org.mtr.core.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.sound.HcmtSpeedHold;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CbtcRailTest {
	private static final Position A = new Position(0, 64, 0), B = A.offset(100, 0, 0);
	private static final double SPEED = 80 / 3600D;

	@Test
	void brushIsBidirectionalAndPersistsAcrossEditsAndReload(@TempDir Path save) {
		final Simulator sim = new Simulator("test", new String[]{"test"}, save, false);
		final Rail rail = Rail.newPlatformRail(B, Angle.W, A, Angle.E, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
		final JsonObject original = Utilities.getJsonObjectFromData(rail);
		assertFalse(original.has("cbtcEnabled"));
		final Rail stale = new Rail(new JsonReader(original));
		assertFalse(stale.isCbtcEnabled());
		sim.rails.add(rail);
		sim.sync();
		final UpdateDataRequest brush = new UpdateDataRequest(sim).setCbtcEnabled(rail.getHexId(), true);
		final UpdateDataRequest decoded = new UpdateDataRequest(new JsonReader(Utilities.getJsonObjectFromData(brush)), sim);
		final ClientData client = new ClientData();
		new UpdateDataResponse(new JsonReader(Utilities.getJsonObjectFromData(decoded.update())), client).write();
		assertTrue(client.railIdMap.get(rail.getHexId()).isCbtcEnabled());
		assertTrue(Rail.copy(rail, ObjectArrayList.of("bridge")).isCbtcEnabled());
		assertTrue(Rail.copy(rail, Rail.Shape.TWO_RADII, 12).isCbtcEnabled());
		new UpdateDataRequest(sim).addRail(stale).update();
		assertTrue(sim.positionsToRail.get(A).get(B).isCbtcEnabled());
		assertTrue(sim.positionsToRail.get(B).get(A).isCbtcEnabled());
		sim.stop();
		final Simulator reload = new Simulator("test", new String[]{"test"}, save, false);
		final Rail restored = reload.railIdMap.get(rail.getHexId());
		assertTrue(restored.isCbtcEnabled());
		new UpdateDataRequest(reload).setCbtcEnabled(rail.getHexId(), false).update();
		assertEquals(original, Utilities.getJsonObjectFromData(restored));
		reload.stop();
		final Rail boat = Rail.newPlatformRail(B, Angle.W, A, Angle.E, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.BOAT);
		boat.setCbtcEnabled(true);
		assertFalse(boat.isCbtcEnabled());
	}

	@Test
	void clientPathSliceGatesCruiseAtTheFrontEvenWithoutLoadedTrack() {
		final ClientData network = new ClientData();
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i < 4; i++) {
			final Position start = A.offset(100 * i, 0, 0), end = B.offset(100 * i, 0, 0);
			final Rail rail = Rail.newRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
					80, 80, false, false, true, false, true, TransportMode.TRAIN);
			network.rails.add(rail);
			path.add(new PathData(rail, 0, 0, 0, 100 * i, 100 * i + 100, start, Angle.E, end, Angle.W));
		}
		network.sync();
		final SignalModification paint = new SignalModification(A.offset(200, 0, 0), B.offset(200, 0, 0), false);
		paint.putColorToAdd(123);
		path.get(2).getRail().applyModification(paint);
		path.get(2).getRail().setCbtcEnabled(true);
		assertTrue(ApproachSpeeds.refresh(network, path));
		assertFalse(ApproachSpeeds.refresh(network, path));
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 30, ObjectArrayList.of(new VehicleCar("melbourne_hcmt_9001_cab_1", 24, 3, -7, 7, 0, 0)),
				ObjectArrayList.of(path.get(0)), ObjectArrayList.of(path.get(1), path.get(2)), ObjectArrayList.of(path.get(3)), path.get(0), false, 0.000004, 0.000004, true, SPEED, 1000);
		data.setStoppingPoint(350);
		data.setPowerLevel(0);
		data.setSpeedTarget(SPEED);
		data.setCbtcEnabled(true);
		data.setCbtcActive(true);
		final VehicleExtraData client = new VehicleExtraData(new JsonReader(Utilities.getJsonObjectFromData(data.copy(1))));
		PathData.writePathCache(client.immutablePath, new ClientData(), TransportMode.TRAIN);
		final HcmtSpeedHold sound = new HcmtSpeedHold();
		for (int i = 0; i < 65; i++) sound.update(50, client, true, 199.99, SPEED, SPEED);
		assertEquals(0, sound.amount());
		for (int i = 0; i < 60; i++) sound.update(50, client, true, 200, SPEED, SPEED);
		assertEquals(1, sound.amount());
		sound.update(50, client, true, 300, SPEED, SPEED);
		assertEquals(0, sound.amount());
		client.setIsCurrentlyManual(true);
		for (int i = 0; i < 60; i++) sound.update(50, client, true, 250, SPEED, SPEED);
		assertEquals(0, sound.amount());
		path.get(2).getRail().setCbtcEnabled(false);
		assertTrue(ApproachSpeeds.refresh(network, path));
		assertFalse(data.immutablePath.get(2).isCbtcEnabled());
	}

	@Test
	void seatingIsSeparateFromDrivingAndRoundTripsWithRider() {
		final VehicleRidingEntity entity = new VehicleRidingEntity(UUID.randomUUID(), 2, 0, 1, -10, false, false, false, false, false, false, false);
		assertFalse(Utilities.getJsonObjectFromData(entity).has("seated"));
		entity.setSeated(true);
		final VehicleRidingEntity decoded = new VehicleRidingEntity(new JsonReader(Utilities.getJsonObjectFromData(entity)));
		assertTrue(decoded.isSeated());
		assertFalse(decoded.isDriver());
		assertEquals(2, decoded.getRidingCar());
		assertFalse(new VehicleRidingEntity(entity.uuid, 2, 0, 0, 0, true, false, false, false, false, false, false).setSeated(true).isSeated());
		assertFalse(new VehicleRidingEntity(entity.uuid, -1, 0, 0, 0, false, false, false, false, false, false, false).setSeated(true).isSeated());
	}

	@Test
	void repeatingServiceSkipsThePlaceholderAtTheEnd() {
		final ObjectArrayList<PathData> path = new ObjectArrayList<>();
		for (int i = 0; i < 3; i++) {
			final Position start = A.offset(100 * i, 0, 0), end = B.offset(100 * i, 0, 0);
			final Rail rail = Rail.newRail(start, Angle.E, end, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(),
					80, 80, false, false, true, false, true, TransportMode.TRAIN);
			path.add(new PathData(rail, 0, 0, 0, 100 * i, 100 * i + 100, start, Angle.E, end, Angle.W));
		}
		final VehicleExtraData data = VehicleExtraData.create(1, 2, 30, ObjectArrayList.of(new VehicleCar("melbourne_hcmt_9001_cab_1", 24, 3, -7, 7, 0, 0)),
				ObjectArrayList.of(path.get(0)), ObjectArrayList.of(path.get(1), path.get(2)), new ObjectArrayList<>(), path.get(0),
				true, 0.000004, 0.000004, true, SPEED, 1000);
		assertEquals(4, data.immutablePath.size());
		assertEquals(2, data.nextPathIndex(1));
		assertEquals(1, data.nextPathIndex(2));
	}
}
