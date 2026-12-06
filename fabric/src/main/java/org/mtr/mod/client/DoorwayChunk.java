package org.mtr.mod.client;

public interface DoorwayChunk {

	/** Nonzero token unique to this loaded chunk and its current platform and gate states. */
	long mtr$getDoorwayRevision();
}
