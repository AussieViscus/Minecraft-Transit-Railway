package org.mtr.mixin.compat;

import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.screen.SidingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keeps MAGIC's legacy speed label consistent with the train siding speed control. */
@Mixin(value = TextHelper.class, remap = false)
public abstract class MagicSidingSpeedLabelMixin {

	@ModifyVariable(method = "translatable", at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private static String mtr$useTrainSpeedLabel(String key) {
		if (!"gui.mtr.max_manual_speed".equals(key)) {
			return key;
		}

		final MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.data == null) {
			return key;
		}
		final Screen screen = client.getCurrentScreenMapped();
		return screen != null && screen.data instanceof SidingScreen && ((SidingScreen) screen.data).isTrainSiding() ? "gui.mtr.max_train_speed" : key;
	}
}
