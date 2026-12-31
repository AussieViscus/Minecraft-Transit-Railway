package org.mtr.mixin.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.render.SignalModelRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = GraphicsHolder.class, remap = false)
public abstract class SignalModelRendererMixin implements SignalModelRenderer {
	@Shadow @Final PoseStack matrixStack;
	@Shadow @Final MultiBufferSource vertexConsumerProvider;

	@Override
	public void mtr$drawSignal(BlockState state, int light, int overlay) {
		Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state.data, matrixStack, vertexConsumerProvider, light, overlay);
	}
}
