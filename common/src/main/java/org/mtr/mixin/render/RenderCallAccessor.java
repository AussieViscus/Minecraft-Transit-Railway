package org.mtr.mixin.render;

import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.vertex.VertexAttributeState;
import org.mtr.mod.render.RailInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "org.mtr.mapping.render.batch.BatchManager$RenderCall", remap = false)
public interface RenderCallAccessor extends RailInstances.Call {

	@Override
	@Accessor("vertexArray")
	VertexArray mtr$getVertexArray();

	@Override
	@Accessor("vertexAttributeState")
	VertexAttributeState mtr$getAttributes();
}
