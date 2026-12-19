package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class SignalRouteSourceTest {

	private static final BlockPos JUNCTION = new BlockPos(-30, 71, 6);
	private static final BlockPos INCOMING = new BlockPos(-64, 59, 2);
	private static final Position EXIT = new Position(-10, 70, 3);
	private static final int PINK = SignalProfiles.DYE_COLORS[6];
	private static final int RED = SignalProfiles.DYE_COLORS[14];

	@Test
	void oldLinkedFacesKeepManualLabelsUntilConvertedIndividually() {
		final CompoundTag tag = new CompoundTag();
		tag.putLong("front_route_junction", JUNCTION.asLong());
		tag.putLong("back_route_junction", 0L);
		final SignalRouteSource front = SignalRouteSource.read(tag, false);
		assertTrue(front.manual);
		assertEquals(JUNCTION, front.junction);
		assertNull(front.approach);
		front.withMode(false).write(tag, false);
		assertEquals(front.withMode(false), SignalRouteSource.read(tag, false));
		assertFalse(SignalRouteSource.read(tag, false).manual);
		assertTrue(SignalRouteSource.read(tag, true).manual);
		assertEquals(BlockPos.fromLong(0), SignalRouteSource.read(tag, true).junction);
	}

	@Test
	void automaticChoicesSurviveModeChangesAndDoNotLeakBetweenFaces() {
		final CompoundTag tag = new CompoundTag();
		final SignalRouteSource front = new SignalRouteSource(JUNCTION, INCOMING, false, Collections.emptyMap()).withChoice(EXIT, RED);
		final SignalRouteSource back = SignalRouteSource.LOCAL.withChoice(EXIT, PINK);
		front.write(tag, false);
		back.write(tag, true);
		assertEquals(front, SignalRouteSource.read(tag, false));
		assertEquals(back, SignalRouteSource.read(tag, true));
		front.withMode(true).write(tag, false);
		assertEquals(front, SignalRouteSource.read(tag, false).withMode(false));
		assertThrows(UnsupportedOperationException.class, () -> front.choices.remove(EXIT));
		assertEquals(SignalRouteSource.LOCAL, back.withChoice(EXIT, SignalProfiles.DEFAULT_ROUTE));
		SignalRouteSource.LOCAL.write(tag, false);
		assertEquals(SignalRouteSource.LOCAL, SignalRouteSource.read(tag, false));
		assertEquals(back, SignalRouteSource.read(tag, true));
		assertFalse(tag.contains("front_route_choices"));
		assertFalse(tag.contains("front_route_approach"));
		assertFalse(tag.contains("front_route_junction"));
	}

	@Test
	void brokenChoicesAreIgnoredAndRepaintingDoesNotLoseLamps() {
		final CompoundTag tag = new CompoundTag();
		tag.putLongArray("front_route_choices", new long[]{0, 1, 3, -1, 4, (1L << 32) | RED, 42});
		assertEquals(SignalRouteSource.LOCAL, SignalRouteSource.read(tag, false));
		final SignalAppearance.Layout layout = SignalAppearance.Layout.VR_INDICATOR;
		final SignalProfiles profiles = new SignalProfiles(layout.defaults);
		final SignalAppearance custom = layout.defaults.withDisplays(SignalAppearance.State.PROCEED, "R", "040");
		profiles.set(RED, custom);
		profiles.write(tag, false);
		SignalRouteSource.LOCAL.write(tag, false);
		final SignalProfiles restored = SignalProfiles.read(tag, layout, false);
		assertArrayEquals(layout.defaults.encode(), restored.get(PINK).encode());
		assertArrayEquals(custom.encode(), restored.get(RED).encode());
	}
}
