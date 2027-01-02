package org.mtr.mixin.sound;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess.ChannelHandle;
import org.mtr.mod.sound.AudibleSound;
import org.mtr.mod.sound.HornLoop;
import org.mtr.mod.sound.HornMix;
import org.mtr.mod.sound.HornSource;
import org.mtr.mod.sound.TrainHornSound;
import org.mtr.mod.sound.VehicleLoopingSoundInstance;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(net.minecraft.client.sounds.SoundEngine.class)
public abstract class HornEngineMixin {

	@Shadow @Final private Map<SoundInstance, ChannelHandle> instanceToChannel;

	@Shadow
	private float calculateVolume(SoundInstance sound) {
		throw new AssertionError();
	}

	// Match Fabric's per-instance attenuation before subtitles and OpenAL.
	@ModifyVariable(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("STORE"), ordinal = 1)
	private float mtr$trainSoundDistance(float radius, SoundInstance sound) {
		return AudibleSound.radius(sound, radius);
	}

	// Queue before the asynchronous buffer is attached. The channel handle
	// discards later key changes safely if the sound has already been stopped.
	@Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/ChannelAccess$ChannelHandle;execute(Ljava/util/function/Consumer;)V", ordinal = 0))
	private void mtr$bindHorn(SoundInstance sound, CallbackInfo callback) {
		if (!(sound instanceof TrainHornSound)) return;
		final TrainHornSound horn = (TrainHornSound) sound;
		// Queue the emitting train's motor levels before the first horn buffer.
		// Waiting for the next sound tick can mask the attack of a short tap.
		final HornMix mix = horn.startMix();
		if (mix != null) instanceToChannel.forEach((other, motor) -> {
			if (other instanceof VehicleLoopingSoundInstance && ((VehicleLoopingSoundInstance) other).applyMix(mix)) {
				final float volume = calculateVolume(other);
				motor.execute(channel -> channel.setVolume(volume));
			}
		});
		final HornLoop loop = horn.getLoop();
		final ChannelHandle handle = instanceToChannel.get(sound);
		if (loop == null || handle == null) return;
		handle.execute(channel -> ((HornSource) (Object) channel).mtr$prepareHorn(loop));
		loop.bind(() -> handle.execute(channel -> ((HornSource) (Object) channel).mtr$updateHorn(loop)));
	}
}
