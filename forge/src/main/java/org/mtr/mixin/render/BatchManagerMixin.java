package org.mtr.mixin.render;

import org.mtr.mapping.render.batch.BatchManager;
import org.mtr.mod.render.RailInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.List;
import java.util.function.Consumer;

/** Keep the mappings' material and shader setup, including the original draw order. */
@Mixin(value = BatchManager.class, remap = false)
public abstract class BatchManagerMixin {

	@Redirect(method = "lambda$drawBatch$2", at = @At(value = "INVOKE", target = "Ljava/util/List;forEach(Ljava/util/function/Consumer;)V"), require = 0)
	private static void mtr$drawRails(List<RailInstances.Call> calls, Consumer<RailInstances.Call> draw) {
		if (!RailInstances.draw(calls, draw)) {
			calls.forEach(draw);
		}
	}
}
