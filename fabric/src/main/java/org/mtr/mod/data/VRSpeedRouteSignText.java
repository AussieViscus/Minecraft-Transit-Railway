package org.mtr.mod.data;

import org.mtr.mapping.holder.CompoundTag;

public final class VRSpeedRouteSignText {

	public static final String DEFAULT = "150";
	public static final int MAX_LENGTH = 4;
	private static final String KEY = "text";

	private VRSpeedRouteSignText() {
	}

	public static boolean isValid(String text) {
		if (text.isEmpty() || text.length() > MAX_LENGTH) return false;
		for (int i = 0; i < text.length(); i++) {
			final char c = text.charAt(i);
			if (!(c >= '0' && c <= '9' || c >= 'A' && c <= 'Z')) return false;
		}
		return true;
	}

	public static String read(CompoundTag tag) {
		final String text = tag.getString(KEY);
		return isValid(text) ? text : DEFAULT;
	}

	public static void write(CompoundTag tag, String text) {
		if (!isValid(text)) throw new IllegalArgumentException("Invalid VR speed and route sign text");
		tag.putString(KEY, text);
	}
}
