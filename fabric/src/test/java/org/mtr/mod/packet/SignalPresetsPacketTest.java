package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPresets;

import java.util.Collections;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SignalPresetsPacketTest {

	@Test
	void requestsAndPlayerSnapshotsRoundTripWithoutPrivateFaceData() {
		for (SignalAppearance.Layout layout : SignalAppearance.Layout.values()) {
			final SignalLampPreset preset = SignalLampPreset.capture(layout.defaults);
			final SignalPresets.Library library = new SignalPresets.Library(layout, 77, "A", Collections.singletonMap("A", preset));
			for (SignalPresets.Operation action : SignalPresets.Operation.values()) {
				for (boolean back : new boolean[]{true, false}) {
					roundTrip(new PacketSignalPresets(333, "minecraft/overworld", library, action, "A", "North loop", preset,
							new BlockPos(-4, 65, 2), back, 998), PacketSignalPresets::new);
				}
			}
			roundTrip(new PacketSignalPresetsResponse(333, true, library), PacketSignalPresetsResponse::new);
			roundTrip(new PacketSignalPresetsResponse(334, false, library), PacketSignalPresetsResponse::new);
		}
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
