package org.mtr.mod.structure;

import javax.annotation.Nullable;

/** Immutable tool settings. Left/right always look from the first click
 * towards the second, including when the rail was laid in reverse. */
public final class StructureSettings {
	public enum Kind { CONCRETE, STEEL, CITY_LOOP, METRO }
	public enum Tracks { SINGLE, SECOND_LEFT, SECOND_RIGHT }
	public enum Bed { BALLAST, SLAB }
	public enum Open { CLOSED, LEFT, RIGHT, BOTH }
	public enum Pier { CONCRETE, STEEL, NONE }
	public enum End { CONTINUE, ENTRANCE, STATION }
	public enum Clearance { BORE, MASTS, GANTRY }
	public enum BridgeStart { ELEVATED, GROUND }

	// Seven bits after bit 14 store the interval (8 to 64). Old tools
	// never set bit 22, so they retain the original obstruction checks.
	static final int GROUND_FLAG = 1 << 22;

	public static final StructureSettings DEFAULT = new StructureSettings(Kind.CONCRETE, Tracks.SINGLE, Bed.BALLAST, Open.CLOSED, Pier.CONCRETE, 24, End.CONTINUE, End.CONTINUE, Clearance.BORE);
	public final Kind kind;
	public final Tracks tracks;
	public final Bed bed;
	public final Open open;
	public final Pier pier;
	public final int interval;
	public final End start, end;
	public final Clearance clearance;
	public final BridgeStart bridgeStart;

	public StructureSettings(Kind kind, Tracks tracks, Bed bed, Open open, Pier pier, int interval, End start, End end, Clearance clearance) {
		this(kind, tracks, bed, open, pier, interval, start, end, clearance, BridgeStart.ELEVATED);
	}

	public StructureSettings(Kind kind, Tracks tracks, Bed bed, Open open, Pier pier, int interval, End start, End end, Clearance clearance, BridgeStart bridgeStart) {
		this.kind = kind;
		this.tracks = tracks;
		this.bed = bed;
		this.open = open;
		this.pier = pier;
		this.interval = interval;
		this.start = start;
		this.end = end;
		this.clearance = clearance;
		this.bridgeStart = tunnel() ? BridgeStart.ELEVATED : bridgeStart;
	}

	public boolean tunnel() {
		return kind == Kind.CITY_LOOP || kind == Kind.METRO;
	}

	public boolean pair() {
		return tracks != Tracks.SINGLE;
	}

	public boolean fittedBore() {
		return tunnel() && clearance == Clearance.BORE;
	}

	public boolean open(int side) {
		return open == Open.BOTH || open == (side < 0 ? Open.LEFT : Open.RIGHT);
	}

	public int encode() {
		return kind.ordinal() | tracks.ordinal() << 2 | bed.ordinal() << 4 | open.ordinal() << 5 | pier.ordinal() << 7 |
				start.ordinal() << 9 | end.ordinal() << 11 | clearance.ordinal() << 13 | interval << 15 |
				(bridgeStart == BridgeStart.GROUND ? GROUND_FLAG : 0);
	}

	@Nullable
	public static StructureSettings decode(int code) {
		final int tracks = code >> 2 & 3;
		final int pier = code >> 7 & 3;
		final int start = code >> 9 & 3;
		final int end = code >> 11 & 3;
		final int clearance = code >> 13 & 3;
		final int interval = (code & ~GROUND_FLAG) >>> 15;
		final boolean ground = (code & GROUND_FLAG) != 0;
		if (ground && (code & 3) >= Kind.CITY_LOOP.ordinal()) return null;
		if (tracks == 3 || pier == 3 || start == 3 || end == 3 || clearance == 3 || interval < 8 || interval > 64) return null;
		return new StructureSettings(Kind.values()[code & 3], Tracks.values()[tracks], Bed.values()[code >> 4 & 1],
				Open.values()[code >> 5 & 3], Pier.values()[pier], interval, End.values()[start], End.values()[end], Clearance.values()[clearance],
				ground ? BridgeStart.GROUND : BridgeStart.ELEVATED);
	}
}
