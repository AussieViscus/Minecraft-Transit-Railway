package org.mtr.mod.data;

import org.mtr.core.data.*;
import org.mtr.core.tool.Utilities;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** HCMT and X'Trapolis 2.0 longitudinal maps and transverse displays share one service.
 * The two sides of the saloon read in opposite directions. The letters never flip. */
public final class HcmtTrip {

	public static final int LEFT = 1;
	public static final int RIGHT = 2;
	private static final int MAX_LABELS = 8;
	private static final double PREPARE_DISTANCE = 40;
	private static final Pattern EXPRESS = Pattern.compile("\\bexpress\\b", Pattern.CASE_INSENSITIVE);
	private final MetroJourney journey = new MetroJourney();
	private final boolean routeColour;
	private final Page[] pages = new Page[7];
	private final Page[] expressPages = new Page[3];
	private List<String> names = Collections.emptyList();
	private String destination = "";
	private String secondary = "";
	private String expressStation = "";
	private boolean onSkippedPlatform;
	private long lastCheck = Long.MIN_VALUE;
	private int active;
	private boolean continues;

	public enum Layout { MAP, STATION, SERVICE }

	public HcmtTrip() {
		this(false);
	}

	public HcmtTrip(boolean routeColour) {
		this.routeColour = routeColour;
	}

	/** All input to the texture worker is immutable. No live world references or
	 * animation times enter the texture cache. */
	public static final class Page {
		public final Layout layout;
		public final List<String> names;
		public final String destination;
		public final String secondary;
		public final String passing;
		public final int active;
		public final boolean continues;
		public final boolean rightToLeft;
		public final boolean stopped;
		public final int doors;
		public final int colour;
		public final String key;

		private Page(HcmtTrip trip, Layout layout, boolean rightToLeft, int doors, String passing) {
			this.layout = layout;
			this.rightToLeft = rightToLeft;
			this.doors = doors;
			names = trip.names;
			destination = trip.destination;
			secondary = trip.secondary;
			this.passing = passing;
			active = trip.active;
			continues = trip.continues;
			stopped = trip.journey.lastAtStation;
			// HCMT uses a fixed cyan band. On the 200 the band follows the
			// service. Default to the yellow seen on Craigieburn services.
			final int route = trip.journey.lastColor & 0xFFFFFF;
			colour = !trip.routeColour ? 0x70D8FF : route == 0 ? 0xFFCF39 : route;
			final StringBuilder id = new StringBuilder("hcmt/").append(layout).append('/').append(rightToLeft).append('/').append(doors)
					.append('/').append(stopped).append('/').append(active).append('/').append(continues).append('/').append(colour);
			append(id, destination);
			append(id, secondary);
			append(id, passing);
			for (final String name : names) {
				append(id, name);
			}
			key = id.toString();
		}

		private static void append(StringBuilder builder, String name) {
			builder.append('/').append(name.length()).append(':').append(name);
		}
	}

	public void update(VehicleExtraData data, boolean onRoute, boolean doorsOpen, long stoppedPlatform, @Nullable SimplifiedRoute route, long now, long elapsed) {
		if (!journey.update(data, onRoute, doorsOpen, stoppedPlatform, route, now, elapsed)) {
			return;
		}

		java.util.Arrays.fill(pages, null);
		java.util.Arrays.fill(expressPages, null);
		lastCheck = Long.MIN_VALUE;
		expressStation = "";
		onSkippedPlatform = false;
		destination = MetroDisplay.label(journey.lastDestination);
		final String via = MetroDisplay.label(journey.lastVia);
		// A free-text cab message is not evidence of a pass-through. Keep
		// ordinary via names such as "Expressway" intact in the saloon.
		secondary = destination.isEmpty() || via.equalsIgnoreCase(destination) || EXPRESS.matcher(via).find() ? "" : via;
		active = 0;
		continues = false;
		final String station = MetroDisplay.label(journey.lastName);
		if (destination.isEmpty() || station.isEmpty()) {
			names = Collections.emptyList();
			return;
		}

		// Locate the actual stopping pattern. Include the last stop in grey and
		// slide the window towards the terminus without losing the active label.
		if (route != null && journey.lastPlatform != 0) {
			final List<SimplifiedRoutePlatform> platforms = route.getPlatforms();
			final int at = MetroDisplay.platformIndex(platforms, journey.lastPlatform, journey.nextPlatform, journey.previousPlatform);
			if (at >= 0) {
				final int start = Math.max(0, at - 1);
				final int end = Math.min(platforms.size(), start + MAX_LABELS);
				final List<String> result = new ArrayList<>(end - start);
				for (int i = start; i < end; i++) {
					final String name = i == at ? station : MetroDisplay.label(platforms.get(i).getStationName());
					if (name.isEmpty()) {
						if (i > at) break;
					} else {
						if (i == at) active = result.size();
						result.add(name);
					}
				}
				names = Collections.unmodifiableList(result);
				continues = end < platforms.size() || !names.get(names.size() - 1).equalsIgnoreCase(destination);
				return;
			}
		}

		// A newly loaded client may receive only the train snapshot initially.
		// Never insert guessed stations or a fictitious all-stations pattern.
		names = MetroDisplay.stops(null, 0, 0, 0, station, MetroDisplay.label(journey.nextName), MAX_LABELS);
		continues = !names.get(names.size() - 1).equalsIgnoreCase(destination);
	}

	/** Pass-throughs are not saved stops in MTR. Require an exact pair of endpoints
	 * on the actual platform rail under the lead car, in either travel direction.
	 * The path's stop metadata takes precedence over speed or proximity. */
	public void checkExpress(VehicleExtraData train, double progress, Data network, long now) {
		if (now == lastCheck) return;
		lastCheck = now;
		onSkippedPlatform = false;
		String name = "";
		if (!names.isEmpty() && !journey.lastAtStation && Double.isFinite(progress) && !train.immutablePath.isEmpty()) {
			final int index = Utilities.getIndexFromConditionalList(train.immutablePath, progress);
			if (index >= 0 && index < train.immutablePath.size()) {
				final PathData current = train.immutablePath.get(index);
				if (progress >= current.getStartDistance() && progress < current.getEndDistance()) {
					name = skippedStation(train, current, network);
					onSkippedPlatform = !name.isEmpty();
					// Artwork is painted asynchronously. Prepare the next platform
					// off screen, keeping the live decision tied to the current rail.
					if (!onSkippedPlatform && index + 1 < train.immutablePath.size()) {
						final PathData next = train.immutablePath.get(index + 1);
						if (next.getStartDistance() >= current.getEndDistance() && next.getStartDistance() - progress <= PREPARE_DISTANCE) {
							name = skippedStation(train, next, network);
						}
					}
				}
			}
		}
		if (!expressStation.equals(name)) {
			expressStation = name;
			java.util.Arrays.fill(expressPages, null);
		}
	}

	private static String skippedStation(VehicleExtraData train, PathData section, Data network) {
		if (section.getDwellTime() != 0 || section.getSavedRailBaseId() != 0) return "";
		final Position a = section.getOrderedPosition1();
		final Position b = section.getOrderedPosition2();
		final Rail rail = Data.tryGet(network.positionsToRail, a, b);
		if (rail == null || !rail.isPlatform() || rail.getTransportMode() != TransportMode.TRAIN) return "";
		for (final Platform platform : network.platforms) {
			if (platform.area != null && platform.containsPos(a) && platform.containsPos(b)) {
				// A station can have more than one platform rail in series.
				final long station = platform.area.getId();
				if (station == train.getNextStationId() || station == train.getThisStationId()) return "";
				return MetroDisplay.label(platform.area.getName());
			}
		}
		return "";
	}

	public Page page(boolean map, boolean opposite, int doorMask, long now) {
		return onSkippedPlatform ? expressPage(map, opposite) : normalPage(map, opposite, doorMask, now);
	}

	@Nullable
	public Page upcomingExpress(boolean map, boolean opposite) {
		return onSkippedPlatform || expressStation.isEmpty() ? null : expressPage(map, opposite);
	}

	private Page expressPage(boolean map, boolean opposite) {
		final int index = map ? (opposite ? 1 : 0) : 2;
		if (expressPages[index] == null) {
			expressPages[index] = new Page(this, map ? Layout.MAP : Layout.STATION, map && opposite, 0, expressStation);
		}
		return expressPages[index];
	}

	public Page normalPage(boolean map, boolean opposite, int doorMask, long now) {
		final boolean service = !map && (names.isEmpty() || !journey.lastAtStation && Math.max(0, now - journey.stationStart) % 14000 >= 9500);
		final int doors = map || service || !journey.lastAtStation ? 0 : opposite ? reverseDoors(doorMask) : doorMask & 3;
		final int index = map ? (opposite ? 1 : 0) : service ? 2 : 3 + doors;
		if (pages[index] == null) {
			pages[index] = new Page(this, map ? Layout.MAP : service ? Layout.SERVICE : Layout.STATION, map && opposite, doors, "");
		}
		return pages[index];
	}

	private static int reverseDoors(int mask) {
		return (mask & LEFT) << 1 | (mask & RIGHT) >> 1;
	}
}
