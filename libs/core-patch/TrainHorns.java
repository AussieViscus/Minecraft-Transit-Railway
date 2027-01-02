package org.mtr.core.data;

import javax.annotation.Nullable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoublePredicate;

/** Server-side timing only. The game thread checks world blocks, and each
 * listener's resource pack selects the sound of the leading cab. */
public final class TrainHorns {
	public static final int LOW = 1, HIGH = 2;
	static final int DEPARTURE_LEAD = 1800;
	private static final int APPROACH_LEAD = 3000;
	private static final ConcurrentHashMap<Data, Dispatcher> DISPATCHERS = new ConcurrentHashMap<>();
	private long warning = -1;
	private double previewThrough = -1;
	private boolean leavingStop;

	public enum Cue { DEPARTURE, PASS_PLATFORM, CHECK_PORTAL, CHECK_NODE }

	public interface Dispatcher {
		int legacyHorns(String model);
		void accept(Vehicle train, int car, Cue cue, @Nullable PathData section);
	}

	public static void connect(Data data, @Nullable Dispatcher dispatcher) {
		if (dispatcher == null) DISPATCHERS.remove(data);
		else DISPATCHERS.put(data, dispatcher);
	}

	@Nullable
	static Dispatcher dispatcher(Data data) {
		return DISPATCHERS.get(data);
	}

	static int cab(Dispatcher dispatcher, Vehicle train, boolean reversed, int tone) {
		final int count = train.vehicleExtraData.immutableVehicleCars.size();
		if (count == 0) return -1;
		final int index = reversed ? count - 1 : 0;
		final VehicleCar car = train.vehicleExtraData.immutableVehicleCars.get(index);
		final int equipment = car.horns < 0 ? dispatcher.legacyHorns(car.getVehicleId()) : car.horns;
		return (equipment & tone) != 0 ? index : -1;
	}

	void cancel() {
		warning = -1;
	}

	void newLeg(boolean leavingStop) {
		cancel();
		previewThrough = -1;
		this.leavingStop = leavingStop;
	}

	/** Use the last part of door closure if possible. An unscheduled stop
	 * needs its own warning after the road clears. The caller rechecks the
	 * route and the door interlock on every tick, including the last one. */
	long remaining(Dispatcher dispatcher, Vehicle train, boolean reversed, long doors, long elapsed) {
		final int car = cab(dispatcher, train, reversed, LOW);
		if (car < 0 || doors > DEPARTURE_LEAD) {
			cancel();
			return doors;
		}
		if (warning < 0) {
			dispatcher.accept(train, car, Cue.DEPARTURE, null);
			warning = DEPARTURE_LEAD;
		} else warning = Math.max(0, warning - elapsed);
		return Math.max(doors, warning);
	}

	// Project the next three seconds in small intervals. Using just v*t
	// sounds late on acceleration and too early on a braking approach.
	static double project(VehicleExtraData extra, double v) {
		final TrainPerformance performance = extra.getPerformance();
		final double target = Math.max(0, extra.getSpeedTarget());
		double distance = 0;
		for (int time = 0; time < APPROACH_LEAD; time += 250) {
			final double next = v < target ? Math.min(target, v + performance.acceleration(v) * 250) :
					Math.max(target, v - performance.deceleration(v) * 250);
			distance += (v + next) * 125;
			v = next;
		}
		return distance;
	}

	/** Check every node crossed, even if a tick spans several short rails.
	 * A given boundary gets at most one preview per visit. A red signal or
	 * a scheduled stop at or before it wins over the approach warning. */
	void moving(Dispatcher dispatcher, Vehicle train, boolean reversed, int index, double before, double front,
			double speed, DoublePredicate clear) {
		final int car = cab(dispatcher, train, reversed, HIGH);
		final VehicleExtraData extra = train.vehicleExtraData;
		if (car < 0 || index < 0 || speed <= 0 || index >= extra.immutablePath.size()) return;
		if (leavingStop) {
			leavingStop = false;
			// If a stop falls inside the three-second approach, the departure
			// warning covers the mouth. Do not replay a late high blast on top.
			previewThrough = before + project(extra, 0);
			// startUp puts the nose just past the node. A manually marked
			// crossing applies even if the train had to wait at that node.
			final PathData start = extra.immutablePath.get(index);
			if (before == start.getStartDistance() + Siding.ACCELERATION_DEFAULT) {
				dispatcher.accept(train, car, Cue.CHECK_NODE, start);
			}
		}
		if (index + 1 >= extra.immutablePath.size()) return;
		final double stop = extra.getStoppingPoint();
		final double first = extra.immutablePath.get(index + 1).getStartDistance();
		// Far from a node the exact projection and signal query can be skipped.
		if (first >= stop || first - front > (speed + 0.00002 * APPROACH_LEAD / 2) * APPROACH_LEAD) return;
		final double horizon = front + project(extra, speed);
		for (int i = index + 1; i < extra.immutablePath.size(); i++) {
			final PathData section = extra.immutablePath.get(i);
			final double boundary = section.getStartDistance();
			if (boundary >= stop || boundary > horizon || section.getEndDistance() == Double.MAX_VALUE) break;
			if (boundary <= front) {
				if (boundary > before) dispatcher.accept(train, car, Cue.CHECK_NODE, section);
			} else if (boundary > previewThrough) {
				if (!clear.test(boundary - front)) break;
				previewThrough = boundary;
				final boolean passing = section.getRail().isPlatform() && section.getDwellTime() == 0 && stop > section.getEndDistance();
				dispatcher.accept(train, car, passing ? Cue.PASS_PLATFORM : Cue.CHECK_PORTAL, section);
			}
		}
	}
}
