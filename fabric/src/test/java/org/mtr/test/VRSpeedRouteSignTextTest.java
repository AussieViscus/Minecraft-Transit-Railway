package org.mtr.test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.VRSpeedRouteSignText;
import org.mtr.mod.packet.PacketUpdateVRSpeedRouteSign;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class VRSpeedRouteSignTextTest {

	@Test
	void savesUppercaseLettersNumbersAndLeadingZeros() {
		for (String text : new String[]{"0", "Z", "A1", "150", "0007", "VR09", "ABCD"}) {
			assertTrue(VRSpeedRouteSignText.isValid(text));
			final CompoundTag tag = new CompoundTag();
			VRSpeedRouteSignText.write(tag, text);
			assertEquals(text, VRSpeedRouteSignText.read(tag.copy()));
		}
	}

	@Test
	void invalidOrMissingTextUsesTheDefaultOnLoad() {
		final CompoundTag tag = new CompoundTag();
		assertEquals("150", VRSpeedRouteSignText.read(tag));
		for (String text : new String[]{"", "12345", "a", "1 2", "-5", "A\n", "\uFF11", "\u00C9"}) {
			assertFalse(VRSpeedRouteSignText.isValid(text));
			assertThrows(IllegalArgumentException.class, () -> VRSpeedRouteSignText.write(tag, text));
			tag.putString("text", text);
			assertEquals("150", VRSpeedRouteSignText.read(tag));
		}
	}

	@Test
	void brushPacketPreservesPositionAndMixedText() {
		final BlockPos pos = new BlockPos(-30, 70, 40);
		final ByteBuf bytes = frame(new PacketUpdateVRSpeedRouteSign(pos, "0A09")::write);
		try {
			PacketBufferReceiver.receive(bytes, buffer -> {
				assertEquals(pos.asLong(), buffer.readLong());
				assertEquals("0A09", buffer.readString());
			}, Runnable::run);
			PacketBufferReceiver.receive(bytes, buffer -> {
				final ByteBuf restored = frame(new PacketUpdateVRSpeedRouteSign(buffer)::write);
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

	@Test
	void invalidPacketLengthsAreRejectedBeforeReadingCharacters() {
		for (int length : new int[]{-1, 0, 5, Integer.MAX_VALUE}) {
			final ByteBuf bytes = frame(buffer -> {
				buffer.writeLong(0);
				buffer.writeInt(length);
			});
			try {
				PacketBufferReceiver.receive(bytes, buffer -> {
					final PacketUpdateVRSpeedRouteSign packet = new PacketUpdateVRSpeedRouteSign(buffer);
					final ByteBuf output = Unpooled.buffer();
					try {
						assertThrows(IllegalStateException.class, () -> packet.write(new PacketBufferSender(() -> output)));
					} finally {
						output.release();
					}
				}, Runnable::run);
			} finally {
				bytes.release();
			}
		}
	}

	private static ByteBuf frame(Consumer<PacketBufferSender> write) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		write.accept(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run); // Normalize the random frame ID.
		return bytes;
	}
}
