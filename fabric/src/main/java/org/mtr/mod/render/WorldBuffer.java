package org.mtr.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.FrustumIntersection;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mod.overhead.OverheadMesh;

import javax.annotation.Nullable;

/** Access to the current world draw, implemented by each loader's GraphicsHolder mixin. */
public interface WorldBuffer {

	@Nullable
	Matrix4f mtr$positionMatrix();

	@Nullable
	OverheadMesh.Sink mtr$overheadSink(int light);

	@Nullable
	static FrustumIntersection frustum(GraphicsHolder graphics, boolean shadows) {
		// The queue can be filled one camera position before it is drawn.
		// Use the actual draw matrices, including camera effects and zoom.
		if (shadows || !((Object) graphics instanceof WorldBuffer) || !Utilities.canUseCustomShader()) return null;
		final Matrix4f position = ((WorldBuffer) (Object) graphics).mtr$positionMatrix();
		if (position == null) return null;
		final Matrix4f clip = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).mul(position);
		return clip.isFinite() ? new FrustumIntersection(clip, false) : null;
	}

	@FunctionalInterface
	interface Vertex {
		void write(float x, float y, float z, float red, float green, float blue, float alpha, float u, float v, int overlay, int light, float nx, float ny, float nz);
	}

	/** One scratch position and six transformed axis normals per mesh instead
	 * of unpacking colour and transforming the same normal at every vertex. */
	static OverheadMesh.Sink sink(Vertex buffer, Matrix4f position, Matrix3f normal, int overlay, int light) {
		final Vector4f point = new Vector4f();
		final Vector3f[] normals = {
				normal.transform(new Vector3f(1, 0, 0)), normal.transform(new Vector3f(-1, 0, 0)),
				normal.transform(new Vector3f(0, 1, 0)), normal.transform(new Vector3f(0, -1, 0)),
				normal.transform(new Vector3f(0, 0, 1)), normal.transform(new Vector3f(0, 0, -1))
		};
		return (vertices, offset, u1, v1, u2, v2, face, color) -> {
			if (color >>> 24 == 0) return;
			final float red = (color >> 16 & 255) / 255F;
			final float green = (color >> 8 & 255) / 255F;
			final float blue = (color & 255) / 255F;
			final float alpha = (color >>> 24) / 255F;
			final Vector3f n = normals[face];
			for (int corner = 0; corner < 4; corner++) {
				final int i = offset + 3 * corner;
				position.transform(point.set(vertices[i], vertices[i + 1], vertices[i + 2], 1));
				buffer.write(point.x, point.y, point.z, red, green, blue, alpha, corner == 0 || corner == 3 ? u1 : u2, corner < 2 ? v2 : v1, overlay, light, n.x, n.y, n.z);
			}
		};
	}
}
