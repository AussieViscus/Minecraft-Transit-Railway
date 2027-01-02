package org.mtr.mod.sound;

/** Implemented by the two loaders' native audio channels. Audio thread only. */
public interface HornSource {
	void mtr$prepareHorn(HornLoop loop);
	void mtr$updateHorn(HornLoop loop);
}
