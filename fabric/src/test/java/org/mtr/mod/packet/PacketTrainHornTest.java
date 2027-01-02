package org.mtr.mod.packet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.operation.UpdateVehicleRidingEntities;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mixin.signal.VehicleSchemaAccessor;
import org.mtr.mod.client.DriverSeat;
import org.mtr.mod.data.HornCab;
import org.mtr.mod.data.HornCommand;
import org.mtr.mod.data.SignalNetwork;

import java.nio.file.Path;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class PacketTrainHornTest {
	private static final String FRONT = "mtr_custom_train_melbourne_comeng_front_cab_1";
	private static final String BACK = "mtr_custom_train_melbourne_comeng_back_cab_2";
	private static final UUID DRIVER = UUID.randomUUID();

	@Test
	void lowHornCarriesOneThirdAsFarForAtoAndManualBlasts() {
		for (long id : new long[]{0, 1, -1}) {
			final HornCommand low = new HornCommand(id, 0, false, HornCommand.PRESS);
			final HornCommand high = new HornCommand(id, 0, true, HornCommand.PRESS);
			for (int action : new int[]{HornCommand.PRESS, HornCommand.HOLD, HornCommand.RELEASE}) {
				assertEquals(256, low.withAction(action).audibleDistance());
				assertEquals(768, high.withAction(action).audibleDistance());
			}
		}
	}

	@Test
	void onlyMatchingManualCommandsCanChangeASoundingHorn() {
		final PacketTrainHorn.ManualInput input = new PacketTrainHorn.ManualInput();
		final HornCommand press = new HornCommand(12345, 1, true, HornCommand.PRESS);
		final HornCommand hold = press.withAction(HornCommand.HOLD), end = press.withAction(HornCommand.RELEASE);
		assertFalse(input.accept(new PacketTrainHorn(1, 2, hold), 3));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, 1, true), 3));
		assertTrue(input.accept(new PacketTrainHorn(1, 2, press), 5));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, press), 6));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, press.withAction(9)), 7));
		assertFalse(input.accept(new PacketTrainHorn(1, 3, hold), 8));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, new HornCommand(12345, 1, false, HornCommand.HOLD)), 8));
		assertTrue(input.accept(new PacketTrainHorn(1, 2, hold), 9));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, hold), 11));
		assertTrue(input.accept(new PacketTrainHorn(1, 2, hold), 19));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, new HornCommand(12346, 1, true, HornCommand.RELEASE)), 20));
		assertTrue(input.accept(new PacketTrainHorn(1, 2, end), 20));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, hold), 28));
		assertFalse(input.accept(new PacketTrainHorn(1, 2, end), 28));
	}

	private static VehicleRidingEntity rider(int car, double z, boolean gangway, boolean driver) {
		return new VehicleRidingEntity(DRIVER, car, 0, 0, z, gangway, driver, false, false, false, false, false);
	}

	@Test
	void twoDriversCannotReleaseEachOthersHornEvenWithTheSameLocalId() {
		final PacketTrainHorn.ManualInput first = new PacketTrainHorn.ManualInput(), second = new PacketTrainHorn.ManualInput();
		final HornCommand press = new HornCommand(12, 0, false, HornCommand.PRESS);
		final PacketTrainHorn packet = new PacketTrainHorn(1, 2, press);
		assertTrue(first.accept(packet, 5));
		assertTrue(second.accept(packet, 5));
		final HornCommand playing = first.relay(press);
		assertTrue(playing.id < 0);
		assertNotEquals(playing.id, second.relay(press).id);
		for (int action : new int[]{HornCommand.HOLD, HornCommand.RELEASE}) {
			final HornCommand key = press.withAction(action);
			assertTrue(first.accept(new PacketTrainHorn(1, 2, key), 20));
			assertTrue(playing.matches(first.relay(key)));
			assertFalse(playing.matches(second.relay(key)));
		}
		assertTrue(first.accept(packet, 25));
		assertNotEquals(playing.id, first.relay(press).id);
	}

	@Test
	void theDriverMustBeInTheRequestedCab() {
		final DriverSeat front = DriverSeat.forCar(FRONT), back = DriverSeat.forCar(BACK);
		assertNotNull(front);
		assertNotNull(back);
		final VehicleRidingEntity driver = rider(0, -11, false, true);
		assertTrue(PacketTrainHorn.driving(driver, DRIVER, 0, front));
		assertTrue(PacketTrainHorn.driving(rider(5, 11, false, true).setSeated(true), DRIVER, 5, back));
		assertFalse(PacketTrainHorn.driving(driver, DRIVER, 0, back));
		assertFalse(PacketTrainHorn.driving(driver, UUID.randomUUID(), 0, front));
		assertFalse(PacketTrainHorn.driving(driver, DRIVER, 1, front));
		assertFalse(PacketTrainHorn.driving(rider(0, -11, true, true), DRIVER, 0, front));
		assertFalse(PacketTrainHorn.driving(rider(0, -11, false, false), DRIVER, 0, front));
		assertFalse(PacketTrainHorn.driving(rider(0, 0, false, true), DRIVER, 0, front));
		assertTrue(PacketTrainHorn.driving(rider(0, 0, false, true), DRIVER, 0, null));
	}

	private static VehicleExtraData twoCars() {
		final Position a = new Position(0, 64, 0), b = new Position(300, 64, 0);
		final Rail rail = Rail.newPlatformRail(a, Angle.E, b, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
		final PathData path = new PathData(rail, 0, 0, 1, 0, 300, a, Angle.E, b, Angle.W);
		final ObjectArrayList<VehicleCar> cars = ObjectArrayList.of(new VehicleCar(FRONT, 26, 3, -8, 8, 0, 0),
				new VehicleCar(BACK, 26, 3, -8, 8, 0, 0));
		return VehicleExtraData.create(1, 2, 80, cars, new ObjectArrayList<>(), new ObjectArrayList<>(),
				new ObjectArrayList<>(), path, false, 0.000001, 0.000001, false, 0.03, 10000);
	}

	@Test
	@SuppressWarnings("unchecked")
	void aHornOnTheFirstDrivingTickSeesTheNewRider(@TempDir Path save) throws Exception {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		final SignalNetwork network = new SignalNetwork(simulator);
		final Siding siding = new Siding(new Position(0, 64, 0), new Position(80, 64, 0), 80, TransportMode.TRAIN, simulator);
		simulator.sidingIdMap.put(2L, siding);
		final Vehicle train = new Vehicle(twoCars(), null, TransportMode.TRAIN, simulator);
		final var vehicles = Siding.class.getDeclaredField("vehicles");
		vehicles.setAccessible(true);
		((Collection<Vehicle>) vehicles.get(siding)).add(train);
		final UpdateVehicleRidingEntities update = new UpdateVehicleRidingEntities(2, train.getId());
		update.add(rider(1, 11, false, true));
		final AtomicBoolean heard = new AtomicBoolean();
		network.updateBeforeHorn(update, () -> train.vehicleExtraData.iterateRidingEntities(entity ->
				heard.set(PacketTrainHorn.driving(entity, DRIVER, 1, DriverSeat.forCar(BACK)))));
		assertFalse(heard.get());
		simulator.tick();
		assertTrue(heard.get());
	}

	@Test
	void theSoundFollowsItsOwnCabAfterAReversal() {
		class MovingTrain extends Vehicle implements VehicleSchemaAccessor {
			MovingTrain(boolean reverse) {
				super(twoCars(), null, TransportMode.TRAIN, new ClientData());
				railProgress = 250;
				reversed = reverse;
				speed = 0.025;
			}

			@Override
			public double mtr$getRailProgress() {
				return railProgress;
			}

			@Override
			public double mtr$getSpeed() {
				return speed;
			}
		}
		for (boolean reverse : new boolean[]{false, true}) {
			final Vehicle train = new MovingTrain(reverse);
			final HornCab front = HornCab.capture(train, 0);
			final HornCab back = HornCab.capture(train, 1);
			assertEquals(FRONT, front.model);
			assertEquals(BACK, back.model);
			assertEquals(250.5 - 13 + 12.149, (reverse ? back : front).position.x, 1E-5);
			assertEquals(250.5 - 39 - 12.149, (reverse ? front : back).position.x, 1E-5);
			assertEquals(66, front.position.y, 1E-6);
			for (HornCab cab : new HornCab[]{front, back}) {
				assertEquals(cab.position.x, cab.at(-20).x, 1E-6);
				assertEquals(cab.position.x + 12.5, cab.at(500).x, 1E-6);
				assertEquals(cab.position.x + 40, cab.at(10000).x, 1E-6);
				for (boolean high : new boolean[]{false, true}) {
					final int range = new HornCommand(0, 0, high, HornCommand.PRESS).audibleDistance();
					assertTrue(cab.within(cab.position.x, 66, cab.position.z + range, range));
					assertFalse(cab.within(cab.position.x + range, 67, cab.position.z, range));
					assertEquals(high, cab.within(cab.position.x + 320, 66, cab.position.z, range));
				}
				assertFalse(cab.within(cab.position.x + 25, 66, cab.position.z, 24));
			}
		}
	}
}
