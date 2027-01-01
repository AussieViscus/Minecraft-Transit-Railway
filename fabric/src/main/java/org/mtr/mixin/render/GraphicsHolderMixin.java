package org.mtr.mixin.render;

import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.overhead.OverheadMesh;
import org.mtr.mod.render.RailQuadBuffer;
import org.mtr.mod.render.WorldBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/** Reuse rail rotations and submit both flat faces with the stock complete-vertex method. */
@Mixin(value = GraphicsHolder.class, remap = false)
public abstract class GraphicsHolderMixin implements RailQuadBuffer, WorldBuffer {

	@Shadow
	@Final
	MatrixStack matrixStack;
	@Shadow
	VertexConsumer vertexConsumer;

	@Unique
	private Quaternionf mtr$yaw;
	@Unique
	private Quaternionf mtr$pitch;
	@Unique
	private int mtr$yawBits;
	@Unique
	private int mtr$pitchBits;
	@Unique
	private Vector4f[] mtr$corners;
	@Unique
	private Vector3f mtr$up;
	@Unique
	private boolean mtr$drawingRail;

	@Override
	public Matrix4f mtr$positionMatrix() {
		return matrixStack == null ? null : matrixStack.peek().getPositionMatrix();
	}

	@Override
	public OverheadMesh.Sink mtr$overheadSink(int light) {
		if (matrixStack == null || vertexConsumer == null || vertexConsumer.getClass() != BufferBuilder.class) return null;
		final MatrixStack.Entry entry = matrixStack.peek();
		return WorldBuffer.sink(vertexConsumer::vertex, entry.getPositionMatrix(), entry.getNormalMatrix(), OverlayTexture.DEFAULT_UV, light);
	}

	@Override
	public void mtr$rotateRail(float yaw, float pitch) {
		if (matrixStack == null) {
			return;
		}
		// Straight runs repeat the same two axis rotations. Cache only the
		// read-only operands. Apply both to the live stack in the original
		// order, keeping the camera, local roll and add-on banking independent.
		final int y = Float.floatToRawIntBits(yaw);
		final int x = Float.floatToRawIntBits(pitch);
		if (mtr$yaw == null || mtr$yawBits != y) {
			mtr$yaw = RotationAxis.POSITIVE_Y.rotation(yaw);
			mtr$yawBits = y;
		}
		if (mtr$pitch == null || mtr$pitchBits != x) {
			mtr$pitch = RotationAxis.POSITIVE_X.rotation(pitch);
			mtr$pitchBits = x;
		}
		matrixStack.multiply(mtr$yaw);
		matrixStack.multiply(mtr$pitch);
	}

	@Override
	public boolean mtr$drawRail(
			float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4,
			float u1, float v1, float u2, float v2, int color, int light, boolean signal
	) {
		// Leave wrapped, outline and custom consumers on their normal path.
		if (matrixStack == null || vertexConsumer == null || vertexConsumer.getClass() != BufferBuilder.class || mtr$drawingRail) {
			return false;
		}
		if (color >>> 24 == 0) {
			return true;
		}

		// Use the same transforms as VertexConsumer.vertex and normal. The
		// second face reuses the four positions and the transformed UP normal.
		if (mtr$corners == null) {
			mtr$corners = new Vector4f[]{new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};
			mtr$up = new Vector3f();
		}
		final MatrixStack.Entry entry = matrixStack.peek();
		final Matrix4f matrix = entry.getPositionMatrix();
		final Vector3f up = entry.getNormalMatrix().transform(mtr$up.set(0, 1, 0));
		final Vector4f p1 = matrix.transform(mtr$corners[0].set(x1, y1, z1, 1));
		final Vector4f p2 = matrix.transform(mtr$corners[1].set(x2, y2, z2, 1));
		final Vector4f p3 = matrix.transform(mtr$corners[2].set(x3, y3, z3, 1));
		final Vector4f p4 = matrix.transform(mtr$corners[3].set(x4, y4, z4, 1));
		// A modded consumer that draws recursively must not overwrite them.
		mtr$drawingRail = true;
		try {
			mtr$face(p1, p2, p3, p4, u1, v1, u2, v2, color, light, up);
			if (signal) {
				mtr$face(p4, p3, p2, p1, u1, v1, u2, v2, color, light, up);
			} else {
				mtr$face(p2, p1, p4, p3, u1, v1, u2, v2, color, light, up);
			}
		} finally {
			mtr$drawingRail = false;
		}
		return true;
	}

	@Unique
	private void mtr$face(Vector4f p1, Vector4f p2, Vector4f p3, Vector4f p4, float u1, float v1, float u2, float v2, int color, int light, Vector3f normal) {
		final float red = (color >> 16 & 255) / 255F;
		final float green = (color >> 8 & 255) / 255F;
		final float blue = (color & 255) / 255F;
		final float alpha = (color >>> 24) / 255F;
		vertexConsumer.vertex(p1.x, p1.y, p1.z, red, green, blue, alpha, u1, v2, OverlayTexture.DEFAULT_UV, light, normal.x, normal.y, normal.z);
		vertexConsumer.vertex(p2.x, p2.y, p2.z, red, green, blue, alpha, u2, v2, OverlayTexture.DEFAULT_UV, light, normal.x, normal.y, normal.z);
		vertexConsumer.vertex(p3.x, p3.y, p3.z, red, green, blue, alpha, u2, v1, OverlayTexture.DEFAULT_UV, light, normal.x, normal.y, normal.z);
		vertexConsumer.vertex(p4.x, p4.y, p4.z, red, green, blue, alpha, u1, v1, OverlayTexture.DEFAULT_UV, light, normal.x, normal.y, normal.z);
	}
}
