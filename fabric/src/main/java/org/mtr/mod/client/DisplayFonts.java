package org.mtr.mod.client;

import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.ResourceManagerHelper;
import org.mtr.mod.Init;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/** One pair of PID fonts per resource reload, shared by the decoder and texture worker. */
final class DisplayFonts {

	Font latin;
	Font cjk;

	// Creating the fonts only reads their tables. Initialize the glyph
	// rasterizer on the same worker before the first train requests a PID.
	void prepare() {
		load();
		final BufferedImage sample = MetroDisplayTexture.canvas(48, 24);
		final Graphics2D graphics = MetroDisplayTexture.graphics(sample);
		try {
			MetroDisplayTexture.text(graphics, latin, cjk, "M", Color.WHITE, 0, 0, 24, 24, 16, false);
			MetroDisplayTexture.text(graphics, cjk, latin, "車", Color.WHITE, 24, 0, 24, 24, 16, false);
		} finally {
			graphics.dispose();
			sample.flush();
		}
	}

	synchronized DisplayFonts load() {
		if (latin == null) {
			latin = read("font/noto-sans-semibold.ttf");
			cjk = read("font/noto-serif-cjk-tc-semibold.ttf");
		}
		return this;
	}

	private static Font read(String path) {
		final Font[] loaded = {null};
		ResourceManagerHelper.readResource(new Identifier(Init.MOD_ID, path), stream -> {
			try {
				loaded[0] = Font.createFont(Font.TRUETYPE_FONT, stream);
			} catch (Exception e) {
				Init.LOGGER.warn("Invalid display font {}, trying the bundled font", path, e);
			}
		});
		if (loaded[0] != null) {
			return loaded[0];
		}
		// A missing or damaged pack override must not spin the worker forever.
		try (InputStream stream = DisplayFonts.class.getResourceAsStream("/assets/" + Init.MOD_ID + "/" + path)) {
			if (stream != null) {
				return Font.createFont(Font.TRUETYPE_FONT, stream);
			}
		} catch (Exception e) {
			Init.LOGGER.error("Could not read bundled display font {}", path, e);
		}
		return new Font(Font.SANS_SERIF, Font.PLAIN, 1);
	}
}
