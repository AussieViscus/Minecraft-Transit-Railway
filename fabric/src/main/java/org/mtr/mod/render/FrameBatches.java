package org.mtr.mod.render;

/** Final world pass only. An intermediate opaque pass may still have a translucent pass to come. */
public interface FrameBatches {

	void mtr$finishFrame(boolean renderTranslucent);
}
