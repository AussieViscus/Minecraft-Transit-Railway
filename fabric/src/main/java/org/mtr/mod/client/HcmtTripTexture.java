package org.mtr.mod.client;

import org.mtr.mod.data.HcmtTrip;
import org.mtr.mod.data.HcmtTrip.Page;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.mtr.mod.client.MetroDisplayTexture.canvas;
import static org.mtr.mod.client.MetroDisplayTexture.graphics;
import static org.mtr.mod.client.MetroDisplayTexture.text;

/** Transverse and longitudinal passenger LCDs. The page carries the stock's service colour. */
public final class HcmtTripTexture {

	private static final Color INK = new Color(0x0A1421);
	private static final Color WHITE = new Color(0xF3F7FF);
	private static final Color PAST = new Color(0x8996A7);
	private static final Color RULE = new Color(0x495664);
	private static final int WIDTH = 1820;
	private static final int HEIGHT = 210;

	private HcmtTripTexture() {
	}

	public static BufferedImage paint(Page page, Font font, Font fallback) {
		final boolean strip = page.layout == HcmtTrip.Layout.MAP;
		final BufferedImage image = strip ? canvas(WIDTH, HEIGHT) : canvas(1020, 300);
		final Graphics2D g = graphics(image);
		if (page.destination.isEmpty()) {
			text(g, font, fallback, "Welcome to Metro", WHITE, 32, 0, image.getWidth() - 64, image.getHeight(), 71, false);
		} else if (strip && !page.names.isEmpty()) {
			map(g, page, font, fallback);
		} else {
			if (strip) {
				g.translate(553, 0);
				g.scale(0.7, 0.7);
			}
			if (!page.passing.isEmpty()) {
				text(g, font, fallback, "Express through", WHITE, 60, 22, 900, 65, 40, false);
				band(g, font, fallback, page.passing, 510, 174, 910, 86, page.colour);
			} else if (page.layout == HcmtTrip.Layout.STATION) {
				station(g, page, font, fallback);
			} else {
				final boolean subtitle = !page.secondary.isEmpty();
				band(g, font, fallback, page.destination, 510, subtitle ? 105 : 150, 905, 90, page.colour);
				if (subtitle) text(g, font, fallback, page.secondary, WHITE, 37, 180, 946, 86, 50, false);
			}
		}
		g.dispose();
		return image;
	}

	private static void station(Graphics2D g, Page page, Font font, Font fallback) {
		final boolean left = (page.doors & HcmtTrip.LEFT) != 0;
		final boolean right = (page.doors & HcmtTrip.RIGHT) != 0;
		final int center = 510 + (left ? 101 : 0) - (right ? 101 : 0);
		if (left) door(g, font, fallback, true);
		if (right) door(g, font, fallback, false);
		g.setColor(WHITE);
		g.fillRect(center - 147, 36, 294, 59);
		g.fillPolygon(new int[]{center - 13, center, center + 13}, new int[]{94, 107, 94}, 3);
		text(g, font, fallback, page.stopped ? "Now at" : "Next station", INK, center - 138, 36, 276, 59, 32, false);
		band(g, font, fallback, page.names.get(page.active), center, 182, 930 - (left ? 210 : 0) - (right ? 210 : 0), 87, page.colour);
	}

	private static Color foreground(Color band) {
		return 299 * band.getRed() + 587 * band.getGreen() + 114 * band.getBlue() >= 135000 ? INK : WHITE;
	}

	private static void band(Graphics2D g, Font font, Font fallback, String name, int center, int y, int max, int size, int colour) {
		final int width = Math.min(max, Math.max(385, g.getFontMetrics(font.deriveFont(114F)).stringWidth(name) + 75));
		final Color service = new Color(colour);
		g.setColor(service);
		g.fillRect(center - width / 2, y - 67, width, 134);
		text(g, font, fallback, name, foreground(service), center - width / 2 + 16, y - 62, width - 32, 124, size, false);
	}

	private static void door(Graphics2D g, Font font, Font fallback, boolean left) {
		final int x = left ? 20 : 805;
		g.setColor(RULE);
		g.fillRect(left ? 221 : 796, 48, 3, 204);
		text(g, font, fallback, "Doors open", WHITE, x, 63, 195, 40, 24, false);
		text(g, font, fallback, "this side", WHITE, x, 103, 195, 40, 24, false);
		final int base = x + (left ? 115 : 5);
		for (int i = 0; i < 2; i++) {
			g.setColor(WHITE);
			g.fillRect(base + i * 39, 161, 33, 68);
			g.setColor(INK);
			g.fillRect(base + 6 + i * 39, 168, 21, 25);
		}
		final int a = x + (left ? 9 : 187);
		final int step = left ? 1 : -1;
		g.setColor(WHITE);
		g.fillPolygon(new int[]{a, a + 36 * step, a + 57 * step, a + 28 * step, a + 90 * step, a + 90 * step, a + 28 * step, a + 57 * step, a + 36 * step},
				new int[]{195, 159, 159, 188, 188, 202, 202, 231, 231}, 9);
	}

	private static void map(Graphics2D g, Page page, Font font, Font fallback) {
		final Color service = new Color(page.colour);
		final Color ink = foreground(service);
		final Color line = ink == INK ? service : new Color((service.getRed() + 255) / 2, (service.getGreen() + 255) / 2, (service.getBlue() + 255) / 2);
		final boolean express = !page.passing.isEmpty();
		final int activeIndex = page.active + (express ? 1 : 0);
		final int count = page.names.size() + (express ? 1 : 0);
		final int pitch = (WIDTH - 100) / count;
		final int d = page.rightToLeft ? -1 : 1;
		final boolean tilted = count > 5;
		final int track = tilted ? 119 : 73;
		final int start = count == 1 ? WIDTH / 2 : page.rightToLeft ? WIDTH - 50 - pitch / 2 : 50 + pitch / 2;
		final int at = start + d * activeIndex * pitch;
		final int last = start + d * (count - 1) * pitch;
		final int end = last + (page.continues ? d * Math.min(pitch / 2, 175) : 0);

		g.setColor(RULE);
		g.fillRect(Math.min(start, at), track - 6, Math.abs(at - start), 12);
		g.setColor(line);
		g.fillRect(Math.min(at, end), track - 6, Math.abs(end - at), 12);
		if (page.continues) {
			g.fillPolygon(new int[]{end, end - 22 * d, end - 22 * d}, new int[]{track, track - 16, track + 16}, 3);
		} else {
			g.fillRect(last - 6, track - 15, 12, 30);
		}
		for (int i = 0; i < count; i++) {
			final int x = start + d * i * pitch;
			final boolean above = tilted || i % 2 == 0;
			final boolean active = i == activeIndex;
			final boolean passing = express && i == page.active;
			final String name = passing ? page.passing : page.names.get(express && i > page.active ? i - 1 : i);
			final Color color = i < activeIndex && !passing ? PAST : WHITE;
			g.setColor(active ? WHITE : i < activeIndex ? PAST : line);
			if (passing) {
				g.setColor(line);
				g.fillRect(Math.min(x, at), track - 6, pitch, 12);
				g.fillOval(x - 13, track - 13, 26, 26);
				g.setColor(INK);
				g.fillOval(x - 9, track - 9, 18, 18);
			} else if (active) {
				g.fillOval(x - 13, track - 13, 26, 26);
				g.setColor(INK);
				g.fillOval(x - 8, track - 8, 16, 16);
			} else {
				g.fillRect(x - 4, track - (above ? 15 : 0), 8, 15);
			}
			final Graphics2D label = (Graphics2D) g.create();
			label.translate(x, track);
			final int width;
			if (tilted) {
				// Centre the angled names over their ticks, including the extreme
				// ends of the panel. Text is rasterised upright on both walls.
				label.translate(0, -61);
				label.rotate(-Math.PI / 9);
				width = Math.min(201, pitch - 12);
			} else {
				label.translate(0, above ? -44 : 43);
				width = Math.min(482, pitch - 15);
			}
			final int size = tilted ? 26 : 31;
			if (active) {
				label.setColor(service);
				label.fillRect(-width / 2, -23, width, 46);
			}
			text(label, font, fallback, name, active ? ink : color, -width / 2 + 6, -21, width - 12, 42, size, false);
			label.dispose();
		}

		g.setColor(RULE);
		g.fillRect(22, 140, WIDTH - 44, 2);
		final String to = "To " + page.destination;
		final int box = Math.min(664, g.getFontMetrics(font.deriveFont(47F)).stringWidth(to) + 46);
		text(g, font, fallback, to, WHITE, 14, 145, box, 59, 33, false);
		g.setColor(RULE);
		g.fillRect(28 + box, 153, 2, 43);
		final String status = (page.stopped ? "Now at " : "Next station  ") + page.names.get(page.active);
		final String detail = express ? "Express through " + page.passing : page.secondary;
		text(g, font, fallback, detail, WHITE, box + 46, 145, 1025 - box, 59, 30, false);
		final int right = detail.isEmpty() ? WIDTH - 770 : 1100;
		text(g, font, fallback, status, line, right, 145, WIDTH - right - 20, 59, 31, false);
	}
}
