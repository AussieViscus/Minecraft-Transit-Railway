package org.mtr.mixin.compat;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * MAGIC normalizes the same six coordinates twice per rail placement. Remember
 * only its last string conversion. The registry is still queried for every
 * placement, including edits, reversed rails and newly loaded tilt settings.
 */
@Pseudo
@Mixin(targets = "org.justnoone.jme.rail.MagicRailTiltRegistry", remap = false)
public abstract class MagicRailIdMixin {

	@Unique
	private static final ThreadLocal<String[]> mtr$lastRailId = ThreadLocal.withInitial(() -> new String[2]);

	@Inject(method = "normalizeRailId(Ljava/lang/String;)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 0)
	private static void mtr$reuseRailId(String id, CallbackInfoReturnable<String> callback) {
		final String[] last = mtr$lastRailId.get();
		if (id != null && id == last[0]) {
			callback.setReturnValue(last[1]);
		}
	}

	@Inject(method = "normalizeRailId(Ljava/lang/String;)Ljava/lang/String;", at = @At("RETURN"), require = 0)
	private static void mtr$rememberRailId(String id, CallbackInfoReturnable<String> callback) {
		final String[] last = mtr$lastRailId.get();
		last[0] = id;
		last[1] = callback.getReturnValue();
	}
}
