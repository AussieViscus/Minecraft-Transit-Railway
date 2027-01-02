package org.mtr.mod.data;

/** All messages for one manual blast share an ID. ATO uses zero, a local
 * driver uses positive IDs and the server assigns negative IDs for listeners. */
public final class HornCommand {

	public static final int PRESS = 1, HOLD = 2, RELEASE = 3;
	private static final int HIGH_RANGE = 768;
	public final long id;
	public final int car, action;
	public final boolean high;

	public HornCommand(long id, int car, boolean high, int action) {
		this.id = id;
		this.car = car;
		this.high = high;
		this.action = action;
	}

	public HornCommand withAction(int action) {
		return new HornCommand(id, car, high, action);
	}

	/** Use the same radius for server delivery and the client's fade to silence. */
	public int audibleDistance() {
		return high ? HIGH_RANGE : HIGH_RANGE / 3;
	}

	public boolean matches(HornCommand other) {
		return id == other.id && car == other.car && high == other.high;
	}
}
