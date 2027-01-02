package org.mtr.mixin.sound;

import org.mtr.core.operation.DataRequest;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.mod.packet.PacketRequestData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Extend live vehicle updates for nearby motors. Keep the original view
 * distance for the much larger station, depot, platform and track queries. */
@Mixin(value = DataRequest.class, remap = false)
public abstract class VehicleSoundRangeMixin {

	@Unique private long mtr$vehicleSoundDistance;

	@Inject(method = "<init>(Lorg/mtr/core/serializer/ReaderBase;)V", at = @At("RETURN"))
	private void mtr$readVehicleSoundDistance(ReaderBase reader, CallbackInfo callback) {
		mtr$vehicleSoundDistance = reader.getLong(PacketRequestData.VEHICLE_SOUND_DISTANCE, 0);
	}

	@ModifyArg(method = "getData", at = @At(value = "INVOKE", target = "Lorg/mtr/core/data/Client;setPositionAndUpdateRadius(Lorg/mtr/core/data/Position;J)V"), index = 1)
	private long mtr$includeAudibleVehicles(long radius) {
		return PacketRequestData.trackingRadius(radius, mtr$vehicleSoundDistance);
	}
}
