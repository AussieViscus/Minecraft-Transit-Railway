package org.mtr.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mapping.render.vertex.VertexAttributeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;

/** Scratch storage for the bundled renderer's synchronous vertex attribute uploads. */
@Mixin(value = VertexAttributeState.class, remap = false)
public abstract class VertexAttributeStateMixin {

	@Unique
	private static final VertexAttributeType[] mtr$attributes = VertexAttributeType.values();
	@Unique
	private static final ThreadLocal<ByteBuffer> mtr$bytes = ThreadLocal.withInitial(() -> ByteBuffer.allocate(16 * Float.BYTES));
	@Unique
	private static final ThreadLocal<FloatBuffer> mtr$matrix = ThreadLocal.withInitial(() -> mtr$bytes.get().asFloatBuffer());

	@WrapOperation(method = "apply", at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/render/vertex/VertexAttributeType;values()[Lorg/mtr/mapping/render/vertex/VertexAttributeType;"), require = 0)
	private VertexAttributeType[] mtr$attributeOrder(Operation<VertexAttributeType[]> original) {
		return mtr$attributes;
	}

	// Utilities.store writes all sixteen entries by index. The four GL calls
	// consume them immediately, before the next draw can reuse this buffer.
	@WrapOperation(method = "apply", at = @At(value = "INVOKE", target = "Ljava/nio/ByteBuffer;allocate(I)Ljava/nio/ByteBuffer;"), require = 0)
	private ByteBuffer mtr$matrixBytes(int size, Operation<ByteBuffer> original) {
		return size == 16 * Float.BYTES ? mtr$bytes.get() : original.call(size);
	}

	@WrapOperation(method = "apply", at = @At(value = "INVOKE", target = "Ljava/nio/ByteBuffer;asFloatBuffer()Ljava/nio/FloatBuffer;"), require = 0)
	private FloatBuffer mtr$matrixFloats(ByteBuffer buffer, Operation<FloatBuffer> original) {
		return buffer == mtr$bytes.get() ? mtr$matrix.get() : original.call(buffer);
	}
}
