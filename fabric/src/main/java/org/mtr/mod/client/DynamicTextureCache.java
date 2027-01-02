package org.mtr.mod.client;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2LongArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2LongMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectIterator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.config.Config;
import org.mtr.mod.config.LanguageDisplay;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.HcmtTrip;
import org.mtr.mod.data.MetroDisplay;
import org.mtr.mod.render.MainRenderer;
import org.mtr.mod.render.MoreRenderLayers;

import javax.annotation.Nullable;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.text.AttributedString;
import java.util.Arrays;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Supplier;

public class DynamicTextureCache implements IGui {

	private volatile DisplayFonts fonts = new DisplayFonts();
	private volatile long generation;

	private final Object2ObjectLinkedOpenHashMap<String, DynamicResource> dynamicResources = new Object2ObjectLinkedOpenHashMap<>();
	private final ObjectOpenHashSet<String> generatingResources = new ObjectOpenHashSet<>();
	private final Queue<Runnable> resourceRegistryQueue = new ConcurrentLinkedQueue<>();
	private final Object2LongArrayMap<Identifier> deletedResources = new Object2LongArrayMap<>();

	public static DynamicTextureCache instance = new DynamicTextureCache();

	public static final float LINE_HEIGHT_MULTIPLIER = 1.25F;
	private static final int COOLDOWN_TIME = 10000; // Images not requested within the last 10 seconds will be unregistered
	private static final Identifier DEFAULT_BLACK_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/black.png");
	private static final Identifier DEFAULT_WHITE_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/white.png");
	private static final Identifier DEFAULT_TRANSPARENT_RESOURCE = new Identifier(Init.MOD_ID, "textures/block/transparent.png");
	private static final int MAX_IMAGE_SIZE = 2048;

	/**
	 * Clear all asset-related cache and mark all dynamic textures to be drawn.
	 */
	public void reload() {
		fonts = new DisplayFonts();
		refresh();
	}

	public void prepareFonts(Executor executor) {
		RouteMapGenerator.setConstants();
		executor.execute(fonts::prepare);
	}

	/**
	 * Mark all dynamic textures to be redrawn.
	 */
	public void refresh() {
		generation++;
		Init.LOGGER.debug("Refreshing dynamic resources; {} textures in memory; {} textures queued to be destroyed", dynamicResources.size(), deletedResources.size());
		dynamicResources.values().forEach(dynamicResource -> dynamicResource.needsRefresh = true);
		generatingResources.clear();
	}

	public void tick() {
		processRegistrations();
		final long currentTimeMillis = System.currentTimeMillis();
		final ObjectIterator<DynamicResource> resources = dynamicResources.values().iterator();
		while (resources.hasNext()) {
			final DynamicResource checkDynamicResource = resources.next();
			if (checkDynamicResource.expiryTime < currentTimeMillis) {
				checkDynamicResource.remove();
				deletedResources.put(checkDynamicResource.identifier, currentTimeMillis + COOLDOWN_TIME);
				resources.remove();
			}
		}

		final ObjectIterator<Object2LongMap.Entry<Identifier>> deleted = deletedResources.object2LongEntrySet().fastIterator();
		while (deleted.hasNext()) {
			final Object2LongMap.Entry<Identifier> entry = deleted.next();
			if (entry.getLongValue() < currentTimeMillis) {
				MinecraftClient.getInstance().getTextureManager().destroyTexture(entry.getKey());
				deleted.remove();
			}
		}
	}

	public DynamicResource getMetroDisplay(MetroDisplay.Page page) {
		return getPanel(page.key, loaded -> MetroDisplayTexture.paint(page, loaded.latin, loaded.cjk));
	}

	public DynamicResource getMetroPid(MetroPidTexture.Page page) {
		return getPanel(page.key, loaded -> MetroPidTexture.paint(page, loaded.latin, loaded.cjk));
	}

	public DynamicResource getMetroPidClock(MetroPidTexture.Page page) {
		return getPanel(page.clockKey, loaded -> MetroPidTexture.paint(page, loaded.latin, loaded.cjk, true));
	}

	/** Prepare both sides of a platform transition. Keep the normal trip available
	 * even on a long platform or when a train stops at a signal mid-platform. */
	public DynamicResource getHcmtDisplay(HcmtTrip trip, boolean map, boolean opposite, int doors, long now) {
		final HcmtTrip.Page current = trip.page(map, opposite, doors, now);
		final HcmtTrip.Page ordinary = trip.normalPage(map, opposite, doors, now + 500);
		if (ordinary != current) getHcmtDisplay(ordinary);
		final HcmtTrip.Page upcoming = trip.upcomingExpress(map, opposite);
		if (upcoming != null) getHcmtDisplay(upcoming);
		final DynamicResource image = getHcmtDisplay(current);
		// If a client first received the path at the platform edge, continue
		// showing the normal page until the worker supplies the new image.
		return image == DefaultRenderingColor.TRANSPARENT.dynamicResource && !current.passing.isEmpty() ?
				getHcmtDisplay(trip.normalPage(map, opposite, doors, now)) : image;
	}

	private DynamicResource getHcmtDisplay(HcmtTrip.Page page) {
		return getPanel(page.key, loaded -> HcmtTripTexture.paint(page, loaded.latin, loaded.cjk));
	}

	private DynamicResource getPanel(String key, Function<DisplayFonts, BufferedImage> painter) {
		return getResource(key, () -> copyPanel(painter.apply(fonts.load())), DefaultRenderingColor.TRANSPARENT);
	}

	private static NativeImage copyPanel(BufferedImage panel) {
		final int width = panel.getWidth();
		final int height = panel.getHeight();
		final NativeImage image = new NativeImage(NativeImageFormat.getAbgrMapped(), width, height, false);
		final int[] row = new int[width];
		for (int y = 0; y < height; y++) {
			// Both PID painters create opaque TYPE_INT_RGB canvases. Reading
			// a packed row avoids a colour conversion per pixel and respects
			// the raster's stride and origin even for subimages.
			if (panel.getType() == BufferedImage.TYPE_INT_RGB) {
				panel.getRaster().getDataElements(0, y, width, 1, row);
			} else {
				panel.getRGB(0, y, width, 1, row, 0, width);
			}
			for (int x = 0; x < width; x++) {
				final int rgb = row[x];
				image.setPixelColor(x, y, 0xFF000000 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF));
			}
		}
		return image;
	}

	public DynamicResource getPixelatedText(String text, int textColor, int maxWidth, double cjkSizeRatio, boolean fullPixel) {
		final String key = new StringBuilder("pixelated_text_").append(text).append('_').append(textColor).append('_').append(maxWidth).append('_').append(cjkSizeRatio).append('_').append(fullPixel).toString();
		return getResource(key, () -> RouteMapGenerator.generatePixelatedText(text, textColor, maxWidth, cjkSizeRatio, fullPixel), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getColorStrip(long platformId) {
		return getResource(String.format("color_%s", platformId), () -> RouteMapGenerator.generateColorStrip(platformId), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getStationName(String stationName, float aspectRatio) {
		return getResource(String.format("station_name_%s_%s", stationName, aspectRatio), () -> RouteMapGenerator.generateStationName(stationName, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getTallStationName(int textColor, String stationName, int stationColor, float aspectRatio) {
		return getResource(String.format("tall_station_name_%s_%s_%s_%s", textColor, stationName, stationColor, aspectRatio), () -> RouteMapGenerator.generateTallStationName(textColor, stationName, stationColor, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getStationNameEntrance(int textColor, String stationName, float aspectRatio) {
		return getResource(String.format("station_name_entrance_%s_%s_%s", textColor, stationName, aspectRatio), () -> RouteMapGenerator.generateStationNameEntrance(textColor, stationName, aspectRatio), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getSingleRowStationName(long platformId, float aspectRatio) {
		return getResource(String.format("single_row_station_name_%s_%s", platformId, aspectRatio), () -> RouteMapGenerator.generateSingleRowStationName(platformId, aspectRatio), DefaultRenderingColor.WHITE);
	}

	public DynamicResource getSignText(String text, IGui.HorizontalAlignment horizontalAlignment, float paddingScale, int backgroundColor, int textColor) {
		return getResource(String.format("sign_text_%s_%s_%s_%s_%s", text, horizontalAlignment, paddingScale, backgroundColor, textColor), () -> RouteMapGenerator.generateSignText(text, horizontalAlignment, paddingScale, backgroundColor, textColor), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getLiftPanelDisplay(String originalText, int textColor) {
		return getResource(String.format("lift_panel_display_%s", originalText), () -> RouteMapGenerator.generateLiftPanel(originalText, textColor), DefaultRenderingColor.BLACK);
	}

	public DynamicResource getExitSignLetter(String exitLetter, String exitNumber, int backgroundColor) {
		return getResource(String.format("exit_sign_letter_%s_%s", exitLetter, exitNumber), () -> RouteMapGenerator.generateExitSignLetter(exitLetter, exitNumber, backgroundColor), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getRouteSquare(int color, String routeName, IGui.HorizontalAlignment horizontalAlignment) {
		return getResource(String.format("route_square_%s_%s_%s", color, routeName, horizontalAlignment), () -> RouteMapGenerator.generateRouteSquare(color, routeName, horizontalAlignment), DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getDirectionArrow(long platformId, boolean hasLeft, boolean hasRight, IGui.HorizontalAlignment horizontalAlignment, boolean showToString, float paddingScale, float aspectRatio, int backgroundColor, int textColor, int transparentColor) {
		return getResource(String.format("direction_arrow_%s_%s_%s_%s_%s_%s_%s_%s_%s_%s", platformId, hasLeft, hasRight, horizontalAlignment, showToString, paddingScale, aspectRatio, backgroundColor, textColor, transparentColor), () -> RouteMapGenerator.generateDirectionArrow(platformId, hasLeft, hasRight, horizontalAlignment, showToString, paddingScale, aspectRatio, backgroundColor, textColor, transparentColor), transparentColor == 0 && backgroundColor == ARGB_WHITE ? DefaultRenderingColor.WHITE : DefaultRenderingColor.TRANSPARENT);
	}

	public DynamicResource getRouteMap(long platformId, boolean vertical, boolean flip, float aspectRatio, boolean transparentWhite) {
		return getResource(String.format("route_map_%s_%s_%s_%s_%s", platformId, vertical, flip, aspectRatio, transparentWhite), () -> RouteMapGenerator.generateRouteMap(platformId, vertical, flip, aspectRatio, transparentWhite), transparentWhite ? DefaultRenderingColor.TRANSPARENT : DefaultRenderingColor.WHITE);
	}

	public byte[] getTextPixels(String text, int[] dimensions, int fontSizeCjk, int fontSize) {
		return getTextPixels(text, dimensions, Integer.MAX_VALUE, (int) (Math.max(fontSizeCjk, fontSize) * LINE_HEIGHT_MULTIPLIER), fontSizeCjk, fontSize, 0, null);
	}

	public byte[] getTextPixels(String text, int[] dimensions, int maxWidth, int maxHeight, int fontSizeCjk, int fontSize, int padding, @Nullable IGui.HorizontalAlignment horizontalAlignment) {
		if (maxWidth <= 0) {
			dimensions[0] = 0;
			dimensions[1] = 0;
			return new byte[0];
		}

		final DisplayFonts loaded = fonts.load();
		final Font font = loaded.latin;
		final Font fontCjk = loaded.cjk;
		final boolean oneRow = horizontalAlignment == null;
		final String[] defaultTextSplit = IGui.textOrUntitled(text).split("\\|");
		final String[] textSplit;
		if (Config.getClient().getLanguageDisplay() == LanguageDisplay.NORMAL) {
			textSplit = defaultTextSplit;
		} else {
			final String[] tempTextSplit = Arrays.stream(defaultTextSplit).filter(textPart -> IGui.isCjk(textPart) == (Config.getClient().getLanguageDisplay() == LanguageDisplay.CJK_ONLY)).toArray(String[]::new);
			textSplit = tempTextSplit.length == 0 ? defaultTextSplit : tempTextSplit;
		}
		final AttributedString[] attributedStrings = new AttributedString[textSplit.length];
		final int[] textWidths = new int[textSplit.length];
		final int[] fontSizes = new int[textSplit.length];
		final FontRenderContext context = new FontRenderContext(new AffineTransform(), false, false);
		int width = 0;
		int height = 0;

		for (int index = 0; index < textSplit.length; index++) {
			final int newFontSize = IGui.isCjk(textSplit[index]) || font.canDisplayUpTo(textSplit[index]) >= 0 ? fontSizeCjk : fontSize;
			attributedStrings[index] = new AttributedString(textSplit[index]);
			fontSizes[index] = newFontSize;

			final Font fontSized = font.deriveFont(Font.PLAIN, newFontSize);
			final Font fontCjkSized = fontCjk.deriveFont(Font.PLAIN, newFontSize);

			for (int characterIndex = 0; characterIndex < textSplit[index].length(); characterIndex++) {
				final char character = textSplit[index].charAt(characterIndex);
				final Font newFont;
				if (fontSized.canDisplay(character)) {
					newFont = fontSized;
				} else if (fontCjkSized.canDisplay(character)) {
					newFont = fontCjkSized;
				} else {
					Font defaultFont = null;
					for (final Font testFont : GraphicsEnvironment.getLocalGraphicsEnvironment().getAllFonts()) {
						if (testFont.canDisplay(character)) {
							defaultFont = testFont;
							break;
						}
					}
					newFont = (defaultFont == null ? new Font(null) : defaultFont).deriveFont(Font.PLAIN, newFontSize);
				}
				textWidths[index] += newFont.getStringBounds(textSplit[index].substring(characterIndex, characterIndex + 1), context).getBounds().width;
				attributedStrings[index].addAttribute(TextAttribute.FONT, newFont, characterIndex, characterIndex + 1);
			}

			if (oneRow) {
				if (index > 0) {
					width += padding;
				}
				width += textWidths[index];
				height = Math.max(height, (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER));
			} else {
				width = Math.max(width, Math.min(maxWidth, textWidths[index]));
				height += (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER);
			}
		}

		int textOffset = 0;
		final int imageHeight = Math.min(height, maxHeight);
		final BufferedImage image = new BufferedImage(width + (oneRow ? 0 : padding * 2), imageHeight + (oneRow ? 0 : padding * 2), BufferedImage.TYPE_BYTE_GRAY);
		final Graphics2D graphics2D = image.createGraphics();
		graphics2D.setColor(Color.WHITE);
		graphics2D.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		for (int index = 0; index < textSplit.length; index++) {
			if (oneRow) {
				graphics2D.drawString(attributedStrings[index].getIterator(), textOffset, height / LINE_HEIGHT_MULTIPLIER);
				textOffset += textWidths[index] + padding;
			} else {
				final float scaleY = (float) imageHeight / height;
				final float textWidth = Math.min(maxWidth, textWidths[index] * scaleY);
				final float scaleX = textWidth / textWidths[index];
				final AffineTransform stretch = new AffineTransform();
				stretch.concatenate(AffineTransform.getScaleInstance(scaleX, scaleY));
				graphics2D.setTransform(stretch);
				graphics2D.drawString(attributedStrings[index].getIterator(), horizontalAlignment.getOffset(0, textWidth - width) / scaleY + padding / scaleX, textOffset + fontSizes[index] + padding / scaleY);
				textOffset += (int) (fontSizes[index] * LINE_HEIGHT_MULTIPLIER);
			}
		}

		dimensions[0] = width + (oneRow ? 0 : padding * 2);
		dimensions[1] = imageHeight + (oneRow ? 0 : padding * 2);
		final byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
		graphics2D.dispose();
		image.flush();
		return pixels;
	}

	private void processRegistrations() {
		Runnable task;
		while ((task = resourceRegistryQueue.poll()) != null) {
			task.run();
		}
	}

	private DynamicResource getResource(String key, Supplier<NativeImage> supplier, DefaultRenderingColor defaultRenderingColor) {
		processRegistrations();
		final DynamicResource dynamicResource = dynamicResources.get(key);

		if (dynamicResource != null && !dynamicResource.needsRefresh) {
			dynamicResource.expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
			return dynamicResource;
		}

		if (generatingResources.contains(key)) {
			return defaultRenderingColor.dynamicResource;
		}

		RouteMapGenerator.setConstants();
		generatingResources.add(key);
		final long requestedGeneration = generation;
		MainRenderer.WORKER_THREAD.scheduleDynamicTextures(() -> {
			if (requestedGeneration != generation) {
				return;
			}
			final NativeImage nativeImage;
			try {
				nativeImage = supplier.get();
			} catch (Exception e) {
				// A transient failure must not suppress this key until F3+T.
				resourceRegistryQueue.add(() -> {
					if (requestedGeneration == generation) {
						generatingResources.remove(key);
						if (dynamicResource != null) {
							dynamicResource.needsRefresh = true;
						}
					}
				});
				throw e;
			}
			resourceRegistryQueue.add(() -> {
				// Reloads and data refreshes can request the same key again.
				// Only publish the current result and retire its own request.
				if (requestedGeneration != generation) {
					if (nativeImage != null) {
						nativeImage.close();
					}
					return;
				}
				generatingResources.remove(key);
				final DynamicResource previous;
				if (nativeImage != null) {
					final NativeImage newNativeImage;
					final int newMaxImageSize = MAX_IMAGE_SIZE * (int) Math.pow(2, Config.getClient().getDynamicTextureResolution());
					if (nativeImage.getWidth() > newMaxImageSize || nativeImage.getHeight() > newMaxImageSize) {
						final int width = Math.min(newMaxImageSize, nativeImage.getWidth());
						final int height = Math.min(newMaxImageSize, nativeImage.getHeight());
						newNativeImage = new NativeImage(NativeImageFormat.getAbgrMapped(), width, height, false);
						for (int y = 0; y < height; y++) {
							for (int x = 0; x < width; x++) {
								newNativeImage.setPixelColor(x, y, nativeImage.getColor(x, y));
							}
						}
						nativeImage.close();
					} else {
						newNativeImage = nativeImage;
					}

					final NativeImageBackedTexture nativeImageBackedTexture = new NativeImageBackedTexture(newNativeImage);
					final Identifier identifier = new Identifier(Init.MOD_ID, "id_" + Init.randomString());
					MinecraftClient.getInstance().getTextureManager().registerTexture(identifier, new AbstractTexture(nativeImageBackedTexture.data));
					previous = dynamicResources.put(key, new DynamicResource(identifier, nativeImageBackedTexture));
				} else {
					previous = dynamicResources.remove(key);
				}
				if (previous != null) {
					previous.remove();
					deletedResources.put(previous.identifier, System.currentTimeMillis() + COOLDOWN_TIME);
				}
			});
		});

		if (dynamicResource == null) {
			return defaultRenderingColor.dynamicResource;
		} else {
			dynamicResource.expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
			dynamicResource.needsRefresh = false;
			return dynamicResource;
		}
	}

	public static class DynamicResource {

		private long expiryTime;
		private boolean needsRefresh;
		public final int width;
		public final int height;
		public final Identifier identifier;

		private DynamicResource(Identifier identifier, @Nullable NativeImageBackedTexture nativeImageBackedTexture) {
			this.identifier = identifier;
			expiryTime = System.currentTimeMillis() + COOLDOWN_TIME;
			if (nativeImageBackedTexture != null) {
				final NativeImage nativeImage = nativeImageBackedTexture.getImage();
				if (nativeImage != null) {
					width = nativeImage.getWidth();
					height = nativeImage.getHeight();
				} else {
					width = 16;
					height = 16;
				}
			} else {
				width = 16;
				height = 16;
			}
		}

		private void remove() {
			MainRenderer.cancelRender(identifier);
			MoreRenderLayers.removeFromCache(identifier);
		}
	}

	private enum DefaultRenderingColor {
		BLACK(DEFAULT_BLACK_RESOURCE),
		WHITE(DEFAULT_WHITE_RESOURCE),
		TRANSPARENT(DEFAULT_TRANSPARENT_RESOURCE);

		private final DynamicResource dynamicResource;

		DefaultRenderingColor(Identifier identifier) {
			dynamicResource = new DynamicResource(identifier, null);
		}
	}
}
