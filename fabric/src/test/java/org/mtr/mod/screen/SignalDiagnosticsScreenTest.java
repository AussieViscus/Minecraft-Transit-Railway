package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;

import static org.junit.jupiter.api.Assertions.*;

class SignalDiagnosticsScreenTest {

	@Test
	void diagnosticsCanExpandCollapseAndReturnAtMinimumGuiScale() {
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
			for (boolean back : new boolean[]{true, false}) {
				final SignalDiagnosticsScreen screen = new SignalDiagnosticsScreen(null, new BlockPos(-20, 64, 0), back, TextHelper.literal("Face"));
				screen.width = size[0];
				screen.height = size[1];
				screen.initWidgets();
				assertFalse(screen.isPauseScreen2());
				assertEquals(4, screen.children().size());
				for (Object child : screen.children()) {
					final ButtonWidgetExtension button = (ButtonWidgetExtension) child;
					final int x = button.getX2(), y = button.getY2();
					assertTrue(x >= 0 && x + button.getWidth2() <= screen.width && y >= 206 && y + button.getHeight2() <= screen.height);
					for (Object sibling : screen.children()) {
						if (sibling == child) continue;
						final ButtonWidgetExtension other = (ButtonWidgetExtension) sibling;
						assertTrue(x + button.getWidth2() <= other.getX2() || other.getX2() + other.getWidth2() <= x);
					}
					if (button.getMessage2().getString().startsWith("−")) {
						button.onPress2();
						assertTrue(button.getMessage2().getString().startsWith("+"));
						button.onPress2();
						assertTrue(button.getMessage2().getString().startsWith("−"));
					}
				}
			}
		}
	}
}
