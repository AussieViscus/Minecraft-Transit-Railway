package org.mtr.mod.sound;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Optional [AudibleDistance] in sound.cfg. Numbers refer to [Motor] slots.
 * File stems work for any cue, including sounds shared between motors. */
final class SoundDistances {
	private final int motorCount;
	private final Map<Integer, Integer> motors = new HashMap<>();
	private final Map<String, Integer> files = new HashMap<>();
	private int maximum;

	private SoundDistances(int count) {
		motorCount = count;
	}

	static SoundDistances read(String[] lines, int count) {
		final SoundDistances distances = new SoundDistances(count);
		boolean active = false;
		for (String line : lines) {
			final String trimmed = line.trim();
			if (trimmed.startsWith("[")) {
				active = trimmed.replaceFirst("(;|#|//).*", "").replaceAll("\\s", "").equalsIgnoreCase("[AudibleDistance]");
			} else if (active) {
				final int split = trimmed.indexOf('=');
				if (split > 0) {
					distances.put(trimmed.substring(0, split).trim().toLowerCase(Locale.ENGLISH),
							trimmed.substring(split + 1).replaceFirst("(;|#|//).*", "").trim());
				}
			}
		}
		for (int value : distances.motors.values()) distances.maximum = Math.max(distances.maximum, value);
		for (int value : distances.files.values()) distances.maximum = Math.max(distances.maximum, value);
		return distances;
	}

	private void put(String key, String value) {
		final int blocks;
		try {
			blocks = Integer.parseInt(value);
		} catch (NumberFormatException ignored) {
			return;
		}
		if (blocks <= 0 || key.isEmpty()) return;
		if (key.matches("[+-]?[0-9]+")) {
			final int index;
			try {
				index = Integer.parseInt(key);
			} catch (NumberFormatException ignored) {
				return;
			}
			if (index < 0 || index >= motorCount) return;
			motors.put(index, blocks);
		} else if (key.matches("[a-z0-9._-]+")) {
			files.put(key.replaceFirst("\\.(wav|ogg)$", ""), blocks);
		}
	}

	int file(String stem) {
		return files.getOrDefault(stem, 0);
	}

	int motor(int index, int fileDistance) {
		return motors.getOrDefault(index, fileDistance);
	}

	int maximum() {
		return maximum;
	}
}
