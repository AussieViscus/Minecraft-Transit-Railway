package org.mtr.mod.sound;

/** A per-instance radius in blocks. Minecraft still applies its normal positional
 * attenuation, source gain, category volume and listener orientation. */
public interface AudibleSound {
	int audibleDistance();

	static float radius(Object sound, float original) {
		if (!(sound instanceof AudibleSound)) return original;
		final int blocks = ((AudibleSound) sound).audibleDistance();
		return blocks > 0 ? blocks : original;
	}
}
