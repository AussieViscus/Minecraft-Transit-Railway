package org.mtr.mod.resource;

import org.mtr.mapping.mapper.OptimizedModel;

/** Optional access to separate CPU preparation from render-thread upload. */
public interface VehicleMesh {

	int mtr$countFaces();

	void mtr$prepareGeometry();

	OptimizedModel mtr$uploadGeometry();

	interface Part {
		void mtr$prepareUpload();
	}
}
