package org.mtr.mod.render;

/** Optional direct graphics operations for flat and modelled rail samples. */
public interface RailQuadBuffer {

	void mtr$rotateRail(float yaw, float pitch);

	boolean mtr$drawRail(
			float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4,
			float u1, float v1, float u2, float v2, int color, int light, boolean signal
	);
}
