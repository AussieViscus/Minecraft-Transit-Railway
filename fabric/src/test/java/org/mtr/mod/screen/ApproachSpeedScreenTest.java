package org.mtr.mod.screen;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.ApproachSpeedOptions;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalPaths;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class ApproachSpeedScreenTest {

	@Test
	void onlyWholeSpeedsAtOrBelowTheRailLimitCanBeSaved() {
		for (String invalid : new String[]{"", " ", "0", "-10", "+5", "4.5", "101", "2147483648"}) {
			assertEquals(0, ApproachSpeedScreen.parseSpeed(invalid, 100));
		}
		for (int speed : new int[]{1, 40, 60, 100}) {
			assertEquals(speed, ApproachSpeedScreen.parseSpeed(Integer.toString(speed), 100));
		}
	}

	@Test
	void mediumTabOffersAnUnsavedSuggestionWithoutACopiedJunction() {
		final ApproachSpeedScreen screen = new ApproachSpeedScreen(null, "test", new BlockPos(10, 64, 0), new Position(0, 64, 0));
		screen.width = 320;
		screen.height = 240;
		screen.initWidgets();
		final ButtonWidgetExtension medium = button(screen, "approach_speed_medium");
		final ButtonWidgetExtension save = button(screen, "approach_speed_save");
		assertFalse(medium.active);
		screen.update(0, new ApproachSpeedOptions(100, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap()), false);
		assertTrue(medium.active);
		assertFalse(save.visible);
		medium.onPress2();
		final ButtonWidgetExtension disable = button(screen, "approach_speed_disable");
		assertTrue(save.visible);
		assertTrue(disable.visible);
		assertFalse(disable.active);
		assertEquals(40, screen.initialSpeed());
		screen.update(0, new ApproachSpeedOptions(25, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap()), false);
		assertEquals(25, screen.initialSpeed());
		assertFalse(disable.active);
		screen.update(0, new ApproachSpeedOptions(100, 55, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap()), false);
		screen.update(99, ApproachSpeedOptions.MISSING, true);
		assertEquals(55, screen.initialSpeed());
		assertTrue(disable.active);
		screen.update(0, ApproachSpeedOptions.MISSING, true);
		assertFalse(disable.active);
		assertFalse(save.visible);
	}

	@Test
	void staleRepliesCannotReplaceTheSelectedExitAndRetiredExitsCanOnlyBeReset() {
		final Position live = new Position(30, 64, 0), retired = new Position(30, 64, 10);
		final SignalPaths paths = new SignalPaths(Collections.singletonMap(live, 0), Collections.emptyMap(), 0, 0, false);
		final Position approach = new Position(10, 64, 0);
		final SignalPathNames names = junction();
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}}) {
			final ApproachSpeedScreen screen = new ApproachSpeedScreen(null, "test", new BlockPos(10, 64, 0), new Position(0, 64, 0));
			screen.width = size[0];
			screen.height = size[1];
			screen.initWidgets();
			for (Object child : screen.children()) {
				final ButtonWidgetExtension button = (ButtonWidgetExtension) child;
				assertTrue(button.getX2() >= 0 && button.getX2() + button.getWidth2() <= screen.width);
				assertTrue(button.getY2() >= 0 && button.getY2() + button.getHeight2() <= screen.height);
			}
			final ButtonWidgetExtension preview = button(screen, "signal_paths_preview");
			final ButtonWidgetExtension reset = button(screen, "approach_speed_reset");
			final ButtonWidgetExtension next = screen.children().stream().map(ButtonWidgetExtension.class::cast)
					.filter(button -> button.getMessage2().getString().equals(">")).findFirst().get();
			screen.update(0, new ApproachSpeedOptions(100, approach, names, paths, Collections.emptyMap()), false);
			assertTrue(preview.active);
			assertFalse(reset.active);
			assertFalse(next.active);
			screen.update(0, new ApproachSpeedOptions(100, approach, names, paths, Collections.singletonMap(retired, 60)), false);
			screen.update(27, ApproachSpeedOptions.MISSING, true);
			assertTrue(preview.active);
			assertTrue(next.active);
			next.onPress2();
			assertFalse(preview.active);
			assertTrue(reset.active);
			assertFalse(button(screen, "approach_speed_save").active);
			button(screen, "approach_speed_medium").onPress2();
			assertFalse(preview.visible);
			assertFalse(next.visible);
			assertFalse(reset.active);
			assertEquals(40, screen.initialSpeed());
			button(screen, "approach_speed_approach").onPress2();
			assertTrue(next.visible);
			assertEquals(60, screen.initialSpeed());
			assertTrue(button(screen, "approach_speed_reset").active);
			screen.update(0, ApproachSpeedOptions.MISSING, true);
			assertFalse(reset.active);
			assertFalse(next.active);
		}
	}

	private static ButtonWidgetExtension button(ApproachSpeedScreen screen, String key) {
		final String label = TextHelper.translatable("gui.mtr." + key).getString();
		return screen.children().stream().map(ButtonWidgetExtension.class::cast)
				.filter(button -> button.getMessage2().getString().equals(label)).findFirst().get();
	}

	private static SignalPathNames junction() {
		final ByteBuf bytes = Unpooled.buffer();
		try {
			final PacketBufferSender out = new PacketBufferSender(() -> bytes);
			out.writeBoolean(true);
			out.writeLong(BlockPos.asLong(20, 64, 0));
			out.writeString("Fork");
			out.writeString("");
			out.writeInt(0);
			final SignalPathNames[] names = new SignalPathNames[1];
			out.send(buffer -> PacketBufferReceiver.receive(buffer, in -> names[0] = SignalPathNames.read(in), Runnable::run), Runnable::run);
			return names[0];
		} finally {
			bytes.release();
		}
	}
}
