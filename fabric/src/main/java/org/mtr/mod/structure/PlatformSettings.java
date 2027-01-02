package org.mtr.mod.structure;

import javax.annotation.Nullable;

public final class PlatformSettings {
	public enum Finish { METROPOLITAN, REGIONAL, METRO_TUNNEL }
	/** Direction as seen from the deck facing the track. Ordinals are saved on the builder item. */
	public enum Screens {
		NONE, RIGHT, LEFT, XT2_RIGHT, XT2_LEFT;

		public boolean towardsRight() {
			return this == RIGHT || this == XT2_RIGHT;
		}

		boolean isXTrapolis200() {
			return this == XT2_RIGHT || this == XT2_LEFT;
		}
	}

	public static final PlatformSettings DEFAULT = new PlatformSettings(false, Finish.METROPOLITAN, Screens.NONE);
	public final boolean singleSided;
	public final Finish finish;
	public final Screens screens;

	public PlatformSettings(boolean singleSided, Finish finish, Screens screens) {
		this.singleSided = singleSided;
		this.finish = finish;
		this.screens = screens;
	}

	public int encode() {
		return (singleSided ? 1 : 0) | finish.ordinal() << 1 | screens.ordinal() << 3;
	}

	@Nullable
	public static PlatformSettings decode(int code) {
		final int finish = code >> 1 & 3, screens = code >>> 3;
		if (finish >= Finish.values().length || screens >= Screens.values().length) return null;
		return new PlatformSettings((code & 1) != 0, Finish.values()[finish], Screens.values()[screens]);
	}
}
