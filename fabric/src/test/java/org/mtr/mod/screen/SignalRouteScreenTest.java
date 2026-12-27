package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SignalRouteScreenTest {

	private static final SignalRouteSource LINK = new SignalRouteSource(new BlockPos(20, 64, 0), new BlockPos(10, 64, 0), false, Collections.emptyMap());

	@Test
	void fourPreviewsAndDefaultStayReachableOnEveryPage() {
		for (SignalAppearance.Layout layout : SignalAppearance.Layout.values()) {
			for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
				for (int count : new int[]{0, 1, 2, 5, 9, 16}) {
					final SignalRouteScreen screen = screen(layout, size);
					final Map<Position, Integer> masks = new HashMap<>(), routes = new HashMap<>();
					for (int i = 0; i < count; i++) {
						final Position exit = new Position(40, 64, i);
						masks.put(exit, 1 << i);
						routes.put(exit, SignalProfiles.DYE_COLORS[i]);
					}
					screen.update(0, new SignalPaths(masks, routes, 0, (1 << count) - 1, false), LINK);
					final Set<String> seen = new HashSet<>();
					for (int page = 0; page < 16; page++) {
						final List<ButtonWidgetExtension> buttons = visibleButtons(screen);
						final List<ButtonWidgetExtension> previews = new ArrayList<>();
						for (ButtonWidgetExtension button : buttons) {
							if (button.getMessage2().getString().isEmpty()) previews.add(button);
						}
						assertTrue(previews.size() >= 4);
						final int firstY = previews.get(0).getY2();
						int rowCount = 0;
						for (ButtonWidgetExtension button : buttons) {
							if (button.getX2() >= previews.get(0).getX2() || button.getY2() < firstY) continue;
							final long states = previews.stream().filter(preview -> preview.getY2() == button.getY2()).count();
							if (states == 0) continue;
							assertEquals(4, states);
							if (button.getY2() != firstY) assertTrue(seen.add(button.getMessage2().getString()));
							rowCount++;
						}
						assertEquals(rowCount * 4, previews.size());
						if (seen.size() >= count) break;
						screen.mouseScrolled2(0, 0, -1);
					}
					assertEquals(count, seen.size());
					screen.update(0, SignalPaths.MISSING, LINK);
					assertEquals(4, visibleButtons(screen).stream().filter(b -> b.getMessage2().getString().isEmpty()).count());
				}
			}
		}
	}

	@Test
	void junctionNamingPreviewAndManualLabelsFitAtSmallAndLargeGuiScales() {
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
			final Position end = new Position(25, 66, 0);
			final SignalJunctionScreen screen = new SignalJunctionScreen(null, "test", LINK.junction, end, true);
			screen.width = size[0];
			screen.height = size[1];
			screen.initWidgets();
			final Map<Position, Integer> masks = Collections.singletonMap(end, 0xFFFF);
			screen.update(0, new SignalPaths(masks, Collections.singletonMap(end, -1), 0, 0, false), SignalPathNames.EMPTY, false);
			assertEquals(23, visibleButtons(screen).size());
			assertTrue(visibleButtons(screen).stream().anyMatch(b -> b.active && b.getMessage2().getString().equals(
					TextHelper.translatable("gui.mtr.signal_paths_preview").getString())));
			screen.update(0, SignalPaths.MISSING, SignalPathNames.EMPTY, true);
			assertEquals(1, visibleButtons(screen).stream().filter(b -> b.active).count());
		}
		assertEquals("A🚂…", SignalPathText.compact("A🚂 long name", 3));
	}

	@Test
	void advancedShowsOnlyAttachedDyesAndIgnoresLateResponses() {
		final SignalRouteScreen screen = screen(SignalAppearance.Layout.TWO, new int[]{320, 240});
		final Position exit = new Position(40, 64, 0);
		final Map<Position, Integer> routes = Collections.singletonMap(exit, SignalProfiles.DEFAULT_ROUTE);
		screen.update(0, new SignalPaths(Collections.singletonMap(exit, 0xFFFF), routes, 0, 0, false), LINK);
		final ButtonWidgetExtension advanced = visibleButtons(screen).stream().filter(b -> b.getMessage2().getString().equals(
				TextHelper.translatable("gui.mtr.signal_paths_advanced").getString())).findFirst().get();
		advanced.onPress2();
		assertEquals(16, dyeButtons(screen));
		screen.update(0, new SignalPaths(Collections.singletonMap(exit, 5), routes, 0, 0, false), LINK);
		screen.update(99, SignalPaths.MISSING, LINK);
		assertEquals(2, dyeButtons(screen));
		screen.update(0, new SignalPaths(Collections.singletonMap(exit, 5), routes, 0, 0, false), LINK.withMode(true));
		assertEquals(0, dyeButtons(screen));
	}

	private static SignalRouteScreen screen(SignalAppearance.Layout layout, int[] size) {
		final SignalRouteScreen screen = new SignalRouteScreen(null, new BlockPos(0, 64, 8), false, new SignalProfiles(layout.defaults), TextHelper.literal("Front face"));
		screen.width = size[0];
		screen.height = size[1];
		screen.initWidgets();
		return screen;
	}

	private static long dyeButtons(SignalRouteScreen screen) {
		final Set<String> dyes = new HashSet<>();
		for (int i = 0; i < SignalProfiles.DYE_COLORS.length; i++) dyes.add(SignalRouteScreen.dyeName(i).getString());
		return visibleButtons(screen).stream().filter(b -> dyes.contains(b.getMessage2().getString())).count();
	}

	private static List<ButtonWidgetExtension> visibleButtons(MTRScreenBase screen) {
		final List<ButtonWidgetExtension> buttons = new ArrayList<>();
		for (Object child : screen.children()) {
			final ButtonWidgetExtension button = (ButtonWidgetExtension) child;
			if (!button.visible) continue;
			final int x = button.getX2(), y = button.getY2();
			assertTrue(x >= 0 && y >= 0 && x + button.getWidth2() <= screen.width && y + button.getHeight2() <= screen.height);
			for (ButtonWidgetExtension other : buttons) {
				assertTrue(x >= other.getX2() + other.getWidth2() || other.getX2() >= x + button.getWidth2() ||
						y >= other.getY2() + other.getHeight2() || other.getY2() >= y + button.getHeight2(), "Overlapping buttons");
			}
			buttons.add(button);
		}
		return buttons;
	}
}
