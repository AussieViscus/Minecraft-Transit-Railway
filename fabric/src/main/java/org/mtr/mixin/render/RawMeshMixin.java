package org.mtr.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mtr.mapping.render.model.RawMesh;
import org.mtr.mod.resource.VehicleMesh;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Move the final deduplication pass ahead of upload for prepared meshes only. */
@Mixin(value = RawMesh.class, remap = false)
public abstract class RawMeshMixin implements VehicleMesh.Part {

	@Unique
	private boolean mtr$prepared;

	@Shadow
	public abstract void validateVertexIndex();

	@Shadow
	public abstract void distinct();

	@Override
	public void mtr$prepareUpload() {
		// This second pass can reorder triangles. Run it exactly once in
		// the original order even when the first pass removed no vertices.
		validateVertexIndex();
		distinct();
		mtr$prepared = true;
	}

	@WrapOperation(method = "upload(Lorg/mtr/mapping/render/model/Mesh;Lorg/mtr/mapping/render/vertex/VertexAttributeMapping;)V",
			at = @At(value = "INVOKE", target = "Lorg/mtr/mapping/render/model/RawMesh;distinct()V"))
	private void mtr$usePreparedMesh(RawMesh mesh, Operation<Void> original) {
		if (mtr$prepared) {
			mtr$prepared = false;
		} else {
			original.call(mesh);
		}
	}
}
