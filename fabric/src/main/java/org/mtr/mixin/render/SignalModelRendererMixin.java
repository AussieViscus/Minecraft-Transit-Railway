package org.mtr.mixin.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.render.SignalModelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = GraphicsHolder.class, remap = false)
public abstract class SignalModelRendererMixin implements SignalModelRenderer {
	@Shadow @Final MatrixStack matrixStack;
	@Shadow @Final VertexConsumerProvider vertexConsumerProvider;

	@Override
	public void mtr$drawSignal(BlockState state, int light, int overlay) {
		MinecraftClient.getInstance().getBlockRenderManager().renderBlockAsEntity(state.data, matrixStack, vertexConsumerProvider, light, overlay);
	}
}
