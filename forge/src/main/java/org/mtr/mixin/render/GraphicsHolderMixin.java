package org.mtr.mixin.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.overhead.OverheadMesh;
import org.mtr.mod.render.WorldBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = GraphicsHolder.class, remap = false)
public abstract class GraphicsHolderMixin implements WorldBuffer {

	@Shadow @Final PoseStack matrixStack;
	@Shadow VertexConsumer vertexConsumer;

	@Override
	public Matrix4f mtr$positionMatrix() {
		return matrixStack == null ? null : matrixStack.last().pose();
	}

	@Override
	public OverheadMesh.Sink mtr$overheadSink(int light) {
		if (matrixStack == null || vertexConsumer == null || vertexConsumer.getClass() != BufferBuilder.class) return null;
		final PoseStack.Pose entry = matrixStack.last();
		return WorldBuffer.sink(vertexConsumer::vertex, entry.pose(), entry.normal(), OverlayTexture.NO_OVERLAY, light);
	}
}
