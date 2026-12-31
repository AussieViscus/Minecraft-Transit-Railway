package org.mtr.mod.render;

import org.mtr.mapping.holder.BlockState;

/** Access the loader's normal baked model renderer from a block entity.
 * This keeps the resource pack's housings, arms and pole ends intact. */
public interface SignalModelRenderer {
	void mtr$drawSignal(BlockState state, int light, int overlay);
}
