package org.mtr.mixin.render;

import org.mtr.mapping.render.shader.ShaderManager;
import org.mtr.mod.Keys;
import org.mtr.mod.client.CustomResourceLoader;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** The bundled renderer calls reloadShaders for every individual model upload. */
@Mixin(value = ShaderManager.class, remap = false)
public abstract class ShaderManagerMixin {

	@Shadow
	@Final
	private Map<String, ?> shaders;

	@Unique
	private long mtr$loadedGeneration = -1;

	// Keep the renderer's GL state capture and restore around each upload.
	// Retry incomplete compilations. The three programs are cutout, translucent
	// and glowing cutout, all sourced exclusively from the resource manager.
	@Inject(method = "reloadShaders", at = @At("HEAD"), cancellable = true)
	private void mtr$reusePrograms(CallbackInfo callback) {
		if (!Keys.DEBUG && mtr$loadedGeneration == CustomResourceLoader.getResourceGeneration() && shaders.size() == 3) {
			callback.cancel();
		}
	}

	@Inject(method = "reloadShaders", at = @At("RETURN"))
	private void mtr$recordReload(CallbackInfo callback) {
		mtr$loadedGeneration = CustomResourceLoader.getResourceGeneration();
	}
}
