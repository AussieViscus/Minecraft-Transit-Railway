package org.mtr.mod.client;

import org.mtr.mod.data.MetroDisplay;
import org.mtr.mod.data.MetroDisplay.Page;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.TextLayout;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;

/** Rasterises a complete message once on MTR's texture worker. Moving signs use a
 * viewport over the resulting texture, never a stream of new textures per frame. */
public final class MetroDisplayTexture {

	public static final int ROW_COLUMNS = 480;
	private static final int PITCH = 4;
	private static final int LCD_WIDTH = 1440;
	private static final int LCD_HEIGHT = 140;
	private static final Color GLASS = new Color(0x11151C);
	private static final Color WHITE = new Color(0xF6F9FF);
	private static final Color DIM = new Color(0xC4D4EB);
	private static final Color AMBER = new Color(0xFFB24C);
	private static final Color LEMON = new Color(0xEDFA84);

	private MetroDisplayTexture() {
	}

	public static BufferedImage paint(Page page, Font font, Font fallback) {
		if (page.window == 0) {
			return lcd(page, font, fallback);
		}

		final boolean dots = page.stock == MetroDisplay.Stock.XTRAPOLIS;
		final boolean xt2 = page.stock == MetroDisplay.Stock.XTRAPOLIS_200;
		final int height = (dots ? 9 : xt2 ? 16 : page.stock == MetroDisplay.Stock.COMENG ? 18 : 22) * PITCH;
		final int width = page.width * PITCH;
		final BufferedImage line = canvas(width, height);
		final Graphics2D g = graphics(line);
		if (dots && page.text.codePoints().allMatch(MetroDisplayTexture::hasGlyph)) {
			for (int i = 0; i < page.text.length(); i++) {
				final long pattern = glyph(page.text.charAt(i));
				for (int y = 0; y < 7; y++) {
					for (int x = 0; x < 5; x++) {
						if ((pattern & (1L << ((6 - y) * 8 + 4 - x))) != 0) {
							final int left = (6 * i + x) * PITCH;
							final int top = (y + 1) * PITCH;
							g.setColor(new Color(0xA06426));
							g.fillRect(left, top, PITCH, PITCH);
							g.setColor(AMBER);
							g.fillRoundRect(left, top, 3, 3, 2, 2);
							g.setColor(new Color(0xFFDC84));
							g.fillRect(left + 1, top + 1, 2, 2);
						}
					}
				}
			}
		} else {
			final boolean siemens = page.stock == MetroDisplay.Stock.SIEMENS;
			text(g, font, fallback, page.text, siemens ? WHITE : AMBER, 0, 0, width, height, (int) (height * (dots || xt2 ? .82 : siemens ? .72 : .69)), true);
			// A low-contrast grid keeps the apertures legible at oblique angles.
			g.setColor(new Color(0x11151C, false).darker());
			g.setComposite(java.awt.AlphaComposite.SrcOver.derive(siemens ? .12F : .25F));
			for (int x = 3; x < width; x += PITCH) {
				g.drawLine(x, 0, x, height);
			}
			for (int y = 3; y < height; y += PITCH) {
				g.drawLine(0, y, width, y);
			}
		}
		g.dispose();
		if (page.width <= ROW_COLUMNS) {
			return line;
		}

		// Wrap the long line into rows to fit even the lowest texture-resolution setting.
		final int rowWidth = ROW_COLUMNS * PITCH;
		final int rows = (width + rowWidth - 1) / rowWidth;
		final BufferedImage wrapped = canvas(rowWidth, rows * height);
		final Graphics2D copy = wrapped.createGraphics();
		for (int row = 0; row < rows; row++) {
			copy.drawImage(line, -row * rowWidth, row * height, null);
		}
		copy.dispose();
		return wrapped;
	}

	static BufferedImage canvas(int width, int height) {
		final BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		final Graphics2D g = image.createGraphics();
		g.setColor(GLASS);
		g.fillRect(0, 0, width, height);
		g.dispose();
		return image;
	}

	static Graphics2D graphics(BufferedImage image) {
		final Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		return g;
	}

	static void text(Graphics2D g, Font font, Font fallback, String value, Color color, int x, int y, int w, int h, int caps, boolean stretch) {
		if (value.isEmpty() || w <= 0 || h <= 0) {
			return;
		}
		final Font family = font.canDisplayUpTo(value) == -1 ? font : fallback.canDisplayUpTo(value) == -1 ? fallback : new Font(Font.SANS_SERIF, Font.PLAIN, 1);
		final TextLayout layout = new TextLayout(value, family.deriveFont(100F), g.getFontRenderContext());
		final Rectangle2D box = layout.getBounds();
		if (box.isEmpty()) {
			return;
		}
		final double scaleY = Math.min(caps / 73D, (h - 2) / box.getHeight());
		final double scaleX = Math.min(scaleY * (stretch ? 1.12 : 1), (w - 1) / box.getWidth());
		final Graphics2D copy = (Graphics2D) g.create();
		copy.translate(x + (w - box.getWidth() * scaleX) / 2, y + (h - box.getHeight() * scaleY) / 2);
		copy.scale(scaleX, scaleY);
		copy.setColor(color);
		layout.draw(copy, (float) -box.getX(), (float) -box.getY());
		copy.dispose();
	}

	private static BufferedImage lcd(Page page, Font font, Font fallback) {
		final BufferedImage panel = canvas(LCD_WIDTH, LCD_HEIGHT);
		final Graphics2D g = graphics(panel);
		final Color route = lineColor(page.color);
		final Color ink = brightness(route) > 145 ? GLASS : WHITE;
		final boolean siemens = page.stock == MetroDisplay.Stock.SIEMENS;
		if (page.layout == MetroDisplay.Layout.STOPS) {
			final int count = page.stops.size();
			final int start = 96;
			final int end = siemens ? 1158 : 1214;
			final int pitch = (end - start) / count;
			g.setColor(route);
			g.fillRect(start, 64, end - start, 12);
			// Continuation mark and a dedicated destination cell, as on the
			// four-stop Siemens and seven-stop Alstom Comeng strips.
			g.fillRect(end + 9, 64, 8, 12);
			g.fillRect(end + 24, 64, 5, 12);
			g.fillRect(end + 40, 64, 90, 12);
			g.fillRect(end + 125, 50, 7, 40);
			g.fillRect(start - 23, 64, 12, 12);
			g.fillRect(start - 43, 64, 8, 12);
			final int marker = page.atStation ? start + pitch / 2 : start + 13;
			g.setColor(WHITE);
			g.fillOval(marker - 13, 57, 26, 26);
			g.setColor(GLASS);
			g.fillOval(marker - 9, 61, 18, 18);
			for (int i = 0; i < count; i++) {
				final int cx = start + pitch * i + pitch / 2;
				final int y = i % 2 == 0 ? 3 : 88;
				// Constrain the two staggered rows independently. Leave space for the
				// Next/Now badge, plus a fixed cell for the terminus, regardless of the number of stops.
				final int half = (int) (pitch * .92);
				final int x = Math.max(i == 1 ? start + pitch / 2 + 48 : 4, cx - half);
				final int labelWidth = Math.min(end + 10, cx + half) - x;
				final boolean highlight = i == 0 && siemens;
				if (i != 0 || !page.atStation) {
					g.setColor(route);
					g.fillRect(cx - 3, i % 2 == 0 ? 55 : 74, 6, 11);
				}
				if (i == 0) {
					if (highlight) {
						g.setColor(route);
						g.fillRoundRect(x, y, labelWidth, 48, 6, 6);
					}
					g.setColor(WHITE);
					g.fillRoundRect(cx - 42, 90, 84, 42, 5, 5);
					g.fillPolygon(new int[]{cx - 7, cx, cx + 7}, new int[]{92, 82, 92}, 3);
					text(g, font, fallback, page.atStation ? "Now" : "Next", GLASS, cx - 40, 90, 80, 41, 22, false);
				}
				text(g, font, fallback, page.stops.get(i), highlight ? ink : DIM, x + 5, y, labelWidth - 10, 48, siemens ? 31 : 27, false);
			}
			g.setColor(route);
			final int ax = start + pitch;
			g.fillPolygon(new int[]{ax - 10, ax + 5, ax - 10, ax - 1, ax + 14, ax - 1}, new int[]{57, 70, 83, 83, 70, 57}, 6);
			text(g, font, fallback, "To " + page.text, siemens ? WHITE : DIM, end + 14, siemens ? 4 : 85, LCD_WIDTH - end - 23, 52, siemens ? 28 : 22, false);
		} else if (page.layout == MetroDisplay.Layout.WELCOME) {
			text(g, font, fallback, page.text, WHITE, 20, 0, 1400, 140, 88, false);
		} else if (siemens) {
			if (page.layout == MetroDisplay.Layout.NEXT) {
				text(g, font, fallback, "Next", new Color(0x72EEAC), 25, 4, 150, 66, 38, false);
				text(g, font, fallback, "Stop:", new Color(0x72EEAC), 25, 66, 150, 66, 38, false);
				text(g, font, fallback, page.text, LEMON, 187, 0, 1227, 140, 94, false);
			} else {
				text(g, font, fallback, page.layout == MetroDisplay.Layout.TO ? page.text + " Train" : page.text, page.layout == MetroDisplay.Layout.TO ? LEMON : WHITE, 20, 0, 1400, 140, 94, false);
			}
		} else {
			final String legend = page.layout == MetroDisplay.Layout.TO ? "To" : page.atStation ? "Now" : "Next";
			text(g, font, fallback, legend, WHITE, 10, 0, 184, 140, 46, false);
			final FontMetrics fm = g.getFontMetrics(font.deriveFont(92F));
			final int box = Math.max(320, Math.min(1200, fm.stringWidth(page.text) + 72));
			g.setColor(route);
			g.fillRoundRect(210, 9, box, 122, 12, 12);
			text(g, font, fallback, page.text, ink, 230, 14, box - 40, 111, 72, false);
		}
		g.dispose();
		return panel;
	}

	private static int brightness(Color c) {
		return (299 * c.getRed() + 587 * c.getGreen() + 114 * c.getBlue()) / 1000;
	}

	private static Color lineColor(int rgb) {
		final Color line = new Color(rgb);
		return brightness(line) < 45 ? new Color(0x34AFED) : line;
	}

	private static boolean hasGlyph(int codePoint) {
		return codePoint == ' ' || glyph(codePoint) != 0;
	}

	/** 5 x 7, one byte per scanline, left to right. The X'Trapolis 100 uses capitals. */
	private static long glyph(int c) {
		switch (c) {
			case 'A': return 0x0E11111F111111L;
			case 'B': return 0x1E11111E11111EL;
			case 'C': return 0x0F10101010100FL;
			case 'D': return 0x1E11111111111EL;
			case 'E': return 0x1F10101E10101FL;
			case 'F': return 0x1F10101E101010L;
			case 'G': return 0x0F10101711110FL;
			case 'H': return 0x1111111F111111L;
			case 'I': return 0x0E04040404040EL;
			case 'J': return 0x0702020202120CL;
			case 'K': return 0x11121418141211L;
			case 'L': return 0x1010101010101FL;
			case 'M': return 0x111B1515111111L;
			case 'N': return 0x11191513111111L;
			case 'O': return 0x0E11111111110EL;
			case 'P': return 0x1E11111E101010L;
			case 'Q': return 0x0E11111115120DL;
			case 'R': return 0x1E11111E141211L;
			case 'S': return 0x0F10100E01011EL;
			case 'T': return 0x1F040404040404L;
			case 'U': return 0x1111111111110EL;
			case 'V': return 0x11111111110A04L;
			case 'W': return 0x1111111515150AL;
			case 'X': return 0x11110A040A1111L;
			case 'Y': return 0x11110A04040404L;
			case 'Z': return 0x1F01020408101FL;
			case '0': return 0x0E11131519110EL;
			case '1': return 0x040C040404040EL;
			case '2': return 0x0E11010204081FL;
			case '3': return 0x1E01010E01011EL;
			case '4': return 0x02060A121F0202L;
			case '5': return 0x1F10101E01011EL;
			case '6': return 0x0E10101E11110EL;
			case '7': return 0x1F010204080808L;
			case '8': return 0x0E11110E11110EL;
			case '9': return 0x0E11110F01010EL;
			case '-': return 0x0000001F000000L;
			case '.': return 0x00000000000606L;
			case ',': return 0x00000000000408L;
			case '/': return 0x01010204081010L;
			case ':': return 0x00040400040400L;
			case '\'': return 0x04040800000000L;
			case '&': return 0x0C12140815120DL;
			case '(': return 0x02040808080402L;
			case ')': return 0x08040202020408L;
			default: return 0;
		}
	}
}
