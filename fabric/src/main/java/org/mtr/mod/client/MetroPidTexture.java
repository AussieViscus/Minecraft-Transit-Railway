package org.mtr.mod.client;

import org.mtr.mod.data.MetroPid;
import org.mtr.mod.data.MetroPid.Service;
import org.mtr.mod.data.MetroPid.Stop;
import org.mtr.mod.data.MetroPid.Style;

import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

/** Paint at the physical screen's aspect ratio on the existing display worker.
 * A moving door bar uses a cropped quad, never a new texture per frame. */
public final class MetroPidTexture {
	private static final int PIXEL_DENSITY = 28;
	public static final int WIDTH = MetroPid.SCREEN_WIDTH * PIXEL_DENSITY;
	private static final int INK = 0x10151D, PAPER = 0xF8FAFC, GLASS = 0x101119, WHITE = 0xFFFFFF;
	private final Graphics2D g;
	private final Font latin, fallback;
	private final Page page;
	private final int fg, bg, rule;
	private final boolean legacy, compact;

	public static final class Page {
		public final String key, clockKey;
		public final Style style;
		public final int height, mainWidth, mainHeight, barHeight;
		public final int textureWidth, textureHeight;
		public final int clockX, clockY;
		private final int headerHeight;
		public final long now, closingUntil;
		private final List<Service> rows;
		private final String clock;
		private final String[] names;

		public Page(Style style, List<Service> rows, long now, String... names) {
			this(style, rows, now, WIDTH, names);
		}

		public Page(Style style, List<Service> rows, long now, double projectedWidth, String... names) {
			this.style = style;
			this.rows = new ArrayList<>(rows);
			this.names = names.clone();
			this.now = now;
			height = Math.round(style.screenHeight * PIXEL_DENSITY);
			// Minecraft samples the light layer with nearest-neighbour filtering.
			// Paint at one of three resolutions so thin lettering survives at a distance.
			final int density = projectedWidth < 400 ? 8 : projectedWidth < 780 ? 16 : PIXEL_DENSITY;
			textureWidth = MetroPid.SCREEN_WIDTH * density;
			textureHeight = Math.round(style.screenHeight * density);
			mainWidth = style.compact ? 876 : WIDTH;
			mainHeight = style.compact ? height : height - 124;
			headerHeight = style.compact ? 118 : 140;
			clock = MetroPid.clock(now, style.legacy);
			clockX = style.compact ? mainWidth + 8 : style == Style.STATION ? 971 : 962;
			clockY = style.compact ? 279 : style == Style.STATION ? height - 46 : mainHeight;
			clockKey = "metro_pid_clock/" + style + "/" + clock;
			final Service first = service(0);
			// The deadline finishes the blue strip. Only a new timetable row ends the warning.
			closingUntil = style != Style.STATION && first != null ? first.closingUntil : 0;
			barHeight = closingUntil > 0 ? (style.compact ? 78 : 110) : 0;
			final StringBuilder key = new StringBuilder("metro_pid/").append(style).append('/').append(density).append('/').append(barHeight);
			for (int i = 0; i < rows.size(); i++) {
				final Service service = rows.get(i);
				key.append('\n');
				if (service == null) {
					if (i < names.length) key.append(names[i]);
					continue;
				}
				key.append(service.platform).append('|').append(service.color).append('|');
				if (service.dropOffOnly || service.passing) {
					key.append(service.passing ? "passing" : "drop-off");
					continue;
				}
				key.append(service.destination)
						.append('|').append(service.description).append('|').append(MetroPid.time(service.scheduled, style.legacy))
						.append('|').append(service.countdown(now));
				if (i == 0 && style != Style.STATION && barHeight == 0) {
					for (Stop stop : service.stops) key.append(stop.express ? "|-" : "|+").append(stop.name);
				}
			}
			this.key = key.toString();
		}

		private Service service(int index) {
			return index < rows.size() ? rows.get(index) : null;
		}
	}

	public static BufferedImage paint(Page page, Font latin, Font fallback) {
		return paint(page, latin, fallback, false);
	}

	/** Only this small bottom-right tile changes each second. It is shared by
	 * all visible boards of one design regardless of station or service. */
	static BufferedImage paint(Page page, Font latin, Font fallback, boolean clockOnly) {
		final BufferedImage panel = clockOnly ? MetroDisplayTexture.canvas(WIDTH - page.clockX, page.height - page.clockY) :
				MetroDisplayTexture.canvas(page.textureWidth, page.textureHeight);
		final Graphics2D g = MetroDisplayTexture.graphics(panel);
		try {
			final MetroPidTexture texture = new MetroPidTexture(page, g, latin, fallback);
			if (!clockOnly) {
				g.scale((double) page.textureWidth / WIDTH, (double) page.textureHeight / page.height);
				texture.draw();
				g.translate(page.clockX, page.clockY);
			}
			texture.clock();
		} finally {
			g.dispose();
		}
		return panel;
	}

	private MetroPidTexture(Page page, Graphics2D g, Font latin, Font fallback) {
		this.page = page;
		this.g = g;
		this.latin = latin;
		this.fallback = fallback;
		compact = page.style.compact;
		legacy = page.style.legacy;
		fg = legacy ? WHITE : INK;
		bg = legacy ? GLASS : PAPER;
		rule = legacy ? 0xADB3BD : 0x38414D;
	}

	private void draw() {
		fill(0, 0, WIDTH, page.height, bg);
		if (page.style == Style.STATION) {
			for (int i = 0; i < MetroPid.ROWS; i++) stationRow(i, page.service(i));
			return;
		}
		final Service first = page.service(0);
		final int w = page.mainWidth, h = page.mainHeight;
		if (first != null && first.passing) {
			passingTrain();
		} else if (first != null && first.dropOffOnly) {
			fill(0, 0, w, compact ? 8 : 13, first.color);
			final int line = compact ? 76 : 99;
			noBoardIcon(w / 2, h / 4, compact ? 57 : 80, true);
			center(MetroPid.DROP_OFF_LINE_1, 24, h / 2 - line / 4, w - 48, line, line - 7, fg);
			center(MetroPid.DROP_OFF_LINE_2, 24, h / 2 + line * 3 / 4, w - 48, line, line - 7, fg);
		} else if (page.barHeight > 0) {
			fill(0, 0, w, page.barHeight, legacy ? 0x36ACFF : 0x0042B9);
			final int y = (h + page.barHeight) / 2;
			final int line = compact ? 73 : 94;
			center("Stand Clear Train", 12, y - line, w - 24, line, line - 7, fg);
			center("Departing", 12, y, w - 24, line, line - 7, fg);
		} else if (first == null) {
			final int line = compact ? 70 : 90;
			center("No trains departing", 24, h / 2 - line, w - 48, line, line - 8, fg);
			center("from this platform", 24, h / 2, w - 48, line, line - 8, fg);
		} else {
			header(first);
			if (first.terminating) noBoard();
			else stops(first);
		}
		if (compact) sidePanel();
		else footer();
	}

	private void header(Service service) {
		final int w = page.mainWidth;
		final int h = page.headerHeight;
		final String destination = service.terminating ? (legacy || compact ? "Do not board" : "Arrival") : service.destination;
		final String time = MetroPid.time(service.scheduled, legacy);
		fill(0, 0, w, compact ? 8 : 13, service.color);
		if (legacy) {
			final int x = compact ? 547 : 765;
			final int cell = (w - x) / 2;
			text(destination, 18, 12, x - 28, compact ? 63 : 78, compact ? 57 : 70, fg);
			center("Scheduled", x, 14, cell, 26, compact ? 18 : 23, fg);
			center("Departing", x + cell, 14, cell, 26, compact ? 18 : 23, fg);
			center(time, x, 37, cell - 6, h - 47, compact ? 46 : 62, fg);
			center(service.countdown(page.now), x + cell, 37, cell - 12, h - 47, compact ? 43 : 56, fg);
			if (!service.terminating) text(service.description, 19, compact ? 73 : 88, x - 30, compact ? 36 : 43, compact ? 28 : 35, fg);
		} else {
			final int badge = compact ? 184 : 240;
			final int x = compact && !service.terminating ? 16 : compact ? 170 : 246;
			final int titleHeight = compact ? 66 : 76;
			if (x > 16) text(time, 18, compact ? 13 : 16, x - 34, titleHeight, compact ? 36 : 54, fg);
			text(destination, x, compact ? 13 : 16, w - x - badge - 36, titleHeight, compact ? 55 : 65, fg);
			badge(service.countdown(page.now), w - badge - 14, compact ? 17 : 23, badge, compact ? 56 : 70);
			if (!service.terminating) text((compact ? time + "   " : "") + service.description, 18, compact ? 76 : 89, w - 32, compact ? 37 : 42, compact ? 30 : 35, fg);
		}
		// At platform distance a two-pixel rule on the full panel falls between samples.
		final int weight = compact ? 2 : 4;
		fill(14, h - weight, w - 28, weight, rule);
	}

	private void stops(Service service) {
		final List<Stop> stops = service.stops;
		final int top = page.headerHeight + (compact ? 7 : 9);
		final int bottom = page.mainHeight - 9;
		final int maxRows = compact ? legacy ? 6 : 4 : legacy ? 10 : 9;
		final int maxColumns = legacy ? 3 : compact ? 2 : 4;
		final boolean more = stops.size() > maxRows * maxColumns;
		final int rows = more ? maxRows - 1 : maxRows;
		final int columns = Math.max(1, Math.min(maxColumns, (stops.size() + rows - 1) / rows));
		final int columnWidth = (page.mainWidth - 22) / columns;
		final int line = compact ? (bottom - top) / maxRows : Math.min(44, (bottom - top) / Math.max(1, Math.min(stops.size(), maxRows)));
		final int size = compact ? legacy ? 25 : 36 : Math.min(34, line - 6);
		for (int col = 0; col < columns; col++) {
			final int x = 14 + col * columnWidth;
			final int count = Math.min(rows, stops.size() - col * rows);
			if (!legacy) {
				fill(x + 3, top, 6, line * count - line / 2, service.color);
				fill(x - 3, top + line * count - line / 2 - 2, 18, 5, service.color);
			} else if (col > 0) fill(x, top + 3, compact ? 2 : 4, line * Math.max(count, Math.min(rows, stops.size() - (col - 1) * rows)) - 6, rule);
			for (int row = 0; row < count; row++) {
				final Stop stop = stops.get(col * rows + row);
				final int y = top + row * line;
				final int left = x + (legacy ? 11 : 23);
				final String value = stop.express && legacy ? "—" : stop.name;
				int color = stop.express && !legacy ? 0x929BA8 : fg;
				if (!legacy && stop.express && (row == 0 || !stops.get(col * rows + row - 1).express)) {
					// Down arrow at the first station of each express run, including pick-up-only calls.
					final int mid = y + line / 2;
					g.setColor(new Color(bg));
					g.fillPolygon(new int[]{x - 5, x + 6, x + 17}, new int[]{mid, mid + 12, mid}, 3);
					g.setColor(new Color(service.color));
					g.fillPolygon(new int[]{x - 5, x + 6, x + 17, x + 13, x + 6, x - 1},
							new int[]{mid - 4, mid + 7, mid - 4, mid - 8, mid - 1, mid - 8}, 6);
				} else if (!legacy && !stop.express) {
					fill(x + 7, y + line / 2 - 2, 11, 5, service.color);
				}
				if (col == 0 && row == 0) {
					final Font font = valueFont(value, size);
					final int span = Math.min(columnWidth - 30, g.getFontMetrics(font).stringWidth(value) + 14);
					fill(left - 5, y + 1, span, line - 2, service.color);
					color = contrast(service.color);
				}
				text(value, left, y, columnWidth - 39, line, size, color);
			}
		}
		if (more) text("Continues to " + service.destination, 22, bottom - line, page.mainWidth - 44, line, size, fg);
	}

	private void noBoard() {
		final int w = page.mainWidth, y = page.headerHeight, h = page.mainHeight - y;
		if (!legacy && !compact) {
			noBoardIcon(152, y + h / 2, 107, false);
			center("This train is not taking passengers.", 276, y + h / 2 - 68, w - 300, 67, 51, INK);
			center("Don't board this train.", 276, y + h / 2, w - 300, 67, 51, INK);
		} else {
			fill(0, y, w, h, GLASS);
			noBoardIcon(w / 2, y + h / 3, compact ? 49 : 72, false);
			center("This train is not taking passengers", 18, y + h * 3 / 5, w - 36, h / 4, compact ? 41 : 54, WHITE);
		}
	}

	private void passingTrain() {
		final int w = page.mainWidth, h = page.mainHeight;
		final int band = compact ? 116 : 164;
		final int middle = (band + h) / 2;
		final int line = compact ? 68 : 94;
		final boolean dark = legacy || compact;
		fill(0, 0, w, band, MetroPid.WARNING_YELLOW);
		final int radius = compact ? 36 : 51;
		final int cx = w / 7, cy = band / 2;
		g.setColor(new Color(INK));
		g.fillPolygon(new int[]{cx, cx + radius, cx - radius}, new int[]{cy - radius, cy + radius * 4 / 5, cy + radius * 4 / 5}, 3);
		fill(cx - radius / 10, cy - radius / 3, radius / 5, radius * 3 / 5, MetroPid.WARNING_YELLOW);
		g.fillOval(cx - radius / 9, cy + radius * 2 / 5, radius * 2 / 9, radius * 2 / 9);
		center(MetroPid.PASS_TITLE, w / 5, 0, w * 7 / 10, band, compact ? 82 : 116, INK);
		fill(0, band, w, h - band, dark ? GLASS : PAPER);
		center(MetroPid.PASS_LINE_1, 18, middle - line, w - 36, line, compact ? 51 : 72, dark ? WHITE : INK);
		center(MetroPid.PASS_LINE_2, 18, middle, w - 36, line, compact ? 43 : 61, dark ? WHITE : INK);
	}

	private void noBoardIcon(int x, int y, int radius, boolean suburban) {
		final Graphics2D icon = (Graphics2D) g.create();
		icon.translate(x, y);
		icon.scale(radius / 50D, radius / 50D);
		final int color = suburban || !legacy && !compact ? INK : WHITE;
		if (suburban) {
			icon.setColor(Color.WHITE);
			icon.fillOval(-48, -48, 96, 96);
		}
		icon.setColor(new Color(suburban ? 0xDA283A : color));
		icon.setStroke(new BasicStroke(3.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		icon.drawOval(-48, -48, 96, 96);
		icon.setColor(new Color(color));
		icon.drawRoundRect(-29, -25, 39, 41, 9, 9);
		icon.drawRect(-23, -19, 27, 15);
		icon.fillOval(-22, 4, 5, 5);
		icon.fillOval(-2, 4, 5, 5);
		icon.drawLine(-21, 17, -29, 30);
		icon.drawLine(2, 17, 9, 30);
		icon.drawLine(-26, 24, 6, 24);
		icon.fillOval(19, -23, 9, 9);
		icon.drawLine(23, -9, 23, 7);
		icon.drawLine(23, -7, 16, 0);
		icon.drawLine(23, 5, 17, 18);
		icon.drawLine(23, 5, 30, 16);
		icon.setStroke(new BasicStroke(5));
		if (suburban) icon.setColor(new Color(0xDA283A));
		icon.drawLine(-34, -34, 34, 34);
		icon.dispose();
	}

	private void stationRow(int row, Service service) {
		final int h = page.height / MetroPid.ROWS, y = row * h;
		if (row != 0) fill(18, y - 1, WIDTH - 36, 4, rule);
		if (service == null) {
			text("No trains departing", 43, y, 780, h, 46, 0x697483);
			if (row < page.names.length && !page.names[row].isEmpty()) {
				fill(860, y + 22, 100, 80, 0xE2E6EB);
				center(page.names[row], 866, y + 22, 88, 80, 59, 0x555F6D);
				badge("– min", 971, y + 22, 242, 80);
			}
			return;
		}
		fill(17, y + 14, 15, h - 27, service.color);
		if (service.passing) {
			fill(46, y + 11, 322, 48, MetroPid.WARNING_YELLOW);
			center(MetroPid.PASS_TITLE, 52, y + 11, 310, 48, 41, INK);
			text(MetroPid.PASS_LINE_1, 46, y + 60, 986, 42, 37, INK);
			text(MetroPid.PASS_LINE_2, 46, y + 101, 986, 42, 37, INK);
			fill(1084, y + 22, 114, 80, service.color);
			center(service.platform, 1090, y + 22, 102, 80, 59, INK);
			return;
		}
		if (service.dropOffOnly) {
			noBoardIcon(102, y + h / 2, 46, true);
			text(MetroPid.DROP_OFF_MESSAGE, 174, y, 874, h, 55, INK);
			final int badgeY = y + (row == MetroPid.ROWS - 1 ? 22 : 37);
			fill(1084, badgeY, 114, 80, service.color);
			center(service.platform, 1090, badgeY, 102, 80, 59, contrast(service.color));
			return;
		}
		text(MetroPid.time(service.scheduled, false), 48, y + 9, 230, 77, 53, INK);
		text(title(service), 298, y + 9, 545, 77, 61, INK);
		text(service.description, 48, y + 86, 800, 53, 39, INK);
		fill(860, y + 22, 100, 80, service.color);
		center(service.platform, 866, y + 22, 88, 80, 59, contrast(service.color));
		badge(service.countdown(page.now), 971, y + 22, 242, 80);
	}

	private void sidePanel() {
		final int x = page.mainWidth;
		final int w = WIDTH - x;
		final int rows = legacy ? 3 : 2;
		final int height = 276 / rows;
		fill(x, 0, 2, page.height, rule);
		for (int i = 0; i < rows; i++) {
			final Service service = page.service(i + 1);
			final int y = i * height;
			final int line = legacy ? 27 : 39;
			if (i > 0) fill(x + 9, y, w - 18, 2, rule);
			fill(x + 11, y + 10, 7, height - 19, service == null ? rule : service.color);
			if (service != null && service.dropOffOnly) {
				text(MetroPid.DROP_OFF_LINE_1, x + 26, y + height / 2 - line, w - 38, line, legacy ? 24 : 31, fg);
				text(MetroPid.DROP_OFF_LINE_2, x + 26, y + height / 2, w - 38, line, legacy ? 24 : 31, fg);
				continue;
			}
			text(service == null ? "–:–" : MetroPid.time(service.scheduled, legacy), x + 26, y + 6, 173, line, legacy ? 23 : 27, fg);
			text(service == null ? "—" : title(service), x + 26, y + 6 + line, w - 38, line, legacy ? 24 : 31, fg);
			if (service != null) text(shortDescription(service), x + 26, y + 6 + line * 2, w - 40, line, legacy ? 21 : 25, fg);
			if (legacy) center(service == null ? "– min" : service.countdown(page.now), WIDTH - 129, y + 6, 120, line, 24, fg);
			else badge(service == null ? "– min" : service.countdown(page.now), WIDTH - 136, y + 7, 125, 38);
		}
	}

	private void footer() {
		final int end = 946;
		final int row = (page.height - page.mainHeight - 4) / 2;
		for (int i = 0; i < 2; i++) {
			final Service service = page.service(i + 1);
			final int y = page.mainHeight + i * row;
			fill(14, y - 1, end - 14, 4, rule);
			if (service == null) continue;
			fill(16, y + 7, 8, row - 13, service.color);
			if (service.dropOffOnly) {
				text(MetroPid.DROP_OFF_MESSAGE, 35, y, end - 50, row, 34, fg);
				continue;
			}
			text(MetroPid.time(service.scheduled, legacy), 35, y, 143, row, 31, fg);
			text(title(service), 188, y, 300, row, 34, fg);
			text(shortDescription(service), 500, y, 275, row, 26, fg);
			if (legacy) center(service.countdown(page.now), end - 163, y, 162, row, 35, fg);
			else badge(service.countdown(page.now), end - 151, y + 8, 151, row - 15);
		}
	}

	private void badge(String value, int x, int y, int w, int h) {
		fill(x, y, w, h, 0x0B0E12);
		center(value, x + 7, y, w - 14, h, (int) (h * 0.77), WHITE);
	}

	private void clock() {
		final boolean station = page.style == Style.STATION;
		final int width = WIDTH - page.clockX - (compact ? 8 : station ? 19 : 14);
		final int height = page.height - page.clockY - (compact ? 7 : station ? 6 : 12);
		fill(0, 0, WIDTH - page.clockX, page.height - page.clockY, bg);
		if (!station) {
			fill(0, 0, width, height, rule);
			final int inset = compact ? 2 : 4;
			fill(inset, inset, width - 2 * inset, height - 2 * inset, PAPER);
		}
		center(page.clock, 10, 0, width - 20, height, station ? 34 : compact ? 41 : 43, INK);
	}

	private static int contrast(int rgb) {
		return (rgb >> 16 & 255) * 299 + (rgb >> 8 & 255) * 587 + (rgb & 255) * 114 >= 145000 ? INK : WHITE;
	}

	private static String title(Service service) {
		return service.terminating ? "Do not board" : service.destination;
	}

	private static String shortDescription(Service service) {
		return service.terminating ? "Not taking passengers" : service.description;
	}

	private void fill(int x, int y, int width, int height, int rgb) {
		g.setColor(new Color(rgb));
		g.fillRect(x, y, width, height);
	}

	private void center(String value, int x, int y, int w, int h, int size, int rgb) {
		MetroDisplayTexture.text(g, latin, fallback, value, new Color(rgb), x, y, w, h, (int) (size * 0.73), false);
	}

	private Font valueFont(String value, int size) {
		return (latin.canDisplayUpTo(value) == -1 ? latin : fallback).deriveFont((float) size);
	}

	private void text(String value, int x, int y, int width, int height, int size, int rgb) {
		if (value.isEmpty()) return;
		final TextLayout line = new TextLayout(value, valueFont(value, size), g.getFontRenderContext());
		final Graphics2D row = (Graphics2D) g.create();
		row.clipRect(x, y, width, height);
		row.translate(x, y + height / 2D + size * 0.34);
		row.scale(Math.min(1, width / line.getAdvance()), 1);
		row.setColor(new Color(rgb));
		line.draw(row, 0, 0);
		row.dispose();
	}
}
