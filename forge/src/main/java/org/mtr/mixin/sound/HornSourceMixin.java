package org.mtr.mixin.sound;

import org.mtr.mod.sound.HornLoop;
import org.mtr.mod.sound.HornSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.IntConsumer;

@Mixin(com.mojang.blaze3d.audio.Channel.class)
public abstract class HornSourceMixin implements HornSource {

	@Shadow @Final private int source;
	@Unique private HornLoop mtr$loop;

	@Override
	public void mtr$prepareHorn(HornLoop loop) {
		mtr$loop = loop;
	}

	@Override
	public void mtr$updateHorn(HornLoop loop) {
		if (mtr$loop == loop) loop.apply(source);
	}

	@ModifyArg(method = "attachStaticBuffer", at = @At(value = "INVOKE", target = "Ljava/util/OptionalInt;ifPresent(Ljava/util/function/IntConsumer;)V", remap = false))
	private IntConsumer mtr$attachHorn(IntConsumer attach) {
		return mtr$loop == null ? attach : mtr$loop.attach(source, attach);
	}
}
