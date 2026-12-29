package org.mtr.mixin.render;

import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.render.model.RawModel;
import org.mtr.mod.resource.VehicleMesh;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Split the bundled renderer's fromObjModels sequence at the GL boundary. */
@Mixin(value = OptimizedModel.ObjModel.class, remap = false)
public abstract class ObjModelMixin implements VehicleMesh {

	@Shadow
	@Final
	private RawModel rawModel;

	@Override
	public int mtr$countFaces() {
		final int[] count = {0};
		rawModel.iterateRawMeshList(mesh -> count[0] += mesh.faces.size());
		return count[0];
	}

	@Override
	public void mtr$prepareGeometry() {
		rawModel.generateNormals();
		rawModel.distinct();
		rawModel.iterateRawMeshList(mesh -> {
			if (mesh.hasFaces() && (Object) mesh instanceof VehicleMesh.Part) {
				((VehicleMesh.Part) (Object) mesh).mtr$prepareUpload();
			}
		});
	}

	@Override
	public OptimizedModel mtr$uploadGeometry() {
		return new OptimizedModel(rawModel.upload(OptimizedModelAccessor.mtr$getDefaultMapping()));
	}
}
