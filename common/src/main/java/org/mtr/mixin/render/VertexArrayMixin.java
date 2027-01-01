package org.mtr.mixin.render;

import org.mtr.mapping.render.model.Mesh;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.vertex.VertexAttributeMapping;
import org.mtr.mod.render.RailInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import javax.annotation.Nullable;

/**
 * RawModel uploads a fresh Mesh for each owning vertex array. Deleting the
 * VAO alone leaves both buffer objects allocated. The material-only copy
 * constructor reuses the VAO and does not own another mesh.
 */
@Mixin(value = VertexArray.class, remap = false)
public abstract class VertexArrayMixin implements RailInstances.Part {

	@Shadow
	private int id;

	@Unique
	@Nullable
	private Mesh mtr$mesh;

	@Unique
	@Nullable
	private RailInstances mtr$instances;

	@Override
	public void mtr$enableInstancing() {
		if (mtr$mesh != null && mtr$instances == null) mtr$instances = new RailInstances();
	}

	@Override
	@Nullable
	public RailInstances mtr$getInstances() {
		return mtr$instances;
	}

	@Inject(method = "<init>(Lorg/mtr/mapping/render/model/Mesh;Lorg/mtr/mapping/render/vertex/VertexAttributeMapping;)V", at = @At("RETURN"))
	private void mtr$ownMesh(Mesh mesh, VertexAttributeMapping mapping, CallbackInfo callback) {
		mtr$mesh = mesh;
	}

	@Inject(method = "close", at = @At("RETURN"))
	private void mtr$releaseMesh(CallbackInfo callback) {
		// An off-thread close defers itself to the render thread. Only the
		// call that actually deleted the array has reset its ID to zero.
		if (id == 0 && mtr$mesh != null) {
			if (mtr$instances != null) {
				mtr$instances.close();
				mtr$instances = null;
			}
			mtr$mesh.close();
			mtr$mesh = null;
		}
	}
}
