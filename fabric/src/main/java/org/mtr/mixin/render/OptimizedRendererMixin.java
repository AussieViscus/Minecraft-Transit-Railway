package org.mtr.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mtr.mapping.holder.Matrix4f;
import org.mtr.mapping.holder.OverlayTexture;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mapping.render.batch.BatchManager;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mod.render.FrameBatches;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;

/** One independent matrix snapshot per placement until every draw has consumed it. */
@Mixin(value = OptimizedRenderer.class, remap = false)
public abstract class OptimizedRendererMixin implements FrameBatches {

	@Shadow
	@Final
	private BatchManager batchManager;
	@Unique
	private static final int MTR_MAX_SNAPSHOTS = 8192;
	@Unique
	private final ArrayList<Matrix4f> mtr$matrices = new ArrayList<>();
	@Unique
	private final ArrayList<VertexAttributeState> mtr$attributes = new ArrayList<>();
	@Unique
	private int mtr$next = -1;

	@Override
	public void mtr$finishFrame(boolean renderTranslucent) {
		final BatchManagerAccessor batches = (BatchManagerAccessor) (Object) batchManager;
		if (!renderTranslucent) {
			// drawAll(false) intentionally leaves the translucent batch queued.
			// A hidden world layer has no second pass. Do not accumulate all
			// its past placements or replay them when the setting is restored.
			batches.mtr$getTranslucentBatches().clear();
		}
		// Only the main renderer opts into reuse. Never recycle a snapshot
		// when shaders were unavailable and drawAll left a batch pending.
		if (batches.mtr$getOpaqueBatches().isEmpty() && batches.mtr$getCutoutBatches().isEmpty() && batches.mtr$getTranslucentBatches().isEmpty()) {
			mtr$next = 0;
		}
	}

	@WrapOperation(method = "queue", at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/render/tool/Utilities;copy(Lorg/mtr/mapping/holder/Matrix4f;)Lorg/mtr/mapping/holder/Matrix4f;"), require = 0)
	private Matrix4f mtr$copyPlacement(Matrix4f source, Operation<Matrix4f> original) {
		if (mtr$next < 0 || mtr$next >= MTR_MAX_SNAPSHOTS) {
			return original.call(source);
		}
		if (mtr$next == mtr$matrices.size()) {
			mtr$matrices.add(original.call(source));
			mtr$attributes.add(null);
		} else {
			mtr$matrices.get(mtr$next).data.set(source.data);
		}
		return mtr$matrices.get(mtr$next++);
	}

	@WrapOperation(method = "queue", at = @At(value = "NEW", target = "org/mtr/mapping/render/vertex/VertexAttributeState"), require = 0)
	private VertexAttributeState mtr$placementAttributes(int color, int light, Matrix4f matrix, Operation<VertexAttributeState> original) {
		final int index = mtr$next - 1;
		if (index < 0 || matrix != mtr$matrices.get(index)) {
			return original.call(color, light, matrix);
		}
		final VertexAttributeState previous = mtr$attributes.get(index);
		if (previous != null && previous.color == color && previous.lightmapUV == Utilities.exchangeLightmapUVBits(light) &&
				previous.overlayUV == Utilities.exchangeLightmapUVBits(OverlayTexture.getDefaultUvMapped())) {
			return previous;
		}
		final VertexAttributeState current = original.call(color, light, matrix);
		mtr$attributes.set(index, current);
		return current;
	}
}
