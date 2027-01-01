package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalNodeConnection;

import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalPaths;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PacketSignalJunctionTest {

	private static final String DIMENSION = "minecraft:overworld";
	private static final BlockPos JUNCTION = new BlockPos(-12, 70, 34);

	@Test
	void physicalNodeSelectionDoesNotRequireAnApproachOrRenameFields() {
		assertRequest(PacketSignalJunction.selectNode(DIMENSION, JUNCTION), 5, buffer -> {});
	}

	@Test
	void connectingChecksTheBrushPostFaceStateAndRangeButClearingNeedsNoSelection() {
		final BlockPos signal = new BlockPos(12, 20, 16);
		final BlockPos node = BlockPos.fromLong(0);
		final CompoundTag brush = new CompoundTag();
		SignalNodeConnection.select(brush, DIMENSION, node);
		for (boolean back : new boolean[]{false, true}) {
			final PacketSetSignalNode connect = new PacketSetSignalNode(signal, back, DIMENSION, 42, null, node);
			final PacketSetSignalNode clear = new PacketSetSignalNode(signal, back, DIMENSION, 42, node, null);
			for (PacketSetSignalNode edit : new PacketSetSignalNode[]{connect, clear}) {
				assertRoundTrip(edit, PacketSetSignalNode::new, buffer -> {
					buffer.writeLong(signal.asLong());
					buffer.writeBoolean(back);
					buffer.writeString(DIMENSION);
					buffer.writeLong(42);
					buffer.writeBoolean(edit == clear);
					if (edit == clear) buffer.writeLong(0);
					buffer.writeBoolean(edit == connect);
					if (edit == connect) buffer.writeLong(0);
				});
			}
			assertTrue(connect.matches(DIMENSION, 42, null, brush));
			assertFalse(connect.matches(DIMENSION, 43, null, brush));
			assertFalse(connect.matches("other", 42, null, brush));
			assertFalse(connect.matches(DIMENSION, 42, null, null));
			assertFalse(connect.matches(DIMENSION, 42, node.up(), brush));
			assertTrue(clear.matches(DIMENSION, 42, node, null));
			assertFalse(clear.matches(DIMENSION, 42, node.up(), null));
			assertFalse(new PacketSetSignalNode(signal.up(), back, DIMENSION, 42, null, node).matches(DIMENSION, 42, null, brush));
			assertFalse(new PacketSetSignalNode(JUNCTION, back, DIMENSION, 42, null, node).matches(DIMENSION, 42, null, brush));
			assertFalse(new PacketSetSignalNode(signal, back, DIMENSION, 42, null, node.up()).matches(DIMENSION, 42, null, brush));
		}
	}

	@Test
	void copyIncludesTheIncomingEndpointEvenAtTheOrigin() {
		final PacketSignalJunction first = PacketSignalJunction.copy(DIMENSION, JUNCTION, new Position(-38, -12, 34));
		final PacketSignalJunction second = PacketSignalJunction.copy(DIMENSION, JUNCTION, new Position(0, 0, 0));
		assertNotEquals(first.requestId, second.requestId);
		assertRequest(first, 2, buffer -> buffer.writeLong(BlockPos.asLong(-38, -12, 34)));
		assertRequest(second, 2, buffer -> buffer.writeLong(0));
	}

	@Test
	void readingLabelsNeedsNoEndpointAndEditingSendsOnlyTheExitAndBothDyes() {
		final PacketSignalJunction read = PacketSignalJunction.read(DIMENSION, JUNCTION);
		assertRequest(read, 0, buffer -> {});
		final int red = SignalProfiles.DYE_COLORS[14];
		final Position exit = new Position(27, 70, -4);
		for (int color : new int[]{SignalProfiles.DYE_COLORS[11], SignalProfiles.DEFAULT_ROUTE}) {
			final PacketSignalJunction edit = PacketSignalJunction.set(DIMENSION, JUNCTION, exit, red, color);
			assertNotEquals(read.requestId, edit.requestId);
			assertRequest(edit, 1, buffer -> {
				buffer.writeLong(BlockPos.asLong(27, 70, -4));
				buffer.writeInt(red);
				buffer.writeInt(color);
			});
		}
	}

	@Test
	void renameTargetsOnlyTheDirectedEndpointAndChecksThePreviousName() {
		for (final Position exit : new Position[]{null, new Position(0, 0, 0)}) {
			assertRequest(PacketSignalJunction.rename(DIMENSION, JUNCTION, exit, "Main", ""), exit == null ? 3 : 4, buffer -> {
				if (exit != null) buffer.writeLong(0);
				buffer.writeString("Main");
				buffer.writeString("");
			});
		}
	}

	@Test
	void copyAcknowledgementIsIndependentOfManualLabels() {
		final long requestId = 0x100000001L;
		for (boolean copied : new boolean[]{false, true}) {
			final PacketSignalJunctionResponse response = new PacketSignalJunctionResponse(requestId, SignalPaths.MISSING, SignalPathNames.EMPTY, copied, !copied);
			assertRoundTrip(response, PacketSignalJunctionResponse::new, buffer -> {
				buffer.writeLong(requestId);
				buffer.writeBoolean(copied);
				buffer.writeBoolean(!copied);
				SignalPathNames.EMPTY.write(buffer);
				buffer.writeInt(0);
				buffer.writeInt(0);
			});
		}
	}

	private static void assertRequest(PacketSignalJunction request, int operation, Consumer<PacketBufferSender> payload) {
		assertRoundTrip(request, PacketSignalJunction::new, buffer -> {
			buffer.writeString(DIMENSION);
			buffer.writeLong(JUNCTION.asLong());
			buffer.writeLong(request.requestId);
			buffer.writeInt(operation);
			payload.accept(buffer);
		});
	}

	private static void assertRoundTrip(PacketHandler packet, Function<PacketBufferReceiver, PacketHandler> decode, Consumer<PacketBufferSender> expectedFields) {
		final ByteBuf expected = frame(expectedFields);
		final ByteBuf encoded = frame(packet::write);
		try {
			assertEquals(expected, encoded);
			PacketBufferReceiver.receive(encoded, receiver -> {
				final ByteBuf restored = frame(decode.apply(receiver)::write);
				try {
					assertEquals(expected, restored);
				} finally {
					restored.release();
				}
			}, Runnable::run);
		} finally {
			encoded.release();
			expected.release();
		}
	}

	private static ByteBuf frame(Consumer<PacketBufferSender> write) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		write.accept(sender);
		// Ignore the transport's random frame ID while preserving the request ID.
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run);
		return bytes;
	}
}
