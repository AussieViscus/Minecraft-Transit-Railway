package org.mtr.mod.data;

import org.mtr.core.data.Position;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** Speeds for one rail direction, including any linked junction and its exits. */
public final class ApproachSpeedOptions {

	public static final ApproachSpeedOptions MISSING = new ApproachSpeedOptions(0, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap());

	public final int base, mediumSpeed;
	@Nullable public final Position approach;
	public final SignalPathNames names;
	public final SignalPaths paths;
	public final Map<Position, Integer> limits;

	public ApproachSpeedOptions(int base, @Nullable Position approach, SignalPathNames names, SignalPaths paths, Map<Position, Integer> limits) {
		this(base, 0, approach, names, paths, limits);
	}

	public ApproachSpeedOptions(int base, int mediumSpeed, @Nullable Position approach, SignalPathNames names, SignalPaths paths, Map<Position, Integer> limits) {
		this.base = base;
		this.mediumSpeed = mediumSpeed;
		this.approach = approach;
		this.names = names;
		this.paths = paths;
		this.limits = Collections.unmodifiableMap(new HashMap<>(limits));
	}
}
