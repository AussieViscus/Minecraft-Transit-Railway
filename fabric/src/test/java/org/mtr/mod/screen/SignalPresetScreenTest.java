package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPathTemplates;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalProfiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SignalPresetScreenTest {

	@Test
	void presetActionsAppearOnlyInTheFaceDefaultEditor() {
		final BlockPos pos = new BlockPos(0, 60, 1);
		for (int[] size : new int[][]{{320, 240}, {640, 360}}) {
			// The Victorian indicator editor also constructs two live Minecraft text fields.
			for (SignalAppearance.Layout layout : new SignalAppearance.Layout[]{SignalAppearance.Layout.TWO, SignalAppearance.Layout.FOUR}) {
				for (int route : new int[]{SignalProfiles.DEFAULT_ROUTE, SignalProfiles.DYE_COLORS[14]}) {
					final SignalRouteScreen parent = new SignalRouteScreen(null, pos, false, new SignalProfiles(layout.defaults), TextHelper.literal("Front face"));
					final SignalAppearanceScreen editor = new SignalAppearanceScreen(parent, pos, false, route, TextHelper.literal("Test"), layout.defaults, 0, value -> fail());
					editor.width = size[0];
					editor.height = size[1];
					editor.initWidgets();
					for (String key : new String[]{"save", "title"}) {
						final String label = SignalPresetScreen.text(key).getString();
						assertEquals(route == SignalProfiles.DEFAULT_ROUTE, row(editor, -1).stream().anyMatch(button -> label.equals(button.getMessage2().getString())));
						final String pathLabel = SignalTemplateScreen.text(key).getString();
						assertEquals(route != SignalProfiles.DEFAULT_ROUTE, row(editor, -1).stream().anyMatch(button -> pathLabel.equals(button.getMessage2().getString())));
					}
				}
			}
		}
	}

	@Test
	void previewsAndDropdownPagesFitWithoutSavingOrChangingPlacement() {
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
			for (SignalAppearance.Layout layout : SignalAppearance.Layout.values()) {
				for (boolean quick : new boolean[]{true, false}) {
					final SignalPresetScreen screen = new SignalPresetScreen(null, quick ? null : new BlockPos(4, 64, 7), true, 12,
							layout.defaults, layout.defaults, false, ignored -> fail("Cycling and cancelling must never apply"));
					screen.width = size[0];
					screen.height = size[1];
					screen.initWidgets();
					final Map<String, SignalLampPreset> entries = new LinkedHashMap<>();
					for (int i = 0; i < SignalPresets.MAX_NAMES; i++) entries.put("Preset " + i, SignalLampPreset.capture(layout.defaults));
					final SignalPresets.Library library = new SignalPresets.Library(layout, 1, "", entries);
					screen.update(0, true, library);
					screen.update(99, true, new SignalPresets.Library(layout, 2, "", Collections.emptyMap()));
					final int top = (size[1] - 222) / 2;
					final List<ButtonWidgetExtension> selectors = row(screen, top + 38);
					assertEquals(quick ? 3 : 6, selectors.size());
					assertFalse(row(screen, top + 110).get(quick ? 0 : 1).active);
					if (!quick) {
						selectors.get(2).onPress2();
						assertFalse(row(screen, top + 110).get(1).active, "Face cycle must leave New signals unchanged");
					}
					selectors.get(selectors.size() - 1).onPress2();
					assertTrue(row(screen, top + 110).get(quick ? 0 : 1).active);
					selectors.get(1).onPress2();
					assertEquals(1, row(screen, top + 38).size());
					int pages = 1;
					while (row(screen, top + 174).get(1).active) {
						assertTrue(++pages <= 6);
						row(screen, top + 174).get(1).onPress2();
					}
					assertEquals(6, pages);
					screen.onClose2();
					assertEquals(selectors.size(), row(screen, top + 38).size());
					assertEquals("", library.placement);
				}
			}
		}
	}

	@Test
	void templatePreviewsIncludeDisplaysAndLampImportsKeepExistingDisplays() {
		final SignalAppearance.Layout layout = SignalAppearance.Layout.VR_INDICATOR;
		final SignalAppearance.State state = SignalAppearance.State.STOP;
		final SignalAppearance draft = layout.defaults.withDisplays(state, "←", "025");
		final SignalAppearance stored = layout.defaults.withDisplays(state, "→", "80");
		final SignalLampPreset rgb = SignalLampPreset.decode(layout, new int[]{0x123456, -1, 1, 2, 3, 4, 5, 6});
		final SignalPathTemplates.Library paths = new SignalPathTemplates.Library(layout, 2, Collections.singletonMap("Loop", stored));
		final SignalPresets.Library lamps = new SignalPresets.Library(layout, 3, "Main", Collections.singletonMap("Main", rgb));
		for (int[] size : new int[][]{{320, 240}, {427, 240}, {640, 360}, {854, 480}}) {
			final SignalTemplateScreen screen = new SignalTemplateScreen(null, new BlockPos(0, 64, 1), 1, TextHelper.literal("Orange"), draft, false, ignored -> fail());
			screen.width = size[0];
			screen.height = size[1];
			screen.initWidgets();
			screen.update(0, true, paths, lamps);
			screen.update(2, true, new SignalPathTemplates.Library(layout, 3, Collections.emptyMap()), lamps);
			assertEquals("→", screen.preview().getLeftDisplay(state));
			assertEquals("80", screen.preview().getRightDisplay(state));
			final int top = (size[1] - 222) / 2;
			row(screen, top + 38).get(0).onPress2();
			assertSame(draft, screen.preview());
			assertFalse(row(screen, top + 201).get(0).active);
			row(screen, top + 15).get(1).onPress2();
			assertTrue(rgb.matches(screen.preview()));
			assertEquals("←", screen.preview().getLeftDisplay(state));
			assertEquals("025", screen.preview().getRightDisplay(state));
			row(screen, top + 38).get(1).onPress2();
			assertTrue(SignalLampPreset.capture(layout.defaults).matches(screen.preview()));
			assertEquals("Main", lamps.placement);
		}
	}

	private static List<ButtonWidgetExtension> row(MTRScreenBase screen, int y) {
		final List<ButtonWidgetExtension> seen = new ArrayList<>(), matches = new ArrayList<>();
		for (Object child : screen.children()) {
			final ButtonWidgetExtension button = (ButtonWidgetExtension) child;
			if (!button.visible) continue;
			final int x = button.getX2(), top = button.getY2();
			assertTrue(x >= 0 && top >= 0 && x + button.getWidth2() <= screen.width && top + button.getHeight2() <= screen.height);
			for (ButtonWidgetExtension other : seen) {
				assertTrue(x >= other.getX2() + other.getWidth2() || other.getX2() >= x + button.getWidth2() ||
						top >= other.getY2() + other.getHeight2() || other.getY2() >= top + button.getHeight2(), "Overlapping preset buttons");
			}
			seen.add(button);
			if (y == -1 || top == y) matches.add(button);
		}
		return matches;
	}
}
