package org.mtr.mod.data;

import org.mtr.core.data.PathData;
import org.mtr.core.data.VehicleExtraData;

/**
 * Passenger information at a scheduled station, independent of the door animation.
 * Kept with persistent client vehicle data so network snapshots do not restart it.
 */
public final class VLineDisplayState {

	private static final double STOP_POSITION_TOLERANCE = 0.05;
	private static final double STOPPED_SPEED = 1E-7; // Blocks per millisecond.

	private String nextStationName = "";
	private String stoppedStationName = "";
	private long stoppedPlatformId;
	private double stoppedRailProgress;

	public void update(VehicleExtraData data, boolean onRoute, double speed, double railProgress) {
		nextStationName = onRoute ? formatName(data.getNextStationName()) : "";
		if (!onRoute || !Double.isFinite(speed) || !Double.isFinite(railProgress) || Math.abs(speed) > STOPPED_SPEED) {
			clearStop();
			return;
		}

		long platformId = 0;
		String stationName = "";
		double nearestEnd = Double.POSITIVE_INFINITY;
		for (PathData section : data.immutablePath) {
			final long candidateId = section.getSavedRailBaseId();
			if (candidateId == 0 || candidateId == data.getSidingId() || section.getDwellTime() <= 0) {
				continue;
			}
			final String candidateName = getStationName(data, candidateId);
			if (candidateName.isEmpty()) {
				continue;
			}

			final double distanceToEnd = Math.abs(section.getEndDistance() - railProgress);
			final boolean headAtPlatform = railProgress >= section.getStartDistance() - STOP_POSITION_TOLERANCE && railProgress <= section.getEndDistance() + STOP_POSITION_TOLERANCE;
			final boolean stillAtSameStop = candidateId == stoppedPlatformId && Math.abs(railProgress - stoppedRailProgress) <= STOP_POSITION_TOLERANCE;
			// A signal stop on the approach (even one with a station name in the
			// route data) must not be mistaken for a passenger stop. Manual stops
			// elsewhere on the scheduled platform qualify when doors are opened.
			if (headAtPlatform && (distanceToEnd <= STOP_POSITION_TOLERANCE || data.getDoorMultiplier() > 0 || stillAtSameStop) && distanceToEnd < nearestEnd) {
				platformId = candidateId;
				stationName = candidateName;
				nearestEnd = distanceToEnd;
			}
		}

		if (platformId == 0) {
			clearStop();
		} else {
			if (platformId != stoppedPlatformId) {
				stoppedRailProgress = railProgress;
			}
			stoppedPlatformId = platformId;
			stoppedStationName = stationName;
		}
	}

	/** Physical stop resolved from rail progress, also used by the suburban saloon PIDs. */
	public long getStoppedPlatformId() {
		return stoppedPlatformId;
	}

	public boolean shouldScroll() {
		return stoppedStationName.isEmpty() && !nextStationName.isEmpty();
	}

	public String getText(String defaultText) {
		if (!stoppedStationName.isEmpty()) {
			return stoppedStationName;
		}
		return nextStationName.isEmpty() ? (defaultText.isEmpty() ? "Not in service" : defaultText) : "The next station is " + nextStationName;
	}

	private void clearStop() {
		stoppedPlatformId = 0;
		stoppedStationName = "";
	}

	private static String getStationName(VehicleExtraData data, long platformId) {
		if (platformId == data.getThisPlatformId()) {
			return formatName(data.getThisStationName());
		} else if (platformId == data.getNextPlatformId()) {
			return formatName(data.getNextStationName());
		} else if (platformId == data.getPreviousPlatformId()) {
			return formatName(data.getPreviousStationName());
		} else {
			return "";
		}
	}

	private static String formatName(String name) {
		return name.replace('|', ' ').trim();
	}
}
