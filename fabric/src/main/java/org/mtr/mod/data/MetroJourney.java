package org.mtr.mod.data;

import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.VehicleExtraData;

import javax.annotation.Nullable;

/** Resolves the physical stop and service once per train, including at a route handover.
 * Both Melbourne saloon display families consume this same interpretation of the snapshot. */
final class MetroJourney {

	long lastId;
	long lastPlatform;
	long previousPlatform;
	long nextPlatform;
	long stationStart;
	long serviceStart;
	String lastName = "";
	String nextName = "";
	String lastDestination = "";
	String lastVia = "";
	@Nullable
	SimplifiedRoute lastRoute;
	int lastColor;
	boolean lastAtStation;

	boolean serviceChanged;
	private boolean initialized;

	boolean update(VehicleExtraData data, boolean onRoute, boolean doorsOpen, long stoppedPlatform, @Nullable SimplifiedRoute route, long millis, long serviceElapsed) {
		final long id = onRoute ? data.getCabRouteId() : 0;
		final String destination = id == 0 ? "" : data.getCabTerminus();
		final String via = destination.isEmpty() ? "" : data.getCabSecondaryText();
		final int color = route != null ? route.getColor() : id == data.getThisRouteId() ? data.getThisRouteColor() : data.getNextRouteColor();
		final boolean changed = !initialized || id != lastId || !destination.equals(lastDestination) || !via.equals(lastVia) || serviceStart != millis - serviceElapsed;
		if (changed) {
			lastId = id;
			lastDestination = destination;
			lastVia = via;
			serviceStart = millis - serviceElapsed;
			initialized = true;
		}
		serviceChanged = changed;
		// The server can advance its path index at either edge of a dwell. Prefer
		// the actual stopping point to a stale "this" station in such snapshots.
		final boolean now = stoppedPlatform != 0 || doorsOpen;
		final boolean otherPlatform = stoppedPlatform != 0 && stoppedPlatform != data.getThisPlatformId();
		final boolean sameLeg = id == data.getNextRouteId() || data.getNextRouteId() == 0;
		final long platform;
		final long previous;
		final long next;
		final String current;
		final String following;
		if (!now || otherPlatform && stoppedPlatform == data.getNextPlatformId()) {
			platform = data.getNextPlatformId();
			previous = data.getThisPlatformId();
			next = 0;
			current = now || sameLeg ? data.getNextStationName() : "";
			following = "";
		} else if (otherPlatform && stoppedPlatform == data.getPreviousPlatformId()) {
			platform = data.getPreviousPlatformId();
			previous = 0;
			next = data.getThisPlatformId();
			current = data.getPreviousStationName();
			following = id == data.getThisRouteId() ? data.getThisStationName() : "";
		} else {
			platform = data.getThisPlatformId();
			previous = data.getPreviousPlatformId();
			next = data.getNextPlatformId();
			current = data.getThisStationName();
			following = sameLeg ? data.getNextStationName() : "";
		}
		final boolean newStation = changed || lastAtStation != now || lastPlatform != platform || !lastName.equals(current) || millis < stationStart;
		if (!newStation && lastRoute == route && lastColor == color && previousPlatform == previous && nextPlatform == next && nextName.equals(following)) {
			return false;
		}
		if (newStation) {
			stationStart = millis;
		}
		lastAtStation = now;
		lastRoute = route;
		lastColor = color;
		lastName = current;
		nextName = following;
		lastPlatform = platform;
		previousPlatform = previous;
		nextPlatform = next;
		return true;
	}
}
