package org.mtr.mod.client;

/** Uses the same packed section coordinates as rail nodes, with separate
 * membership and invalidation so signals cannot affect node lookups. */
public interface BridgeSignalChunk {
	RailNodeIndex mtr$getBridgeSignalIndex();
}
