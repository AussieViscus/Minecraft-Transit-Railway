package org.mtr.mixin.render;

import org.mtr.mapping.render.batch.BatchManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(value = BatchManager.class, remap = false)
public interface BatchManagerAccessor {

	@Accessor("opaqueBatches")
	Map<?, ?> mtr$getOpaqueBatches();

	@Accessor("cutoutBatches")
	Map<?, ?> mtr$getCutoutBatches();

	@Accessor("translucentBatches")
	Map<?, ?> mtr$getTranslucentBatches();
}
