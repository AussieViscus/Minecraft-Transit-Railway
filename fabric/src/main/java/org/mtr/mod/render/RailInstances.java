package org.mtr.mod.render;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ARBInstancedArrays;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL33;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.tool.GlStateTracker;
import org.mtr.mapping.render.vertex.VertexAttributeSource;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mapping.render.vertex.VertexAttributeType;

import javax.annotation.Nullable;
import java.nio.FloatBuffer;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Submit consecutive identical rail parts using the bundled shader's existing
 * matrix attributes. The renderer has already applied tilt, roll and offsets. */
public final class RailInstances {

	private static final int MIN_RUN = 4;
	private static final int MAX_RUN = 1024;
	private static final VertexAttributeType MATRIX = VertexAttributeType.MATRIX_MODEL;
	private static final FloatBuffer MATRICES = BufferUtils.createFloatBuffer(MAX_RUN * 16);
	private int buffer;

	public interface Model {
		List<VertexArray> mtr$getUploadedParts();
	}

	public interface Part {
		void mtr$enableInstancing();

		@Nullable
		RailInstances mtr$getInstances();
	}

	public interface Call {
		VertexArray mtr$getVertexArray();

		VertexAttributeState mtr$getAttributes();
	}

	public static void enable(@Nullable OptimizedModel model) {
		if ((Object) model instanceof Model) {
			for (final VertexArray part : ((Model) (Object) model).mtr$getUploadedParts()) {
				if ((Object) part instanceof Part && !part.materialProperties.translucent && part.materialProperties.vertexAttributeState.matrix4f == null &&
						part.mapping.sources.get(MATRIX) == VertexAttributeSource.GLOBAL) {
					((Part) (Object) part).mtr$enableInstancing();
				}
			}
		}
	}

	/** Return false only when the complete original list should be drawn. */
	public static boolean draw(List<Call> calls, Consumer<Call> draw) {
		// Only the standard world pass uses the bundled shader's matrix attributes.
		if (calls.size() < MIN_RUN || MainRenderer.drawFrustum() == null ||
				!GlStateTracker.supportVertexAttributeDivisor() && !GL.getCapabilities().GL_ARB_instanced_arrays) return false;
		int pending = 0;
		for (int i = 0; i <= calls.size() - MIN_RUN;) {
			final Call first = calls.get(i);
			final VertexArray array = first.mtr$getVertexArray();
			final RailInstances instances = ((Part) (Object) array).mtr$getInstances();
			if (instances == null || first.mtr$getAttributes().matrix4f == null) {
				i++;
				continue;
			}
			final int end = runEnd(calls, i);
			if (end - i >= MIN_RUN) {
				while (pending < i) draw.accept(calls.get(pending++));
				instances.submit(array, calls, i, end);
				pending = end;
			}
			i = end;
		}
		if (pending == 0) return false;
		while (pending < calls.size()) draw.accept(calls.get(pending++));
		return true;
	}

	static int runEnd(List<Call> calls, int start) {
		final Call first = calls.get(start);
		int end = start + 1;
		while (end < calls.size() && end - start < MAX_RUN) {
			final Call next = calls.get(end);
			if (next.mtr$getVertexArray() != first.mtr$getVertexArray() || !compatible(first.mtr$getAttributes(), next.mtr$getAttributes())) break;
			end++;
		}
		return end;
	}

	private static boolean compatible(VertexAttributeState first, VertexAttributeState next) {
		return next.matrix4f != null && Objects.equals(first.lightmapUV, next.lightmapUV) && Objects.equals(first.color, next.color) &&
				Objects.equals(first.overlayUV, next.overlayUV) && first.position == next.position && first.normal == next.normal &&
				Objects.equals(first.textureU, next.textureU) && Objects.equals(first.textureV, next.textureV);
	}

	static void pack(List<Call> calls, int start, int end, FloatBuffer matrices) {
		matrices.clear();
		for (int i = start; i < end; i++) {
			calls.get(i).mtr$getAttributes().matrix4f.data.get((i - start) * 16, matrices);
		}
		matrices.limit((end - start) * 16);
	}

	private void submit(VertexArray array, List<Call> calls, int start, int end) {
		pack(calls, start, end, MATRICES);
		array.bind();
		final VertexAttributeState attributes = calls.get(end - 1).mtr$getAttributes();
		attributes.apply();
		array.materialProperties.vertexAttributeState.apply();
		if (buffer == 0) buffer = GL33.glGenBuffers();
		GL33.glBindBuffer(GL33.GL_ARRAY_BUFFER, buffer);
		GL33.glBufferData(GL33.GL_ARRAY_BUFFER, MATRICES, GL33.GL_STREAM_DRAW);
		MATRIX.setupAttributePointer(16 * Float.BYTES, 0);
		setDivisor(1);
		MATRIX.toggleAttributeArray(true);
		try {
			GL33.glDrawElementsInstanced(GL33.GL_TRIANGLES, array.indexBuffer.getVertexCount(), array.indexBuffer.indexType, 0L, end - start);
		} finally {
			// The same VAO can be used by a normal draw later in this batch.
			// GlStateTracker restores the incoming buffer bindings after the pass.
			MATRIX.toggleAttributeArray(false);
			setDivisor(0);
			attributes.apply();
			array.materialProperties.vertexAttributeState.apply();
		}
	}

	// Minecraft can request a 3.2 context even on a recent GPU. The mappings
	// only use core 3.3 divisors, so check the 3.2 extension separately.
	private static void setDivisor(int divisor) {
		if (GlStateTracker.supportVertexAttributeDivisor()) {
			MATRIX.setAttributeDivisor(divisor);
		} else {
			for (int i = 0; i < MATRIX.span; i++) {
				ARBInstancedArrays.glVertexAttribDivisorARB(MATRIX.location + i, divisor);
			}
		}
	}

	public void close() {
		if (buffer != 0) {
			GL33.glDeleteBuffers(buffer);
			buffer = 0;
		}
	}
}
