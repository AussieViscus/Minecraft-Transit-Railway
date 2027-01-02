package org.mtr.mod.sound;

import org.mtr.mapping.holder.BlockPos;

import javax.annotation.Nullable;

public abstract class VehicleSoundBase {

	public abstract void playMotorSound(BlockPos blockPos, float speed, float speedChange, float acceleration, boolean isOnRoute);

	public void playMotorSound(BlockPos blockPos, float speed, float speedChange, float acceleration, boolean isOnRoute, @Nullable HcmtSpeedHold hold, @Nullable HornMix hornMix) {
		playMotorSound(blockPos, speed, speedChange, acceleration, isOnRoute);
	}

	public final void playDoorSound(BlockPos blockPos, double doorValue, double oldDoorValue) {
		playDoorSound(blockPos, doorValue, oldDoorValue, false);
	}

	/** An audio-only car has no rendered doorways. Only explicitly ranged
	 * door events can use the simulated door transition in that case. */
	public final void playDoorSound(BlockPos blockPos, double doorValue, double oldDoorValue, boolean audioOnly) {
		if (doorValue > 0 && oldDoorValue == 0 && (!audioOnly || hasDoorRange(true))) {
			playDoorSound(blockPos, true);
		}
		if (doorValue < getDoorCloseSoundTime() && oldDoorValue >= getDoorCloseSoundTime() && (!audioOnly || hasDoorRange(false))) {
			playDoorSound(blockPos, false);
		}
	}

	protected boolean hasDoorRange(boolean open) {
		return false;
	}

	public abstract void dispose();

	protected abstract void playDoorSound(BlockPos blockPos, boolean isOpen);

	protected abstract double getDoorCloseSoundTime();
}
