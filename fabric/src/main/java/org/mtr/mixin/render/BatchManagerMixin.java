package org.mtr.mixin.render;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.mtr.mapping.render.batch.BatchManager;
import org.mtr.mod.render.RailInstances;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Consumer;

/** Keep the mappings' material and shader setup, including the original draw order. */
@Mixin(value = BatchManager.class, remap = false)
public abstract class BatchManagerMixin {

	@WrapOperation(method = "lambda$drawBatch$2", at = @At(value = "INVOKE", target = "Ljava/util/List;forEach(Ljava/util/function/Consumer;)V"), require = 0)
	private static void mtr$drawRails(List<RailInstances.Call> calls, Consumer<RailInstances.Call> draw, Operation<Void> original) {
		if (!RailInstances.draw(calls, draw)) {
			original.call(calls, draw);
		}
	}
}
