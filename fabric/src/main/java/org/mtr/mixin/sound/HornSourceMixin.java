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

@Mixin(net.minecraft.client.sound.Source.class)
public abstract class HornSourceMixin implements HornSource {

	@Shadow @Final private int pointer;
	@Unique private HornLoop mtr$loop;

	@Override
	public void mtr$prepareHorn(HornLoop loop) {
		mtr$loop = loop;
	}

	@Override
	public void mtr$updateHorn(HornLoop loop) {
		if (mtr$loop == loop) loop.apply(pointer);
	}

	@ModifyArg(method = "setBuffer", at = @At(value = "INVOKE", target = "Ljava/util/OptionalInt;ifPresent(Ljava/util/function/IntConsumer;)V", remap = false))
	private IntConsumer mtr$attachHorn(IntConsumer attach) {
		return mtr$loop == null ? attach : mtr$loop.attach(pointer, attach);
	}
}
