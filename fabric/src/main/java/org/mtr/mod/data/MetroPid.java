package org.mtr.mod.data;

import org.mtr.core.data.*;
import org.mtr.core.simulation.Simulator;

import javax.annotation.Nullable;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.LongFunction;

/** Detached data for the platform screens. No live simulator objects cross the network. */
public final class MetroPid {
	public static final int ROWS = 4;
	// Include one overflow call so a full four-column board can signal a continuation.
	public static final int MAX_STOPS = 4 * 9 + 1;
	public static final String DROP_OFF_LINE_1 = "Not Taking Suburban", DROP_OFF_LINE_2 = "Passengers";
	public static final String DROP_OFF_MESSAGE = DROP_OFF_LINE_1 + " " + DROP_OFF_LINE_2;
	public static final long PASS_WARNING_MILLIS = 30000;
	public static final String PASS_TITLE = "STAND CLEAR";
	public static final String PASS_LINE_1 = "The next train does not stop.";
	public static final String PASS_LINE_2 = "Please stand behind the yellow line.";
	public static final int WARNING_YELLOW = 0xFFCA28;
	// Case and glass measurements are in sixteenths of a block.
	public static final int SCREEN_WIDTH = 44;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mma", Locale.ENGLISH).withZone(ZoneId.systemDefault());
	private static final DateTimeFormatter LEGACY_TIME = DateTimeFormatter.ofPattern("h:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault());
	private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm:ss a", Locale.ENGLISH).withZone(ZoneId.systemDefault());
	private static final DateTimeFormatter LEGACY_CLOCK = DateTimeFormatter.ofPattern("h:mm:ss", Locale.ENGLISH).withZone(ZoneId.systemDefault());

	public enum Style {
		LIMITED(true, false), PLATFORM(false, false), STATION(false, false), LEGACY_LIMITED(true, true), LEGACY_PLATFORM(false, true);

		public final boolean compact, legacy;
		public final float caseBottom, screenCentre, screenHeight;

		Style(boolean compact, boolean legacy) {
			this.compact = compact;
			this.legacy = legacy;
			caseBottom = compact ? 0.5F : 5.5F;
			screenCentre = (caseBottom + (compact ? 15.5F : 31.5F)) / 2;
			screenHeight = compact ? 12.5F : 22F;
		}
	}

	public static final class Stop {
		public final String name;
		public final boolean express;

		public Stop(String name, boolean express) {
			this.name = name;
			this.express = express;
		}
	}

	public static final class Service {
		public final String platform, destination, description;
		public final int color;
		public final long scheduled, expected, closingUntil;
		public final boolean terminating, dropOffOnly, passing;
		/** The first entry is the station displaying this departure. Only later entries are destinations. */
		public final List<Stop> stops;

		public Service(String platform, int color, String destination, boolean terminating, long scheduled, long expected, long closingUntil, List<Stop> stops) {
			this(platform, color, destination, terminating, scheduled, expected, closingUntil, stops, description(terminating, stops));
		}

		/** The server classifies the full pattern, even when only its first columns fit on the wire. */
		public Service(String platform, int color, String destination, boolean terminating, long scheduled, long expected, long closingUntil, List<Stop> stops, String description) {
			this.platform = platform;
			this.color = color & 0xFFFFFF;
			this.destination = destination;
			this.terminating = terminating;
			dropOffOnly = passing = false;
			this.scheduled = scheduled;
			this.expected = expected;
			this.closingUntil = closingUntil;
			this.description = description;
			this.stops = Collections.unmodifiableList(new ArrayList<>(stops.subList(0, Math.min(MAX_STOPS, stops.size()))));
		}

		/** Neither a restricted call nor a non-stopping train advertises a departure time. */
		private Service(String platform, int color, boolean passing) {
			this.platform = platform;
			this.color = color & 0xFFFFFF;
			this.passing = passing;
			dropOffOnly = !passing;
			terminating = false;
			destination = passing ? PASS_TITLE : "";
			description = passing ? PASS_LINE_1 + " " + PASS_LINE_2 : DROP_OFF_MESSAGE;
			scheduled = expected = closingUntil = 0;
			stops = Collections.emptyList();
		}

		public static Service dropOffOnly(String platform, int color) {
			return new Service(platform, color, false);
		}

		private static String description(boolean terminating, List<Stop> stops) {
			final long skipped = stops.stream().skip(1).filter(stop -> stop.express).count();
			return terminating ? "This train is not taking passengers" : skipped == 0 ? "Stopping All Stations" :
					skipped == stops.size() - 2 ? "Express" : "Limited Express";
		}

		public String countdown(long now) {
			if (dropOffOnly || passing) return "";
			return expected - now <= 20000 ? "NOW" : (expected - now + 59999) / 60000 + " min";
		}
	}

	public static String time(long millis, boolean legacy) {
		return (legacy ? LEGACY_TIME : TIME).format(Instant.ofEpochMilli(millis)).toLowerCase(Locale.ENGLISH);
	}

	public static String clock(long millis, boolean legacy) {
		return (legacy ? LEGACY_CLOCK : CLOCK).format(Instant.ofEpochMilli(millis)).toLowerCase(Locale.ENGLISH);
	}

	public static boolean warnForPass(long entryTime, long now) {
		return entryTime != 0 && entryTime - now <= PASS_WARNING_MILLIS;
	}

	/** A pass is a temporary display row. It never replaces a passenger call in the timetable. */
	public static List<Service> displayRows(String platform, List<Service> departures, long entryTime, long now) {
		if (!warnForPass(entryTime, now)) return departures;
		final List<Service> rows = new ArrayList<>(ROWS);
		rows.add(new Service(platform, WARNING_YELLOW, true));
		rows.addAll(departures.subList(0, Math.min(departures.size(), ROWS - 1)));
		return rows;
	}

	/** The nth occurrence of a platform requests its nth departure. Empty slots
	 * stay in their configured positions even if an earlier platform has no service. */
	public static List<Service> rows(long[] ids, Map<Long, List<Service>> platforms) {
		return rows(ids, id -> platforms.getOrDefault(id, Collections.emptyList()));
	}

	public static List<Service> rows(long[] ids, LongFunction<List<Service>> departures) {
		final List<Service> rows = new ArrayList<>();
		final Map<Long, Integer> offsets = new HashMap<>();
		for (long id : ids) {
			final int index = offsets.getOrDefault(id, 0);
			final List<Service> services = departures.apply(id);
			rows.add(index < services.size() ? services.get(index) : null);
			offsets.put(id, index + 1);
		}
		return rows;
	}

	/** Match platform rails, not nearby stations. A reversal traverses the same
	 * platform again and an island can have several rails at one station. */
	private static List<Stop> pattern(Platform current, List<PathData> path, int from, Route route, int routeIndex, Map<Rail, Platform> platforms) {
		final List<Stop> stops = new ArrayList<>();
		// Even a pick-up-only platform is the boarding station for passengers here.
		stops.add(new Stop(stationName(current), false));
		final List<RoutePlatformData> calls = route.getRoutePlatforms();
		int expected = routeIndex + 1;
		Platform last = current;
		for (int i = from + 1; i < path.size() && expected < calls.size(); i++) {
			final PathData part = path.get(i);
			final RoutePlatformData call = calls.get(expected);
			final Platform next = call.platform;
			if (next == null) break;
			final boolean calling = part.getSavedRailBaseId() == next.getId();
			final Platform platform = calling ? next : platforms.get(part.getRail());
			if (platform == null) continue;
			if (calling) {
				expected++;
			} else if (sameStation(platform, last) || sameStation(platform, next)) {
				continue;
			}
			// A pick-up call advances the physical stop index like any other call.
			stops.add(new Stop(stationName(platform), !calling || call.getStopType() == RoutePlatformData.StopType.PICK_UP_ONLY));
			last = platform;
		}
		return stops;
	}

	private static boolean sameStation(Platform platform, @Nullable Platform other) {
		return platform == other || other != null && platform.area != null && platform.area == other.area;
	}

	private static String stationName(Platform platform) {
		return MetroDisplay.label(platform.area == null ? platform.getName() : platform.area.getName());
	}

	/** One short-lived snapshot per dimension, shared by every board and viewer.
	 * This method and the lookup of path indices run only on the simulator thread. */
	public static final class Timetable {
		private final Simulator simulator;
		private final Map<Rail, Platform> platforms = new IdentityHashMap<>();
		private final Map<Long, List<Service>> services = new HashMap<>();
		private Map<Long, Movement> movements = Collections.emptyMap();
		// StopTime identifies an individual visit, including repeated platforms.
		// Its scheduled time distinguishes successive runs and laps of that visit.
		private final Map<Trip.StopTime, Closing> closing = new WeakHashMap<>();
		private long nextRefresh, nextRailRefresh;
		private int platformCount = -1;

		Timetable(Simulator simulator) {
			this.simulator = simulator;
		}

		public long now() {
			return simulator.getCurrentMillis();
		}

		public String platformName(long id) {
			final Platform platform = simulator.platformIdMap.get(id);
			return platform == null ? "" : MetroDisplay.label(platform.getName());
		}

		public Map<Long, List<Service>> sample(long[] ids) {
			final long now = simulator.getCurrentMillis();
			if (now < nextRefresh - 100) {
				closing.clear();
				movements = Collections.emptyMap();
			}
			if (now >= nextRailRefresh || now < nextRailRefresh - 1000 || platformCount != simulator.platforms.size()) {
				nextRailRefresh = now + 1000;
				platformCount = simulator.platforms.size();
				nextRefresh = now;
				platforms.clear();
				for (Platform platform : simulator.platforms) {
					final Position start = platform.getRandomPosition();
					final Rail rail = Data.tryGet(simulator.positionsToRail, start, platform.getOtherPosition(start));
					if (rail != null && rail.isPlatform() && rail.getTransportMode() == TransportMode.TRAIN) platforms.put(rail, platform);
				}
			}
			if (now >= nextRefresh || now < nextRefresh - 100) {
				nextRefresh = now + 100;
				services.clear();
				survey(now);
			}
			final Map<Long, List<Service>> result = new LinkedHashMap<>();
			for (long id : ids) {
				final Platform platform = simulator.platformIdMap.get(id);
				if (platform != null && platform.getTransportMode() == TransportMode.TRAIN) result.put(id, services.computeIfAbsent(id, key -> departures(now, platform)));
			}
			return result;
		}

		/** Send a short preview so even a board with no stopping services can
		 * switch at the 30-second boundary between normal timetable polls. */
		public long passEntryTime(long id) {
			final Movement next = movements.get(id);
			return next == null || next.stopping ? 0 : next.entryTime;
		}

		private void survey(long now) {
			final Map<Long, Movement> upcoming = new HashMap<>();
			final Siding.PlatformTraffic traffic = (part, train, remaining, stopping) -> {
				final Platform platform = platforms.get(part.getRail());
				if (platform == null) return;
				final long id = platform.getId();
				final Movement best = upcoming.get(id);
				// An occupied platform takes precedence over any following train.
				if (best != null && (best.remaining < remaining || best.remaining == remaining && best.stopping)) return;
				final Movement previous = movements.get(id);
				// Keep a warning through a delay. A later lap on this same rail is
				// a fresh approach once the previous train's rear has cleared it.
				final boolean held = previous != null && previous.train == train && previous.part == part &&
						!previous.stopping && previous.remaining >= 0 && warnForPass(previous.entryTime, now);
				upcoming.put(id, new Movement(part, train, remaining, stopping, held ? previous.entryTime : now + Math.max(0, remaining)));
			};
			for (Siding siding : simulator.sidings) siding.collectPlatformTraffic(now, PASS_WARNING_MILLIS + 3000, traffic);
			movements = upcoming;
		}

		private static final class Movement {
			final PathData part;
			final long train, remaining, entryTime;
			final boolean stopping;

			Movement(PathData part, long train, long remaining, boolean stopping, long entryTime) {
				this.part = part;
				this.train = train;
				this.remaining = remaining;
				this.stopping = stopping;
				this.entryTime = entryTime;
			}
		}

		private List<Service> departures(long now, Platform platform) {
			final List<Siding.Departure> departures = new ArrayList<>();
			for (Siding siding : simulator.sidings) siding.collectDepartures(now, platform.getId(), ROWS, departures);
			final List<Service> result = new ArrayList<>();
			for (Siding.Departure departure : departures) {
				// Siding coalesces a shared end/start stop onto the onward trip at generation time.
				final Route route = departure.stop.trip.route;
				final int index = departure.stop.tripStopIndex;
				final List<RoutePlatformData> calls = route.getRoutePlatforms();
				if (index < 0 || index >= calls.size() || calls.get(index).getPlatformId() != platform.getId()) continue;
				final String name = MetroDisplay.label(platform.getName());
				if (calls.get(index).getStopType() == RoutePlatformData.StopType.DROP_OFF_ONLY) {
					result.add(Service.dropOffOnly(name, route.getColor()));
					continue;
				}
				int last = calls.size() - 1;
				while (last > index && calls.get(last).getStopType() == RoutePlatformData.StopType.PICK_UP_ONLY) last--;
				final Platform terminus = calls.get(last).platform;
				final boolean terminating = index == last;
				final String destination = terminus == null ? MetroDisplay.label(route.getDestination(index)) : stationName(terminus);
				result.add(new Service(name, route.getColor(), destination, terminating,
						departure.scheduled, departure.expected, closingUntil(now, departure),
						pattern(platform, departure.path, departure.pathIndex, route, index, platforms)));
			}
			return result;
		}

		/** Door movement ends before the interlock releases. Keep the completed
		 * bar and warning until this particular departure leaves the timetable. */
		private long closingUntil(long now, Siding.Departure departure) {
			final Closing previous = closing.get(departure.stop);
			if (previous != null && previous.scheduled == departure.scheduled) return previous.until;
			if (departure.closingMillis <= 0) return 0;
			final long until = now + departure.closingMillis;
			closing.put(departure.stop, new Closing(departure.scheduled, until));
			return until;
		}

		private static final class Closing {
			final long scheduled, until;

			Closing(long scheduled, long until) {
				this.scheduled = scheduled;
				this.until = until;
			}
		}
	}

	private MetroPid() {
	}
}
