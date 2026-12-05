package org.mtr.mod.client;

/** Implemented by the client chunk mixin. The returned local positions are owned by the chunk. */
public interface RailNodeChunk {

	RailNodeIndex mtr$getRailNodeIndex();

	default int[] mtr$getRailNodes(int sectionY) {
		return mtr$getRailNodeIndex().getOrBuild(sectionY);
	}
}
