package org.mtr.mod.data;

import org.mtr.core.data.Position;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** The rail's base speed, the selected junction and its live and previously configured exits. */
public final class ApproachSpeedOptions {

	public static final ApproachSpeedOptions MISSING = new ApproachSpeedOptions(0, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap());

	public final int base;
	@Nullable public final Position approach;
	public final SignalPathNames names;
	public final SignalPaths paths;
	public final Map<Position, Integer> limits;

	public ApproachSpeedOptions(int base, @Nullable Position approach, SignalPathNames names, SignalPaths paths, Map<Position, Integer> limits) {
		this.base = base;
		this.approach = approach;
		this.names = names;
		this.paths = paths;
		this.limits = Collections.unmodifiableMap(new HashMap<>(limits));
	}
}
