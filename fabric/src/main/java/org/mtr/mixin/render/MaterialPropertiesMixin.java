package org.mtr.mixin.render;

import org.mtr.mapping.render.batch.MaterialProperties;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/** Reuse the original hash for materials with immutable vertex defaults. */
@Mixin(value = MaterialProperties.class, remap = false)
public abstract class MaterialPropertiesMixin {

	@Shadow
	@Final
	public VertexAttributeState vertexAttributeState;
	@Unique
	@Nullable
	private Integer mtr$materialHash;

	@Inject(method = "hashCode", at = @At("HEAD"), cancellable = true)
	private void mtr$reuseHash(CallbackInfoReturnable<Integer> callback) {
		if (mtr$materialHash != null) {
			callback.setReturnValue(mtr$materialHash);
		}
	}

	@Inject(method = "hashCode", at = @At("RETURN"))
	private void mtr$rememberHash(CallbackInfoReturnable<Integer> callback) {
		// The renderer hashes both the material and its default attributes
		// for every mesh submission. Never memoize mutable matrices or vectors.
		if (vertexAttributeState != null && vertexAttributeState.matrix4f == null && vertexAttributeState.normal == null && vertexAttributeState.position == null) {
			mtr$materialHash = callback.getReturnValue();
		}
	}

	@Inject(method = "setTexture", at = @At("HEAD"))
	private void mtr$resetHash(CallbackInfo callback) {
		mtr$materialHash = null;
	}
}
