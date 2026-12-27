package org.mtr.mod.screen;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.data.SignalProfiles;

import java.util.ArrayList;
import java.util.List;

final class SignalPathText {

	static String compact(String value, int limit) {
		if (value.codePointCount(0, value.length()) <= limit) return value;
		return value.substring(0, value.offsetByCodePoints(0, limit - 1)) + "…";
	}

	static String named(String name, String fallback) {
		return name.isEmpty() ? fallback : compact(name, 24) + " · " + fallback;
	}

	static String coordinates(Position end) {
		return end.getX() + ", " + end.getY() + ", " + end.getZ();
	}

	static String dyes(int mask) {
		final List<String> colors = new ArrayList<>();
		for (int i = 0; i < SignalProfiles.DYE_COLORS.length; i++) {
			if ((mask & (1 << i)) != 0) colors.add(SignalRouteScreen.dyeName(i).getString());
		}
		return String.join(" + ", colors);
	}

	static void line(GraphicsHolder graphics, String text, int x, int y, int width, int color) {
		final MutableText message = TextHelper.literal(text);
		final int length = GraphicsHolder.getTextWidth(message);
		graphics.push();
		graphics.translate(x, y, 0);
		if (length > width) graphics.scale((float) width / length, 1, 1);
		graphics.drawCenteredText(message, 0, 0, color);
		graphics.pop();
	}
}
