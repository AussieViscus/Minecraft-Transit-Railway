package org.mtr.mod.data;

import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.SimplifiedRoutePlatform;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.mod.resource.DisplayOption;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Passenger information for Melbourne suburban train families. All offsets are LED
 * columns. A train shares one timebase, including when only a trailer is in rendering distance. */
public final class MetroDisplay {

	public enum Stock {
		SIEMENS(DisplayOption.METRO_SIEMENS, 154, 9, 50, 4500),
		COMENG(DisplayOption.METRO_COMENG, 120, 8, 40, 4000),
		XTRAPOLIS(DisplayOption.METRO_XTRAPOLIS_100, 64, 6, 32, 3400),
		XTRAPOLIS_200(DisplayOption.METRO_XTRAPOLIS_200, 96, 6, 36, 4000);

		public final DisplayOption option;
		public final int columns;
		private final int characterWidth;
		private final int speed;
		private final int dwell;

		Stock(DisplayOption option, int columns, int characterWidth, int speed, int dwell) {
			this.option = option;
			this.columns = columns;
			this.characterWidth = characterWidth;
			this.speed = speed;
			this.dwell = dwell;
		}

		@Nullable
		public static Stock fromOptions(List<String> options) {
			for (final Stock stock : values()) {
				if (options.contains(stock.option.toString())) {
					return stock;
				}
			}
			return null;
		}
	}

	public enum Layout { CAB, DOTS, WELCOME, TO, NEXT, NOW, STOPS }

	/** Immutable input for the texture worker. A cache key never includes animation time. */
	public static final class Page {
		public final Stock stock;
		public final Layout layout;
		public final String text;
		public final List<String> stops;
		public final int color;
		public final boolean atStation;
		public final int window;
		public final int width;
		public final String key;

		private Page(Stock stock, Layout layout, String text, int color, List<String> stops, boolean atStation) {
			this.stock = stock;
			this.layout = layout;
			this.text = stock == Stock.XTRAPOLIS ? text.toUpperCase(Locale.ROOT) : text;
			this.stops = stops;
			this.color = color;
			this.atStation = atStation;
			window = layout == Layout.CAB ? stock.columns : layout == Layout.DOTS ? 112 : 0;
			width = window == 0 ? 0 : Math.max(1, this.text.codePointCount(0, this.text.length()) * stock.characterWidth - 1);
			final StringBuilder builder = new StringBuilder("metro/").append(stock).append('/').append(layout).append('/').append(color).append('/').append(atStation);
			append(builder, this.text);
			for (final String stop : stops) {
				append(builder, stop);
			}
			key = builder.toString();
		}

		private static void append(StringBuilder builder, String value) {
			builder.append('/').append(value.length()).append(':').append(value);
		}

		public static Page sign(Stock stock, boolean cab, String text) {
			return new Page(stock, cab ? Layout.CAB : Layout.DOTS, text, 0, Collections.emptyList(), false);
		}
	}

	/** A single clipped part of a sign. Both the destination and the via text can be in view. */
	@FunctionalInterface
	public interface Draw {
		void draw(Page page, int left, int source, int width);
	}

	/** Keep a fitting destination stationary until a second message is due.
	 * Longer messages travel in whole columns from right to left.
	 * A destination and its via message hand over within the visible window. */
	public static void scroll(Page first, @Nullable Page second, long millis, Draw draw) {
		final int window = first.window;
		final int speed = first.layout == Layout.DOTS ? 27 : first.stock.speed;
		if (second == null && first.width <= window) {
			draw.draw(first, (window - first.width) / 2, 0, first.width);
			return;
		}

		if (second == null && first.stock == Stock.XTRAPOLIS && first.layout == Layout.CAB) {
			// The 100 clears a single over-length destination before it returns
			// on the right. About 5.1 s per FLINDERS STREET pass at Box Hill.
			final int pitch = first.width + window + 10;
			final long time = Math.max(0, millis) % (pitch * 1000L);
			final int step = (int) (time * speed / 1000 % pitch);
			clip(first, -step, draw);
			clip(first, pitch - step, draw);
			return;
		}

		final Page next = second == null ? first : second;
		final int firstStart = Math.max(0, (window - first.width) / 2);
		final int nextStart = Math.max(0, (window - next.width) / 2);
		// Long messages share a single word space. Increase it only when
		// required to keep neighbours clear of a centred stationary label.
		final int gap = Math.max(first.stock.characterWidth + 1, Math.max(firstStart, nextStart) + 1);
		final int firstTravel = firstStart + first.width + gap - nextStart;
		final int nextTravel = nextStart + next.width + gap - firstStart;
		final int hold1 = first.width <= window ? first.stock.dwell : 1150;
		final int hold2 = next.width <= window ? 2800 : 1050;
		final int period1 = hold1 + (firstTravel * 1000 + speed - 1) / speed;
		final int period2 = second == null ? 0 : hold2 + (nextTravel * 1000 + speed - 1) / speed;
		final int time = (int) (Math.max(0, millis) % (period1 + period2));
		final boolean primary = time < period1;
		final Page from = primary ? first : next;
		final Page to = primary ? next : first;
		final int step = Math.max(0, primary ? time - hold1 : time - period1 - hold2) * speed / 1000;
		final int left = (primary ? firstStart : nextStart) - step;
		clip(from, left, draw);
		clip(to, left + from.width + gap, draw);
	}

	private static void clip(Page page, int left, Draw draw) {
		final int start = Math.max(0, left);
		final int width = Math.min(page.window, left + page.width) - start;
		if (width > 0) {
			draw.draw(page, start, start - left, width);
		}
	}

	private final Stock stock;
	private Page primary;
	@Nullable
	private Page secondary;
	private Page service;
	@Nullable
	private Page station;
	@Nullable
	private Page map;
	private final MetroJourney journey = new MetroJourney();

	public MetroDisplay(Stock stock) {
		this.stock = stock;
	}

	/** Prepare the visible pages only on changes to service, platform or stopping pattern.
	 * Stop and door changes only affect the saloon. */
	public void update(VehicleExtraData data, boolean onRoute, boolean doorsOpen, long stoppedPlatform, @Nullable SimplifiedRoute route, long millis, long serviceElapsed) {
		if (!journey.update(data, onRoute, doorsOpen, stoppedPlatform, route, millis, serviceElapsed)) {
			return;
		}
		final String destination = journey.lastDestination;
		final boolean now = journey.lastAtStation;
		final int color = journey.lastColor;
		if (journey.serviceChanged) {
			final String main = label(destination);
			final String extra = label(journey.lastVia);
			final String idle = stock == Stock.XTRAPOLIS_200 ? "Not In Service" : "Metro";
			primary = Page.sign(stock, true, main.isEmpty() ? idle : main);
			secondary = main.isEmpty() || extra.isEmpty() || main.equalsIgnoreCase(extra) ? null : Page.sign(stock, true, extra);
		}
		station = null;
		map = null;
		final String terminus = label(destination);
		if (terminus.isEmpty()) {
			service = stock == Stock.XTRAPOLIS ? Page.sign(stock, false, "Welcome to Metro") : new Page(stock, Layout.WELCOME, "Welcome to Metro", 0, Collections.emptyList(), false);
			return;
		}

		final String name = label(journey.lastName);
		if (stock == Stock.XTRAPOLIS) {
			service = Page.sign(stock, false, terminus + " train");
			if (!name.isEmpty()) {
				station = Page.sign(stock, false, (now ? "Now at " : "The next station is ") + name);
			}
		} else {
			service = new Page(stock, Layout.TO, terminus, color, Collections.emptyList(), false);
			if (!name.isEmpty()) {
				station = new Page(stock, now ? Layout.NOW : Layout.NEXT, name, color, Collections.emptyList(), now);
				final List<String> stops = stops(route, journey.lastPlatform, journey.nextPlatform, journey.previousPlatform, name, label(journey.nextName), stock == Stock.SIEMENS ? 4 : 7);
				if (stops.size() > 1) {
					map = new Page(stock, Layout.STOPS, terminus, color, stops, now);
				}
			}
		}
	}

	/** Use the route's actual platforms, including express services. Disambiguate repeated
	 * platforms using adjacent stops. Never invent intermediate stops from a destination. */
	static List<String> stops(@Nullable SimplifiedRoute route, long platform, long next, long previous, String station, String following, int limit) {
		final List<String> result = new ArrayList<>();
		result.add(station);
		if (route != null && platform != 0) {
			final List<SimplifiedRoutePlatform> platforms = route.getPlatforms();
			final int index = platformIndex(platforms, platform, next, previous);
			if (index >= 0) {
				for (int i = index + 1; i < platforms.size() && result.size() < limit; i++) {
					final String name = label(platforms.get(i).getStationName());
					if (name.isEmpty()) {
						break;
					}
					result.add(name);
				}
			}
		}
		if (result.size() == 1 && !following.isEmpty() && !station.equals(following)) {
			result.add(following);
		}
		return Collections.unmodifiableList(result);
	}

	static int platformIndex(List<SimplifiedRoutePlatform> platforms, long platform, long next, long previous) {
		int index = -1;
		int bestScore = -1;
		for (int i = 0; i < platforms.size(); i++) {
			if (platforms.get(i).getPlatformId() == platform) {
				final boolean after = previous != 0 && i > 0 && platforms.get(i - 1).getPlatformId() == previous;
				final boolean before = next != 0 && i + 1 < platforms.size() && platforms.get(i + 1).getPlatformId() == next;
				final int score = (after ? 1 : 0) + (before ? 2 : 0);
				if (score > bestScore) {
					bestScore = score;
					index = i;
				}
			}
		}
		return index;
	}

	static String label(String value) {
		final int suffix = value.indexOf("||");
		final String text = (suffix < 0 ? value : value.substring(0, suffix)).replace('|', ' ').replace('\n', ' ').replace('\r', ' ').trim();
		// Longest string accepted by the dashboard. Keep texture allocation bounded.
		return text.codePointCount(0, text.length()) > 256 ? text.substring(0, text.offsetByCodePoints(0, 256)) : text;
	}

	public void render(boolean cab, long millis, Draw draw) {
		if (cab) {
			scroll(primary, secondary, millis - journey.serviceStart, draw);
		} else if (stock == Stock.XTRAPOLIS) {
			// Carry the end of a long announcement directly into the service name.
			// Resetting a single-page ticker would show a second, cut-off prefix.
			scroll(station == null ? service : station, station == null ? null : service, millis - journey.stationStart, draw);
		} else {
			final long time = Math.max(0, millis - journey.stationStart) % (map == null ? 12000 : 20000);
			final Page page = station != null && time < 7000 ? station : map != null && time < 15000 ? map : service;
			draw.draw(page, 0, 0, 0);
		}
	}
}
