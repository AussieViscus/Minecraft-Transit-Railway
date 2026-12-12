package org.mtr.test;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.CurveSpeedSignConfig;
import org.mtr.mod.data.CurveSpeedSignConfig.*;
import org.mtr.mod.packet.PacketUpdateCurveSpeedSign;

import static org.junit.jupiter.api.Assertions.*;

class CurveSpeedSignTest {

	@Test
	void everyDisplayCombinationSurvivesSavingAndReloading() {
		for (String speed : new String[]{"5", "40", "100", "007", "999"}) {
			for (Arrow arrow : Arrow.values()) {
				for (Color color : Color.values()) {
					for (Letter letter : Letter.values()) {
						for (Style style : Style.values()) {
							final CompoundTag tag = new CompoundTag();
							new CurveSpeedSignConfig(speed, arrow, color, letter, style).write(tag);
							final CurveSpeedSignConfig loaded = CurveSpeedSignConfig.read(tag.copy());
							assertEquals(speed, loaded.speed);
							assertEquals(arrow, loaded.arrow);
							assertEquals(color, loaded.color);
							assertEquals(letter, loaded.letter);
							assertEquals(style, loaded.style);
						}
					}
				}
			}
		}
	}

	@Test
	void malformedEditsAreRejectedAndMissingOrInvalidWorldDataUsesDefaults() {
		for (String speed : new String[]{"", "1000", "-1", " 5", "1.5", "5a", "\uFF11", "2\n"}) {
			assertFalse(CurveSpeedSignConfig.isValidSpeed(speed));
			assertNull(CurveSpeedSignConfig.decode(speed, "LEFT", "WHITE", "C", "CIRCLE"));
		}
		assertNull(CurveSpeedSignConfig.decode("40", "UP", "BLACK", "NONE", "INDENTED"));
		assertNull(CurveSpeedSignConfig.decode("40", "RIGHT", "BLUE", "NONE", "INDENTED"));
		assertNull(CurveSpeedSignConfig.decode("40", "RIGHT", "RED", "X", "INDENTED"));
		assertNull(CurveSpeedSignConfig.decode("40", "RIGHT", "RED", "W", "SQUARE"));
		final CompoundTag tag = new CompoundTag();
		assertSame(CurveSpeedSignConfig.DEFAULT, CurveSpeedSignConfig.read(tag));
		CurveSpeedSignConfig.DEFAULT.write(tag);
		tag.putString("speed", "1234");
		assertSame(CurveSpeedSignConfig.DEFAULT, CurveSpeedSignConfig.read(tag));
	}

	@Test
	void brushPacketPreservesPositionAndDisplayIncludingLeadingZeros() {
		final BlockPos pos = new BlockPos(-50, 70, 30);
		final CurveSpeedSignConfig config = new CurveSpeedSignConfig("005", Arrow.LEFT, Color.WHITE, Letter.R, Style.CIRCLE);
		final ByteBuf bytes = frame(new PacketUpdateCurveSpeedSign(pos, config));
		try {
			PacketBufferReceiver.receive(bytes, buffer -> {
				assertEquals(pos.asLong(), buffer.readLong());
				assertEquals("005", buffer.readString());
				assertEquals("LEFT", buffer.readString());
				assertEquals("WHITE", buffer.readString());
				assertEquals("R", buffer.readString());
				assertEquals("CIRCLE", buffer.readString());
			}, Runnable::run);
			PacketBufferReceiver.receive(bytes, buffer -> {
				final ByteBuf restored = frame(new PacketUpdateCurveSpeedSign(buffer));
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

	private static ByteBuf frame(PacketUpdateCurveSpeedSign packet) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		packet.write(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run); // Ignore the transport's random frame ID.
		return bytes;
	}
}
