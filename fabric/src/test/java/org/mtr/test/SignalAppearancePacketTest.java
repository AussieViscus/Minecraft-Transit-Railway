package org.mtr.test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalAppearance.Layout.FOUR;
import static org.mtr.mod.data.SignalAppearance.Layout.THREE;
import static org.mtr.mod.data.SignalAppearance.Layout.TWO;
import static org.mtr.mod.data.SignalAppearance.Layout.VR_CAUTION;

class SignalAppearancePacketTest {

	@Test
	void legacyTwoLampPacketsAndBrushCopiesRemainByteCompatible() {
		final BlockPos pos = new BlockPos(-50, 70, 30);
		final int[] custom = TWO.defaults.toArray();
		custom[0] = SignalAppearance.UNLIT;
		custom[1] = 0x123456;
		for (boolean copy : new boolean[]{false, true}) {
			for (SignalAppearance palette : new SignalAppearance[]{TWO.defaults, TWO.fromArray(custom)}) {
				final ByteBuf legacy = frame(buffer -> {
					buffer.writeLong(pos.asLong());
					buffer.writeBoolean(palette != TWO.defaults);
					if (palette != TWO.defaults) {
						for (int color : custom) buffer.writeInt(color);
					}
				});
				final PacketUpdateSignalAppearance packet = copy ? new PacketUpdateSignalAppearance.CopyToBrush(pos, palette) : new PacketUpdateSignalAppearance(pos, palette);
				final ByteBuf encoded = frame(packet::write);
				try {
					assertEquals(legacy, encoded);
					assertRoundTrip(legacy, copy);
				} finally {
					legacy.release();
					encoded.release();
				}
			}
		}
	}

	@Test
	void scopedPacketsPreserveTheFaceDyeIndicatorsAndRemoval() {
		final BlockPos pos = new BlockPos(10, 70, -20);
		final SignalAppearance preset = Layout.VR_INDICATOR.defaults.withDisplays(SignalAppearance.State.PROCEED, "\u2192", "005");
		final int dye = org.mtr.mod.data.SignalProfiles.DYE_COLORS[11];
		for (boolean back : new boolean[]{false, true}) {
			for (PacketUpdateSignalAppearance packet : new PacketUpdateSignalAppearance[]{
					new PacketUpdateSignalAppearance(pos, back, dye, preset),
					new PacketUpdateSignalAppearance.CopyToBrush(pos, back, dye, preset),
					new PacketUpdateSignalAppearance(pos, back, dye, Layout.VR_INDICATOR.defaults),
					PacketUpdateSignalAppearance.remove(pos, back, dye, Layout.VR_INDICATOR)}) {
				final ByteBuf bytes = frame(packet::write);
				try {
					PacketBufferReceiver.receive(bytes, buffer -> {
						assertEquals(pos.asLong(), buffer.readLong());
						assertTrue(buffer.readBoolean());
						assertEquals(-8, buffer.readInt());
						assertEquals(back, buffer.readBoolean());
						assertEquals(dye, buffer.readInt());
					}, Runnable::run);
					assertRoundTrip(bytes, packet instanceof PacketUpdateSignalAppearance.CopyToBrush);
				} finally {
					bytes.release();
				}
			}
		}
	}

	@Test
	void taggedCustomAndDefaultPacketsRoundTrip() {
		assertLayoutPackets(THREE, -2, -3);
		assertLayoutPackets(FOUR, -4, -5);
		assertLayoutPackets(VR_CAUTION, -6, -7);
		assertLayoutPackets(Layout.VR_SMALL_LOWER, -8, -8);
	}

	private static void assertLayoutPackets(Layout layout, int defaultMarker, int customMarker) {
		final BlockPos pos = new BlockPos(14, 50, -64);
		final int[] custom = layout.defaults.toArray();
		custom[custom.length - 1] = 0x123456;
		for (SignalAppearance palette : new SignalAppearance[]{layout.defaults, layout.fromArray(custom)}) {
			final int expectedMarker = palette == layout.defaults ? defaultMarker : customMarker;
			for (boolean copy : new boolean[]{false, true}) {
				final PacketUpdateSignalAppearance packet = copy ? new PacketUpdateSignalAppearance.CopyToBrush(pos, palette) : new PacketUpdateSignalAppearance(pos, palette);
				final ByteBuf encoded = frame(packet::write);
				try {
					PacketBufferReceiver.receive(encoded, buffer -> {
						assertEquals(pos.asLong(), buffer.readLong());
						assertTrue(buffer.readBoolean());
						assertEquals(expectedMarker, buffer.readInt());
					}, Runnable::run);
					assertRoundTrip(encoded, copy);
				} finally {
					encoded.release();
				}
			}
		}
	}

	private static ByteBuf frame(Consumer<PacketBufferSender> write) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		write.accept(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run); // Normalize the transport's random frame ID.
		return bytes;
	}

	private static void assertRoundTrip(ByteBuf bytes, boolean copy) {
		PacketBufferReceiver.receive(bytes, receiver -> {
			final PacketUpdateSignalAppearance restored = copy ? new PacketUpdateSignalAppearance.CopyToBrush(receiver) : new PacketUpdateSignalAppearance(receiver);
			final ByteBuf encoded = frame(restored::write);
			try {
				assertEquals(bytes, encoded);
			} finally {
				encoded.release();
			}
		}, Runnable::run);
	}
}
