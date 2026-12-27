package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.core.data.*;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.*;

import java.nio.file.Path;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PacketApproachSpeedTest {

	private static final Position A = new Position(-80, 0, 0), B = new Position(-40, 0, 0), C = new Position(0, 0, 0);
	private static final Position D = new Position(40, 0, 0), F = new Position(40, 0, 8);
	private static final BlockPos NODE = Init.positionToBlockPos(B);
	private static final ApproachSpeeds COPIED = new ApproachSpeeds(B, C, Collections.emptyMap());
	private Rail rail;
	private SignalPaths paths;
	private SignalPathNames names;

	@BeforeEach
	void setUp(@TempDir Path save) {
		final Simulator simulator = new Simulator("test", new String[]{"test"}, save, false);
		rail = track(A, B, 100);
		simulator.rails.addAll(ObjectArrayList.of(rail, track(B, C, 100), track(C, D, 100), track(C, F, 40)));
		simulator.sync();
		final SignalNetwork network = new SignalNetwork(simulator);
		assertSame(rail, network.approachRail(A, B));
		assertNull(network.approachRail(B, A));
		assertNull(network.approachRail(A, C));
		paths = network.getSignalPaths(null, 0, new IntAVLTreeSet(), C, B, false, Collections.emptyMap());
		assertEquals(2, paths.colors.size());
		names = roundTrip(out -> {
			out.writeBoolean(true);
			out.writeLong(Init.positionToBlockPos(C).asLong());
			out.writeString("Junction");
			out.writeString("");
			out.writeInt(1);
			out.writeLong(Init.positionToBlockPos(F).asLong());
			out.writeString("Loop");
		}, SignalPathNames::read);
	}

	@Test
	void editsSurviveTheWireAndCannotOverwriteANewerSpeed() {
		final PacketApproachSpeed read = PacketApproachSpeed.read("test", NODE, A);
		assertEquals(read.requestId, roundTrip(read::write, PacketApproachSpeed::new).requestId);
		final PacketApproachSpeed first = edit(COPIED, F, 60);
		assertTrue(first.apply(rail, 100, COPIED, paths));
		final ApproachSpeeds saved = rail.getApproachSpeeds(A);
		assertEquals(Collections.singletonMap(F, 60), saved.limits);
		assertFalse(first.apply(rail, 100, saved, paths));
		assertTrue(edit(saved, D, 90).apply(rail, 100, saved, paths));
		assertTrue(edit(saved, F, 55).apply(rail, 100, rail.getApproachSpeeds(A), paths));
		assertFalse(edit(saved, F, 0).apply(rail, 100, rail.getApproachSpeeds(A), paths));
		final ApproachSpeeds updated = rail.getApproachSpeeds(A);
		assertEquals(90, updated.limits.get(D).intValue());
		assertEquals(55, updated.limits.get(F).intValue());
		assertNull(rail.getApproachSpeeds(B));
		assertEquals(100, rail.getSpeedLimitKilometersPerHour(false));
	}

	@Test
	void changedSourceInvalidDirectionAndUnusableSpeedsAreRejected() {
		final PacketApproachSpeed request = edit(COPIED, F, 60);
		assertFalse(request.apply(rail, 100, null, paths));
		assertFalse(request.apply(rail, 100, new ApproachSpeeds(A, C, Collections.emptyMap()), paths));
		assertFalse(request.apply(rail, 100, new ApproachSpeeds(B, D, Collections.emptyMap()), paths));
		assertFalse(request.apply(rail, 80, COPIED, paths));
		assertFalse(request.apply(rail, 100, COPIED, SignalPaths.MISSING));
		assertFalse(edit(COPIED, B, 60).apply(rail, 100, COPIED, paths));
		for (final int invalid : new int[]{-1, 0, 101, Integer.MAX_VALUE}) {
			assertFalse(edit(COPIED, F, invalid).apply(rail, 100, COPIED, paths));
		}
		assertNull(rail.getApproachSpeeds(A));
	}

	@Test
	void mediumSpeedCanBeEnabledEditedAndDisabledWithoutAJunction() {
		final PacketApproachSpeed first = medium(0, 40);
		assertTrue(first.apply(rail, 100, null, SignalPaths.MISSING));
		assertEquals(40, rail.getMediumSpeed(A));
		assertEquals(0, rail.getMediumSpeed(B));
		assertNull(rail.getApproachSpeeds(A));
		assertTrue(medium(40, 55).apply(rail, 100, null, SignalPaths.MISSING));
		assertFalse(first.apply(rail, 100, null, SignalPaths.MISSING));
		assertFalse(medium(40, 0).apply(rail, 100, null, SignalPaths.MISSING));
		assertEquals(55, rail.getMediumSpeed(A));
		assertTrue(medium(55, 0).apply(rail, 100, null, SignalPaths.MISSING));
		assertEquals(0, rail.getMediumSpeed(A));
		assertEquals(100, rail.getSpeedLimitKilometersPerHour(false));
	}

	@Test
	void mediumSpeedAndExitSpeedsAreIndependentAndRespectTheRailLimit() {
		assertFalse(medium(0, 40).apply(rail, 80, null, paths));
		for (final int invalid : new int[]{-1, 0, 101, Integer.MAX_VALUE}) {
			assertFalse(medium(0, invalid).apply(rail, 100, null, paths));
		}
		assertTrue(medium(0, 100).apply(rail, 100, null, paths));
		assertTrue(edit(COPIED, F, 60).apply(rail, 100, COPIED, paths));
		assertEquals(100, rail.getMediumSpeed(A));
		final ApproachSpeeds saved = rail.getApproachSpeeds(A);
		assertTrue(medium(100, 40).apply(rail, 100, saved, paths));
		assertSame(saved, rail.getApproachSpeeds(A));
		assertTrue(edit(saved, F, 0).apply(rail, 100, saved, paths));
		assertNull(rail.getApproachSpeeds(A));
		assertEquals(40, rail.getMediumSpeed(A));
	}

	private PacketApproachSpeed medium(int expected, int speed) {
		final ApproachSpeedOptions options = new ApproachSpeedOptions(100, expected, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap());
		final PacketApproachSpeed.Response response = new PacketApproachSpeed.Response(42, options, false);
		final ApproachSpeedOptions received = roundTrip(response::write, PacketApproachSpeed.Response::new).options;
		assertEquals(expected, received.mediumSpeed);
		assertNull(received.approach);
		final PacketApproachSpeed request = PacketApproachSpeed.setMedium("test", NODE, A, received, speed);
		return roundTrip(request::write, PacketApproachSpeed::new);
	}

	@Test
	void retiredExitCanBeReadAndResetEvenAfterTheJunctionWasRemoved() {
		final ApproachSpeeds saved = new ApproachSpeeds(B, C, Collections.singletonMap(F, 60));
		rail.setApproachSpeeds(A, saved);
		final ApproachSpeedOptions options = new ApproachSpeedOptions(100, 40, B, names, SignalPaths.MISSING, saved.limits);
		final PacketApproachSpeed.Response response = new PacketApproachSpeed.Response(42, options, false);
		final ApproachSpeedOptions received = roundTrip(response::write, PacketApproachSpeed.Response::new).options;
		assertEquals("Loop", received.names.exits.get(F));
		assertEquals(saved.limits, received.limits);
		assertEquals(40, received.mediumSpeed);
		assertTrue(received.paths.missing);
		assertFalse(PacketApproachSpeed.set("test", NODE, A, received, F, 55).apply(rail, 100, saved, received.paths));
		assertTrue(PacketApproachSpeed.set("test", NODE, A, received, F, 0).apply(rail, 100, saved, received.paths));
		assertNull(rail.getApproachSpeeds(A));
	}

	private PacketApproachSpeed edit(ApproachSpeeds source, Position exit, int speed) {
		final ApproachSpeedOptions options = new ApproachSpeedOptions(100, B, names, paths, source.limits);
		final PacketApproachSpeed packet = PacketApproachSpeed.set("test", NODE, A, options, exit, speed);
		return roundTrip(packet::write, PacketApproachSpeed::new);
	}

	private static Rail track(Position from, Position to, int speed) {
		return Rail.newRail(from, Angle.E, to, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), speed, 0, false, false, true, false, true, TransportMode.TRAIN);
	}

	private static <T> T roundTrip(Consumer<PacketBufferSender> write, Function<PacketBufferReceiver, T> read) {
		final ByteBuf bytes = Unpooled.buffer();
		try {
			final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
			final AtomicReference<T> result = new AtomicReference<>();
			write.accept(sender);
			sender.send(buffer -> PacketBufferReceiver.receive(buffer, in -> result.set(read.apply(in)), Runnable::run), Runnable::run);
			return result.get();
		} finally {
			bytes.release();
		}
	}
}
