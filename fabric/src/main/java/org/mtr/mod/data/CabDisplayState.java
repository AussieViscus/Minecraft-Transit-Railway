package org.mtr.mod.data;

import org.mtr.core.data.VehicleExtraData;

/** One clock for both ends of a train. Ordinary vehicle snapshots must not restart the cycle. */
public final class CabDisplayState {

	// Approximate timing from the February 2026 Footscray departure, including the dark gap.
	private static final int HOLD = 5000;
	private static final int FADE = 850;
	private static final int DARK = 1300;
	private static final int PAGE = HOLD + 2 * FADE + DARK;

	private long routeId;
	private String terminus = "";
	private String secondary = "";
	private long startMillis;

	/** Destination-only panels read the same active leg without advancing or resetting either cab. */
	public static String steadyDestination(VehicleExtraData data, boolean onRoute, String defaultText) {
		final String destination = onRoute && data.getCabRouteId() != 0 ? data.getCabTerminus().trim() : "";
		return destination.isEmpty() ? fallback(defaultText) : destination;
	}

	private static String fallback(String defaultText) {
		return defaultText.isEmpty() ? "Not in service" : defaultText;
	}

	/** Start the new service even when the camera is inside a middle car and both cabs are culled. */
	void update(VehicleExtraData data, boolean onRoute, long millis) {
		final long id = onRoute ? data.getCabRouteId() : 0;
		final String destination = id == 0 ? "" : data.getCabTerminus().trim();
		final String message = destination.isEmpty() ? "" : data.getCabSecondaryText().trim();
		if (id != routeId || !destination.equals(terminus) || !message.equals(secondary) || millis < startMillis) {
			routeId = id;
			terminus = destination;
			secondary = message;
			startMillis = millis;
		}
	}

	/** Shared phase for opt-in rolling signs, independent of which cab is visible. */
	public long elapsedMillis(VehicleExtraData data, boolean onRoute, long millis) {
		update(data, onRoute, millis);
		return millis - startMillis;
	}

	public Frame sample(VehicleExtraData data, boolean onRoute, String defaultText, long millis) {
		update(data, onRoute, millis);
		if (terminus.isEmpty()) {
			return new Frame(fallback(defaultText), 255);
		}
		if (secondary.isEmpty() || secondary.equals(terminus)) {
			return new Frame(terminus, 255);
		}

		final long elapsed = millis - startMillis;
		final boolean firstPage = elapsed / PAGE % 2 == 0;
		final int time = (int) (elapsed % PAGE);
		if (time < HOLD) {
			return new Frame(firstPage ? terminus : secondary, 255);
		} else if (time < HOLD + FADE) {
			return new Frame(firstPage ? terminus : secondary, opacity(HOLD + FADE - time));
		} else if (time < HOLD + FADE + DARK) {
			return new Frame("", 0);
		} else {
			return new Frame(firstPage ? secondary : terminus, opacity(time - HOLD - FADE - DARK));
		}
	}

	private static int opacity(int time) {
		final double fraction = (double) time / FADE;
		return (int) Math.round(255 * fraction * fraction * (3 - 2 * fraction));
	}

	public static final class Frame {
		public final String text;
		public final int alpha;

		private Frame(String text, int alpha) {
			this.text = text;
			this.alpha = alpha;
		}

		/** The optimized renderer can draw the cab after text. Translucent glyphs then reveal the
		 * saloon or the landscape. Dim the LEDs against the dark matrix with opaque pixels. */
		public int ledColor(int color) {
			return 0xFF000000 | channel(color >> 16, 0x17) << 16 | channel(color >> 8, 0x1B) << 8 | channel(color, 0x22);
		}

		private int channel(int color, int unlit) {
			return ((color & 0xFF) * alpha + unlit * (255 - alpha) + 127) / 255;
		}
	}
}
