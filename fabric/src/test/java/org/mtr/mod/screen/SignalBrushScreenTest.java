package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalBrush;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SignalBrushScreenTest {

	private static final SignalProfiles SOURCE = new SignalProfiles(SignalAppearance.Layout.TWO.defaults);

	@Test
	void scopeMenuAndConfirmationFitAtMinimumAndLargerScales() {
		final CompoundTag tag = new CompoundTag();
		SignalBrush.copyPath(tag, SignalProfiles.DYE_COLORS[14], SignalAppearance.Layout.TWO.defaults);
		SignalBrush.copyFace(tag, SOURCE, SignalRouteSource.LOCAL, "a", null);
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
			final List<ButtonWidgetExtension> menu = buttons(size, false, SOURCE, "a", tag);
			assertEquals(8, menu.size());
			assertTrue(menu.stream().allMatch(button -> button.active));
			final List<ButtonWidgetExtension> review = buttons(size, true, SOURCE, "a", tag);
			assertEquals(3, review.size());
			assertTrue(review.stream().allMatch(button -> button.active));
			assertEquals(2, buttons(size, true, SOURCE, "b", tag).stream().filter(button -> button.active).count());
			assertEquals(1, buttons(size, true, new SignalProfiles(SignalAppearance.Layout.VR_INDICATOR.defaults), "a", tag).stream().filter(button -> button.active).count());
		}
	}

	private static List<ButtonWidgetExtension> buttons(int[] size, boolean shortcut, SignalProfiles profiles, String dimension, CompoundTag tag) {
		final SignalBrushScreen screen = new SignalBrushScreen(null, new BlockPos(0, 64, 0), true, true, shortcut, dimension, 42, profiles, SignalRouteSource.LOCAL, 0, tag);
		screen.width = size[0];
		screen.height = size[1];
		screen.initWidgets();
		final List<ButtonWidgetExtension> result = new ArrayList<>();
		for (Object child : screen.children()) {
			final ButtonWidgetExtension button = (ButtonWidgetExtension) child;
			if (!button.visible) continue;
			final int x = button.getX2(), y = button.getY2();
			assertTrue(x >= 0 && y >= 0 && x + button.getWidth2() <= screen.width && y + button.getHeight2() <= screen.height);
			for (ButtonWidgetExtension other : result) {
				assertTrue(x >= other.getX2() + other.getWidth2() || other.getX2() >= x + button.getWidth2() ||
						y >= other.getY2() + other.getHeight2() || other.getY2() >= y + button.getHeight2());
			}
			result.add(button);
		}
		return result;
	}
}
