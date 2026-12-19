package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import java.util.Collections;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SignalPathsPacketTest {

	private static final BlockPos POST = new BlockPos(-11, 65, 0);
	private static final BlockPos FORK = new BlockPos(0, 64, 60);
	private static final BlockPos INCOMING = new BlockPos(-1, 64, 58);
	private static final Position EXIT = new Position(7, 67, -83);
	private static final int RED = SignalProfiles.DYE_COLORS[14];
	private static final int PINK = SignalProfiles.DYE_COLORS[6];
	private static final int BLUE = SignalProfiles.DYE_COLORS[11];
	private static final int MASK = SignalPaths.bit(PINK) | SignalPaths.bit(RED);
	private static final SignalRouteSource REMOTE = new SignalRouteSource(FORK, INCOMING, false, Collections.emptyMap());
	private static final SignalPaths PATHS = new SignalPaths(Collections.singletonMap(EXIT, MASK), Collections.singletonMap(EXIT, RED),
			SignalPaths.bit(PINK), SignalPaths.bit(RED), false);

	@Test
	void localAndRemoteChoiceValidationRejectsRepaintsAndStaleSources() {
		final IntAVLTreeSet filter = new IntAVLTreeSet(new int[]{BLUE});
		final PacketSignalPaths remote = PacketSignalPaths.choose(POST, true, 7, REMOTE, EXIT, MASK, RED, 42, FORK);
		assertTrue(remote.canApply(REMOTE, PATHS, filter), "The local rail filter must never hide a remote exit");
		assertFalse(remote.canApply(SignalRouteSource.LOCAL, PATHS, filter));
		assertFalse(remote.canApply(REMOTE.withMode(true), PATHS, filter));
		assertFalse(remote.canApply(REMOTE.withChoice(EXIT, PINK), PATHS, filter), "Another builder selected a different connector");
		assertTrue(PacketSignalPaths.choose(POST, true, 7, REMOTE.withChoice(EXIT, PINK), EXIT, MASK, RED, 42, FORK)
				.canApply(REMOTE.withChoice(EXIT, PINK), PATHS, filter));
		assertFalse(remote.canApply(REMOTE, SignalPaths.MISSING, filter));
		assertFalse(PacketSignalPaths.choose(POST, true, 7, new SignalRouteSource(FORK, null, false, Collections.emptyMap()), EXIT, MASK, RED, 42, FORK).canApply(REMOTE, PATHS, filter));
		assertFalse(PacketSignalPaths.choose(POST, true, 7, REMOTE, EXIT, MASK, BLUE, 42, FORK).canApply(REMOTE, PATHS, filter));
		assertFalse(PacketSignalPaths.choose(POST, true, 7, REMOTE, EXIT, SignalPaths.bit(RED), RED, 42, FORK).canApply(REMOTE, PATHS, filter));
		final PacketSignalPaths local = PacketSignalPaths.choose(POST, false, 8, SignalRouteSource.LOCAL, EXIT, MASK, RED, 42, FORK);
		filter.add(PINK);
		assertFalse(local.canApply(SignalRouteSource.LOCAL, PATHS, filter));
		filter.add(RED);
		assertTrue(local.canApply(SignalRouteSource.LOCAL, PATHS, filter));
		assertTrue(PacketSignalPaths.choose(POST, true, 7, REMOTE, EXIT, MASK, SignalProfiles.DEFAULT_ROUTE, 42, FORK).canApply(REMOTE, PATHS, filter));
	}

	@Test
	void wireFormatCarriesFaceApproachModeAndLiveColors() {
		for (boolean back : new boolean[]{true, false}) {
			roundTrip(new PacketLinkSignalJunction(POST, back, FORK, INCOMING, false, false, 42, REMOTE), PacketLinkSignalJunction::new);
			roundTrip(new PacketLinkSignalJunction(POST, back, null, null, false, false, 42, REMOTE), PacketLinkSignalJunction::new);
			roundTrip(new PacketLinkSignalJunction(POST, back, FORK, INCOMING, true, true, 42, REMOTE), PacketLinkSignalJunction::new);
			roundTrip(new PacketLinkSignalJunction(POST, back, FORK, INCOMING, true, false, 42, REMOTE), PacketLinkSignalJunction::new);
			roundTrip(PacketSignalPaths.read(POST, back, 98), PacketSignalPaths::new);
			roundTrip(PacketSignalPaths.choose(POST, back, 99, REMOTE, EXIT, MASK, PINK, 42, FORK), PacketSignalPaths::new);
			roundTrip(PacketSignalPaths.choose(POST, back, 100, SignalRouteSource.LOCAL, EXIT, MASK, SignalProfiles.DEFAULT_ROUTE, 42, FORK), PacketSignalPaths::new);
		}
		roundTrip(new PacketSignalPathsResponse(101, PATHS, REMOTE.withChoice(EXIT, RED)), PacketSignalPathsResponse::new);
		roundTrip(new PacketSignalPathsResponse(102, SignalPaths.MISSING, REMOTE.withMode(true)), PacketSignalPathsResponse::new);
		roundTrip(new PacketSignalPathsResponse(103, PATHS, SignalRouteSource.LOCAL), PacketSignalPathsResponse::new);
	}

	@Test
	void diagnosticsRejectRepliesForOldScreensFacesSignalsAndLinks() {
		final String dimension = "minecraft/overworld";
		final PacketSignalDiagnostics request = new PacketSignalDiagnostics(POST, true, dimension, 42, 123);
		assertTrue(request.matches(POST, true, dimension, 42, 123));
		assertFalse(request.matches(POST, true, dimension, 42, 124));
		assertFalse(request.matches(POST, true, dimension, 42, 0));
		assertFalse(request.matches(POST, false, dimension, 42, 123));
		assertFalse(request.matches(POST, true, dimension, 43, 123));
		assertFalse(request.matches(FORK, true, dimension, 42, 123));
		assertFalse(request.matches(POST, true, "minecraft/the_end", 42, 123));
		final IntAVLTreeSet blue = new IntAVLTreeSet(new int[]{BLUE});
		final PacketSignalDiagnostics.Response reply = new PacketSignalDiagnostics.Response(request, POST, REMOTE,
				SignalPaths.bit(BLUE), 3, 0, PINK, new SignalNetwork.Trace(), "Junction", "", "Main line");
		assertTrue(reply.current(REMOTE, blue, true));
		assertFalse(reply.current(REMOTE.withMode(true), blue, true));
		assertFalse(reply.current(new SignalRouteSource(FORK, null, false, Collections.emptyMap()), blue, true));
		assertFalse(reply.current(SignalRouteSource.LOCAL, blue, true));
		assertFalse(reply.current(REMOTE, blue, false));
		assertFalse(reply.current(REMOTE, new IntAVLTreeSet(), true));
		roundTrip(request, PacketSignalDiagnostics::new);
		roundTrip(reply, PacketSignalDiagnostics.Response::new);
		roundTrip(new PacketSignalDiagnostics.Response(request, null, SignalRouteSource.LOCAL, 0, 0, -1,
				SignalProfiles.DEFAULT_ROUTE, new SignalNetwork.Trace(), "", "", ""), PacketSignalDiagnostics.Response::new);
	}

	private static ByteBuf encode(PacketHandler packet) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		packet.write(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run);
		return bytes;
	}

	private static void roundTrip(PacketHandler packet, Function<PacketBufferReceiver, PacketHandler> decode) {
		final ByteBuf bytes = encode(packet);
		try {
			PacketBufferReceiver.receive(bytes, buffer -> {
				final ByteBuf restored = encode(decode.apply(buffer));
				try {
					assertEquals(bytes, restored);
				} finally {
					restored.release();
				}
			}, Runnable::run);
		} finally {
			bytes.release();
		}
	}
}
