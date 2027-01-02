package org.mtr.mod.data;

import org.mtr.core.data.Siding;
import org.mtr.core.data.TrainPerformance;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.libraries.com.google.gson.Gson;
import org.mtr.libraries.com.google.gson.GsonBuilder;
import org.mtr.libraries.com.google.gson.JsonParseException;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

/** Only the editable settings travel with the cars. The destination owns its number, identity and track. */
public final class SidingTemplate {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final int NAME_LENGTH = 48;
	public final String name;
	public final TransportMode transportMode;
	private final String[] vehicleIds;
	private final int maxVehicles;
	private final double acceleration, deceleration, maxManualSpeed;
	private final double[] speedCurve;
	private final int delayedVehicleSpeedIncreasePercentage, delayedVehicleReduceDwellTimePercentage;
	private final boolean earlyVehicleIncreaseDwellTime;
	public final boolean cbtcEnabled;
	private final int manualToAutomaticTime;

	public SidingTemplate(String name, Siding source) {
		this.name = name.trim();
		transportMode = source.getTransportMode();
		vehicleIds = source.getVehicleCars().stream().map(VehicleCar::getVehicleId).toArray(String[]::new);
		// The core uses -1 for manual, 0 for unlimited and a positive count for scheduled vehicles.
		maxVehicles = source.getIsManual() ? -1 : (int) source.getMaxVehicles();
		acceleration = source.getAcceleration();
		deceleration = source.getDeceleration();
		speedCurve = source.getSpeedCurve();
		maxManualSpeed = source.getMaxManualSpeed();
		delayedVehicleSpeedIncreasePercentage = source.getDelayedVehicleSpeedIncreasePercentage();
		delayedVehicleReduceDwellTimePercentage = source.getDelayedVehicleReduceDwellTimePercentage();
		earlyVehicleIncreaseDwellTime = source.getEarlyVehicleIncreaseDwellTime();
		cbtcEnabled = source.isCbtcEnabled();
		manualToAutomaticTime = source.getManualToAutomaticTime();
	}

	/** Resolve IDs against the current resource packs so a changed or missing model cannot silently shorten a train. */
	public Resolved resolve(Function<String, VehicleCar> lookup) {
		final ObjectArrayList<VehicleCar> cars = new ObjectArrayList<>();
		for (final String id : vehicleIds) {
			final VehicleCar car = lookup.apply(id);
			if (car == null) break;
			cars.add(car);
		}
		return new Resolved(cars);
	}

	public final class Resolved {
		private final ObjectArrayList<VehicleCar> cars;
		public final boolean missingVehicle;
		public final double length;

		private Resolved(ObjectArrayList<VehicleCar> cars) {
			this.cars = cars;
			missingVehicle = cars.size() != vehicleIds.length;
			length = Siding.getTotalVehicleLength(cars);
		}

		public long requiredBlocks() {
			return (long) Math.ceil(length);
		}

		public boolean canApply(Siding target) {
			return target.getTransportMode() == transportMode && !missingVehicle && cars.size() <= transportMode.maxLength && length <= target.getRailLength();
		}

		public boolean apply(Siding target) {
			// setVehicleCars accepts a prefix when space runs out. Check the whole consist first.
			if (!canApply(target)) return false;
			target.setVehicleCars(cars);
			if (maxVehicles < 0) target.setIsManual(true);
			else if (maxVehicles == 0) target.setUnlimitedVehicles(true);
			else target.setMaxVehicles(maxVehicles);
			target.setAcceleration(acceleration);
			target.setDeceleration(deceleration);
			// An older template has no curve. Applying it restores constant rates.
			target.setSpeedCurve(speedCurve);
			target.setMaxManualSpeed(maxManualSpeed);
			target.setDelayedVehicleSpeedIncreasePercentage(delayedVehicleSpeedIncreasePercentage);
			target.setDelayedVehicleReduceDwellTimePercentage(delayedVehicleReduceDwellTimePercentage);
			target.setEarlyVehicleIncreaseDwellTime(earlyVehicleIncreaseDwellTime);
			target.setCbtcEnabled(cbtcEnabled);
			target.setManualToAutomaticTime(manualToAutomaticTime);
			return true;
		}
	}

	private boolean valid() {
		return name != null && !name.trim().isEmpty() && name.length() <= NAME_LENGTH && transportMode != null &&
				vehicleIds != null && Arrays.stream(vehicleIds).noneMatch(id -> id == null || id.isEmpty()) &&
				maxVehicles >= -1 && maxVehicles <= 999 && acceleration >= Siding.MIN_ACCELERATION && acceleration <= Siding.MAX_ACCELERATION &&
				deceleration >= Siding.MIN_ACCELERATION && deceleration <= Siding.MAX_ACCELERATION &&
				TrainPerformance.valid(speedCurve) &&
				delayedVehicleSpeedIncreasePercentage >= 0 && delayedVehicleSpeedIncreasePercentage <= 100 &&
				delayedVehicleReduceDwellTimePercentage >= 0 && delayedVehicleReduceDwellTimePercentage <= 100 &&
				Double.isFinite(maxManualSpeed) && maxManualSpeed >= 0 && manualToAutomaticTime >= 0;
	}

	public static List<SidingTemplate> read(Path file) throws IOException {
		if (Files.notExists(file)) return new ArrayList<>();
		try (final Reader reader = Files.newBufferedReader(file)) {
			final SidingTemplate[] templates = GSON.fromJson(reader, SidingTemplate[].class);
			if (templates == null || Arrays.stream(templates).anyMatch(template -> template == null || !template.valid())) {
				throw new IOException("Invalid siding template in " + file);
			}
			return new ArrayList<>(Arrays.asList(templates));
		} catch (JsonParseException e) {
			throw new IOException("Could not read siding templates", e);
		}
	}

	public static void write(Path file, List<SidingTemplate> templates) throws IOException {
		if (templates.stream().anyMatch(template -> !template.valid())) throw new IOException("Invalid siding template");
		final Path folder = Files.createDirectories(file.toAbsolutePath().getParent());
		final Path temp = Files.createTempFile(folder, "mtr-siding-templates", ".tmp");
		try {
			try (final Writer writer = Files.newBufferedWriter(temp)) {
				writer.write(GSON.toJson(templates));
			}
			try {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException e) {
				Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temp);
		}
	}
}
