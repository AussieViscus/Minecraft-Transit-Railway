package org.mtr.mixin.render;

import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.vertex.VertexAttributeMapping;
import org.mtr.mod.render.RailInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(value = OptimizedModel.class, remap = false)
public interface OptimizedModelAccessor extends RailInstances.Model {

	@Override
	@Accessor("uploadedParts")
	List<VertexArray> mtr$getUploadedParts();

	@Accessor("DEFAULT_MAPPING")
	static VertexAttributeMapping mtr$getDefaultMapping() {
		throw new AssertionError();
	}
}
