package org.mtr.mod.render;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import org.mtr.mod.overhead.OverheadMesh;

import static org.junit.jupiter.api.Assertions.*;

class WorldBufferTest {

	@Test
	void completeVerticesMatchTheOriginalPositionNormalWindingAndTextureOrder() {
		final Matrix4f position = new Matrix4f().rotateXYZ(0.4F, -2.2F, 0.01F).translate(7.5F, -4, 203);
		final Matrix3f normal = new Matrix3f().rotateXYZ(0.4F, -2.2F, 0.01F);
		final float[] vertices = {999, 999, 999, 0, 1, 2, 3, 5, 7, 12.25F, -2, -9, 0.01F, -1, 0};
		final int[] index = {0};
		final OverheadMesh.Sink sink = WorldBuffer.sink((x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz) -> {
			final int corner = index[0] % 4;
			final int face = index[0] / 4;
			final int i = 3 + 3 * corner;
			final Vector4f p = new Vector4f(vertices[i], vertices[i + 1], vertices[i + 2], 1).mul(position);
			final Vector3f n = new Vector3f().setComponent(face / 2, face % 2 == 0 ? 1 : -1).mul(normal);
			assertEquals(p.x, x);
			assertEquals(p.y, y);
			assertEquals(p.z, z);
			assertEquals(n.x, nx);
			assertEquals(n.y, ny);
			assertEquals(n.z, nz);
			assertEquals(0xAB / 255F, r);
			assertEquals(0xCD / 255F, g);
			assertEquals(0xEF / 255F, b);
			assertEquals((face + 1) / 255F, a);
			assertEquals(new float[]{0.1F, 0.3F, 0.3F, 0.1F}[corner], u);
			assertEquals(new float[]{0.4F, 0.4F, 0.2F, 0.2F}[corner], v);
			assertEquals(0xA0000, overlay);
			assertEquals(0xB00080, light);
			index[0]++;
		}, position, normal, 0xA0000, 0xB00080);
		for (int face = 0; face < 6; face++) {
			sink.quad(vertices, 3, 0.1F, 0.2F, 0.3F, 0.4F, face, 0xABCDEF);
			sink.quad(vertices, 3, 0.1F, 0.2F, 0.3F, 0.4F, face, (face + 1) << 24 | 0xABCDEF);
		}
		assertEquals(24, index[0]);
	}
}
