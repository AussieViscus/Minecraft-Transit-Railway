package org.mtr.mod.data;

import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.client.Oscillation;
import org.mtr.mod.client.ScrollingText;
import org.mtr.mod.render.DoorwayCache;
import org.mtr.mod.resource.DoorAnimationType;
import org.mtr.mod.resource.Interpolation;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.sound.HcmtSpeedHold;
import org.mtr.mod.sound.HornMix;
import org.mtr.mod.sound.VehicleSoundBase;
import org.mtr.mod.structure.HcmtDoors;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.function.Supplier;

public final class PersistentVehicleData {

	private static final double CORRECTION_TIME_MILLIS = 500;
	private static final double MAX_CRUISE_CORRECTION = 0.05;

	private double smoothedRailProgress;
	private double railProgressSmoothingAdjustment;
	private double doorValue;
	private double oldDoorValue;
	private double nextAnnouncementRailProgress;
	private int doorCooldown;
	private int overrideDoorMultiplier;

	public final boolean[] rayTracing;
	public final double[] longestDimensions;
	public final VLineDisplayState vLineDisplayState = new VLineDisplayState();
	public final CabDisplayState cabDisplayState = new CabDisplayState();
	private final EnumMap<MetroDisplay.Stock, MetroDisplay> metroDisplays = new EnumMap<>(MetroDisplay.Stock.class);
	private final TransportMode transportMode;
	private final ObjectImmutableList<VehicleCar> cars;
	@Nullable
	private final HcmtSpeedHold hcmtSpeedHold;
	public final HornMix hornMix = new HornMix();
	private final VehicleSoundBase[] carSounds;
	private final VehicleResource[] soundModels;
	private final ObjectArrayList<ObjectArrayList<ScrollingText>> scrollingTexts = new ObjectArrayList<>();
	private final ObjectArrayList<Oscillation> oscillations = new ObjectArrayList<>();
	private final ObjectArrayList<DoorwayCache> doorwayCaches = new ObjectArrayList<>();
	private static final int DOOR_VARIANTS = 2 * DoorAnimationType.values().length;
	private final Long2ObjectOpenHashMap<DoorMovementInterpolation[]> doorMovementInterpolations = new Long2ObjectOpenHashMap<>();

	public PersistentVehicleData(ObjectImmutableList<VehicleCar> immutableVehicleCars, TransportMode transportMode) {
		cars = immutableVehicleCars;
		carSounds = new VehicleSoundBase[cars.size()];
		soundModels = new VehicleResource[cars.size()];
		rayTracing = new boolean[immutableVehicleCars.size()];
		longestDimensions = new double[immutableVehicleCars.size()];
		for (int i = 0; i < immutableVehicleCars.size(); i++) {
			longestDimensions[i] = Math.max(immutableVehicleCars.get(i).getLength(), immutableVehicleCars.get(i).getWidth());
		}
		this.transportMode = transportMode;
		hcmtSpeedHold = transportMode == TransportMode.TRAIN && HcmtDoors.accepts(immutableVehicleCars) ? new HcmtSpeedHold() : null;
	}

	// A reused simulation ID must not keep another consist's sound players or cab dimensions.
	boolean matches(ObjectImmutableList<VehicleCar> newCars, TransportMode mode) {
		if (transportMode != mode || cars.size() != newCars.size()) return false;
		for (int i = 0; i < cars.size(); i++) {
			final VehicleCar car = cars.get(i);
			final VehicleCar replacement = newCars.get(i);
			if (!car.getVehicleId().equals(replacement.getVehicleId()) || car.getLength() != replacement.getLength() || car.getWidth() != replacement.getWidth()) return false;
		}
		return true;
	}

	/**
	 * Captures the rail progress difference of an incoming vehicle update. This will be used for smoothing out animations.
	 *
	 * @param newRailProgress    the rail progress coming from the server
	 * @param totalVehicleLength the total length of this vehicle
	 */
	public void update(double newRailProgress, double totalVehicleLength) {
		railProgressSmoothingAdjustment = newRailProgress - smoothedRailProgress;
		if (Math.abs(railProgressSmoothingAdjustment) > totalVehicleLength - 1) {
			railProgressSmoothingAdjustment = 0;
		}
	}

	public double getSmoothedRailProgress(double railProgress, double adjustmentAmount) {
		if (railProgressSmoothingAdjustment > 0) {
			railProgressSmoothingAdjustment = Math.max(railProgressSmoothingAdjustment - adjustmentAmount, 0);
		} else if (railProgressSmoothingAdjustment < 0) {
			railProgressSmoothingAdjustment = Math.min(railProgressSmoothingAdjustment + adjustmentAmount, 0);
		}
		smoothedRailProgress = railProgress - railProgressSmoothingAdjustment;
		return smoothedRailProgress;
	}

	double getSmoothedRailProgress(double railProgress, double speed, VehicleExtraData data, long millisElapsed) {
		if (transportMode != TransportMode.TRAIN) {
			return getSmoothedRailProgress(railProgress, doorValue > 0 ? 0 : millisElapsed * (speed == 0 ? Integer.MAX_VALUE : speed / 10));
		}
		final double error = Math.abs(railProgressSmoothingAdjustment);
		if (error == 0 || millisElapsed == 0) {
			return getSmoothedRailProgress(railProgress, 0);
		}

		// update() rebases the offset at the packet position, so this distance
		// includes only the movement since that packet or the last frame.
		final double previousProgress = smoothedRailProgress + railProgressSmoothingAdjustment;
		final double distance = railProgress - previousProgress;
		final double stoppingPoint = data.getStoppingPoint();
		if (distance < 0 || doorValue > 0 || railProgress > stoppingPoint || speed == 0 && railProgress != stoppingPoint) {
			return getSmoothedRailProgress(railProgress, error);
		}

		// Ease small corrections over time. As the train approaches the stop,
		// shrink the offset in proportion to the remaining distance so the
		// displayed nose cannot run past the stop, even after a late update.
		final double correction = Math.min(distance * MAX_CRUISE_CORRECTION, error * (1 - Math.exp(-millisElapsed / CORRECTION_TIME_MILLIS)));
		final double remaining = stoppingPoint - previousProgress;
		double approach = remaining > 0 ? error * distance / remaining : error;
		if (railProgressSmoothingAdjustment > 0 && approach > correction && data.getDeceleration() > 0) {
			// A stop packet can arrive while the displayed train is still short.
			// Limit catch-up to the braking speed for the distance left on screen.
			final double brakingSpeed = data.getPerformance().brakingSpeed(stoppingPoint - smoothedRailProgress);
			approach = Math.min(approach, brakingSpeed * millisElapsed - distance);
		}
		return getSmoothedRailProgress(railProgress, Math.max(correction, approach));
	}

	private HcmtTrip hcmtTrip;
	private HcmtTrip xt2Trip;

	public HcmtTrip getXt2Trip() {
		if (xt2Trip == null) {
			xt2Trip = new HcmtTrip(true);
		}
		return xt2Trip;
	}

	public HcmtTrip getHcmtTrip() {
		if (hcmtTrip == null) {
			hcmtTrip = new HcmtTrip();
		}
		return hcmtTrip;
	}

	public MetroDisplay getMetroDisplay(MetroDisplay.Stock stock) {
		return metroDisplays.computeIfAbsent(stock, MetroDisplay::new);
	}

	public ObjectArrayList<ScrollingText> getScrollingText(int carNumber) {
		return getElement(scrollingTexts, carNumber, ObjectArrayList::new);
	}

	public Oscillation getOscillation(int carNumber) {
		return getElement(oscillations, carNumber, () -> new Oscillation(transportMode));
	}

	public void tick(double railProgress, long millisElapsed, VehicleExtraData vehicleExtraData) {
		oldDoorValue = doorValue;
		doorValue = Utilities.clamp(doorValue + (double) (millisElapsed * getAdjustedDoorMultiplier(vehicleExtraData)) / Vehicle.DOOR_MOVE_TIME, 0, 1);
		if (checkCanOpenDoors()) {
			doorCooldown--;
		} else {
			overrideDoorMultiplier = 0;
		}
		if (doorValue > 0) {
			doorCooldown = 2;
			nextAnnouncementRailProgress = railProgress + vehicleExtraData.getTotalVehicleLength() * 1.5;
		}
		oscillations.forEach(oscillation -> oscillation.tick(millisElapsed));
	}

	public double getDoorValue() {
		return doorValue;
	}

	public float getInterpolatedDoorValue(DoorAnimationType doorAnimationType, double doorZMultiplier, boolean flipped, double doorOverrideValue, boolean opening) {
		// Retain the same history per multiplier, animation and orientation.
		// Like Double.toString, doubleToLongBits distinguishes the signed
		// zeros and treats all NaNs alike, without formatting every door.
		final long key = Double.doubleToLongBits(doorZMultiplier);
		DoorMovementInterpolation[] variants = doorMovementInterpolations.get(key);
		if (variants == null) {
			variants = new DoorMovementInterpolation[DOOR_VARIANTS];
			doorMovementInterpolations.put(key, variants);
		}
		final int index = 2 * doorAnimationType.ordinal() + (flipped ? 1 : 0);
		final double value = doorAnimationType.getDoorAnimationZ(doorZMultiplier, flipped, doorValue, opening);
		if (variants[index] == null) {
			variants[index] = new DoorMovementInterpolation();
		}
		final float interpolatedDoorValue = variants[index].setAndGet(value, opening);

		final float newDoorOverrideValue = (float) (doorOverrideValue * doorZMultiplier) * (flipped ? -1 : 1);
		return Math.abs(newDoorOverrideValue) > Math.abs(interpolatedDoorValue) ? newDoorOverrideValue : interpolatedDoorValue;
	}

	public boolean checkCanOpenDoors() {
		return doorCooldown > 0;
	}

	/**
	 * Get the actual door value, including any overridden value, for example when debugging a train from the Resource Pack Creator.
	 */
	public int getAdjustedDoorMultiplier(VehicleExtraData vehicleExtraData) {
		return overrideDoorMultiplier != 0 ? overrideDoorMultiplier : vehicleExtraData.getDoorMultiplier();
	}

	/**
	 * Override the door value, for example when debugging a train from the Resource Pack Creator. This must be called every tick.
	 *
	 * @param overrideDoorMultiplier {@code 1} for open and {@code -1} for close
	 */
	public void overrideDoorMultiplier(int overrideDoorMultiplier) {
		this.overrideDoorMultiplier = overrideDoorMultiplier;
	}

	public boolean canAnnounce(double oldRailProgress, double railProgress) {
		return oldRailProgress < nextAnnouncementRailProgress && railProgress >= nextAnnouncementRailProgress;
	}

	void updateSpeedHold(long millis, VehicleExtraData data, boolean onRoute, double progress, double speed, double oldSpeed) {
		if (hcmtSpeedHold != null) {
			hcmtSpeedHold.update(millis, data, onRoute, progress, speed, oldSpeed);
		}
	}

	public void playMotorSound(VehicleResource vehicleResource, int carNumber, BlockPos bogiePosition, float speed, float speedChange, float acceleration, boolean isOnRoute) {
		getVehicleSoundBase(vehicleResource, carNumber).playMotorSound(bogiePosition, speed, speedChange, acceleration, isOnRoute,
				hcmtSpeedHold, hornMix);
	}

	public void playDoorSound(VehicleResource vehicleResource, int carNumber, BlockPos vehiclePosition) {
		playDoorSound(vehicleResource, carNumber, vehiclePosition, false);
	}

	public void playDoorSound(VehicleResource vehicleResource, int carNumber, BlockPos vehiclePosition, boolean audioOnly) {
		if (doorValue != oldDoorValue) getVehicleSoundBase(vehicleResource, carNumber).playDoorSound(vehiclePosition, doorValue, oldDoorValue, audioOnly);
	}

	private VehicleSoundBase getVehicleSoundBase(VehicleResource vehicleResource, int carNumber) {
		// The first audible car need not be the first car in the train.
		// Recreate just its own sound player after a resource pack reload.
		if (soundModels[carNumber] != vehicleResource) {
			if (carSounds[carNumber] != null) carSounds[carNumber].dispose();
			carSounds[carNumber] = vehicleResource.createVehicleSoundBase.get();
			soundModels[carNumber] = vehicleResource;
		}
		return carSounds[carNumber];
	}

	public void dispose() {
		doorwayCaches.clear();
		for (VehicleSoundBase sounds : carSounds) {
			if (sounds != null) sounds.dispose();
		}
	}

	public DoorwayCache getDoorwayCache(int carNumber) {
		return getElement(doorwayCaches, carNumber, DoorwayCache::new);
	}

	private static <T> T getElement(ObjectArrayList<T> list, int index, Supplier<T> supplier) {
		while (list.size() <= index) {
			list.add(supplier.get());
		}
		return list.get(index);
	}

	private static class DoorMovementInterpolation {

		private boolean opening;
		private final Interpolation interpolation;

		private DoorMovementInterpolation() {
			this.interpolation = new Interpolation(500);
		}

		private float setAndGet(double value, boolean opening) {
			interpolation.setValue(value, this.opening != opening);
			this.opening = opening;
			return (float) interpolation.getValue();
		}
	}
}
