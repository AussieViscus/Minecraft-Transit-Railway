package org.mtr.mod.sound;

import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.SOFTLoopPoints;

import javax.annotation.Nullable;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A complete one-shot recording with one optional, phase-matched sustain region.
 * All OpenAL operations run on Minecraft's sound executor, never on a game tick. */
public final class HornLoop {

	private static final Pattern POINTS = Pattern.compile("([0-9]{1,9}):([0-9]{1,9})");
	private final int start, end;
	private volatile boolean held;
	private volatile long sustainMillis = Long.MAX_VALUE;
	private Runnable update;
	private boolean installed, looping;

	private HornLoop(int start, int end) {
		this.start = start;
		this.end = end;
	}

	@Nullable
	public static HornLoop parse(String value) {
		final Matcher matcher = POINTS.matcher(value);
		if (!matcher.matches()) return null;
		final int start = Integer.parseInt(matcher.group(1)), end = Integer.parseInt(matcher.group(2));
		return start > 0 && end > start ? new HornLoop(start, end) : null;
	}

	public void bind(Runnable update) {
		this.update = update;
	}

	public void setHeld(boolean held) {
		if (this.held != held) {
			this.held = held;
			if (update != null) update.run();
		}
	}

	/** The motor mix can recover during the recorded valve release and decay. */
	boolean sounding(long elapsedMillis) {
		return held || elapsedMillis <= sustainMillis;
	}

	/** SOFT_loop_points is per buffer. Install before the very first attachment,
	 * including ATO blasts, and only enable looping on the individual held source. */
	public IntConsumer attach(int source, IntConsumer attach) {
		return buffer -> {
			installed = install(buffer);
			attach.accept(buffer);
			apply(source);
		};
	}

	private boolean install(int buffer) {
		if (!AL.getCapabilities().AL_SOFT_loop_points) return false;
		final int frameSize = AL10.alGetBufferi(buffer, AL10.AL_CHANNELS) * AL10.alGetBufferi(buffer, AL10.AL_BITS) / 8;
		if (frameSize <= 0) return false;
		final int frames = AL10.alGetBufferi(buffer, AL10.AL_SIZE) / frameSize;
		if (end >= frames) return false;
		final int rate = AL10.alGetBufferi(buffer, AL10.AL_FREQUENCY);
		if (rate > 0) sustainMillis = end * 1000L / rate;
		final int[] points = new int[2];
		AL11.alGetBufferiv(buffer, SOFTLoopPoints.AL_LOOP_POINTS_SOFT, points);
		if (points[0] == start && points[1] == end) return true;
		// Never replace a different loop on a shared resource.
		if (points[0] != 0 || points[1] != frames) return false;
		AL11.alBufferiv(buffer, SOFTLoopPoints.AL_LOOP_POINTS_SOFT, new int[]{start, end});
		// A resource already attached by a different sound may be read-only.
		return AL10.alGetError() == AL10.AL_NO_ERROR;
	}

	public void apply(int source) {
		final boolean sustain = held;
		if (!installed || looping == sustain) return;
		looping = sustain;
		AL10.alSourcei(source, AL10.AL_LOOPING, sustain ? AL10.AL_TRUE : AL10.AL_FALSE);
		if (!sustain) {
			// A short hold can end before the last cycle. Seek to the identical
			// phase there, then let the original closing valve and tail finish.
			final int offset = AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET);
			if (offset > 0 && offset < start) AL10.alSourcei(source, AL11.AL_SAMPLE_OFFSET, releaseOffset(offset));
		}
	}

	int releaseOffset(int offset) {
		return offset >= start ? offset : start + Math.floorMod(offset - start, end - start);
	}
}
