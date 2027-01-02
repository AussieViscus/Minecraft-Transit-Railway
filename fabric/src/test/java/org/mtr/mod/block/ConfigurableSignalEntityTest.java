package org.mtr.mod.block;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockEntityType;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalLightDisplay;
import org.mtr.mod.data.SignalProfiles;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalAppearance.*;

class ConfigurableSignalEntityTest {

	// A client update only needs the two faces and their saved data, no registered block or world.
	private final ConfigurableSignalEntity signal = new ConfigurableSignalEntity(
			new BlockEntityType<>(null), true, Layout.VR_INDICATOR, new BlockPos(0, 0, 0), new BlockState(null)) {};
	private final CompoundTag update = new CompoundTag();

	@Test
	void acquiringAPathAnimatesTheSelectedRouteFromIdleStopOnJustThatFace() {
		final int blue = SignalProfiles.DYE_COLORS[11];
		final SignalProfiles profiles = new SignalProfiles(Layout.VR_INDICATOR.defaults);
		profiles.set(blue, Layout.VR_INDICATOR.defaults.withDisplays(State.NEXT_STOP, "A", "40")
				.withDisplays(State.SECOND_STOP, "B", "60").withDisplays(State.PROCEED, "C", "80"));
		profiles.write(update, false);
		update.putInt("signal_stop_without_path", 3);
		update.putInt("signal_distances", 15);
		signal.readCompoundTag(update);
		final SignalLightDisplay front = signal.getLightDisplay(false);
		final SignalLightDisplay back = signal.getLightDisplay(true);
		assertEquals(RED, front.getColor(0));
		assertEquals(RED, front.getColor(1));

		update.putIntArray("signal_route_colors", new int[]{blue, -1});
		update.putInt("signal_train_paths", 1);
		signal.readCompoundTag(update);
		assertEquals(4, signal.getActualAspect(false, false));
		assertEquals(4, signal.getRedstoneAspect(1, false));
		assertSame(front, signal.getLightDisplay(false));
		assertEquals(RED, front.getColor(0));
		assertEquals(RED, front.getColor(1));
		final SignalAppearance appearance = signal.getProfiles(false).get(signal.getRouteColor(false));
		front.tick(appearance, 3);
		assertEquals(UNLIT, front.getColor(1));
		front.tick(appearance, 3);
		assertEquals(YELLOW, front.getColor(1));
		assertEquals("40", front.getRightDisplay());
		signal.readCompoundTag(update);
		for (int tick = 0; tick < 30; tick++) front.tick(appearance, 3);
		assertEquals(YELLOW, front.getColor(0));
		assertEquals(GREEN, front.getColor(1));
		assertEquals("60", front.getRightDisplay());
		for (int tick = 0; tick < 30; tick++) front.tick(appearance, 3);
		assertEquals(GREEN, front.getColor(0));
		assertEquals(RED, front.getColor(1));
		assertEquals("80", front.getRightDisplay());
		assertSame(front, signal.getLightDisplay(false));
		assertSame(back, signal.getLightDisplay(true));
		assertEquals(RED, back.getColor(0));
		assertEquals(RED, back.getColor(1));
	}

	@Test
	void firstSeeingAnAlreadyRoutedSignalShowsItsCurrentIndication() {
		update.putInt("signal_stop_without_path", 1);
		update.putInt("signal_train_paths", 1);
		update.putInt("signal_distances", 3);
		signal.readCompoundTag(update);
		final SignalLightDisplay front = signal.getLightDisplay(false);
		assertEquals(GREEN, front.getColor(0));
		assertEquals(RED, front.getColor(1));
	}

	@Test
	void acquiringAPathThatStillRequiresStopNeverFlashesAClearerAspect() {
		update.putInt("signal_stop_without_path", 1);
		update.putInt("signal_distances", 3);
		signal.readCompoundTag(update);
		final SignalLightDisplay front = signal.getLightDisplay(false);
		update.putInt("signal_train_paths", 1);
		update.putInt("signal_distances", 0);
		signal.readCompoundTag(update);
		assertFalse(signal.isWaitingForPath(false));
		assertSame(front, signal.getLightDisplay(false));
		for (int tick = 0; tick < 80; tick++) {
			front.tick(Layout.VR_INDICATOR.defaults, signal.getActualAspect(false, false) - 1);
			assertEquals(RED, front.getColor(0));
			assertEquals(RED, front.getColor(1));
		}
	}

	@Test
	void aPathWithoutAColourAdvancesOnlyAsFarAsTheCurrentIndication() {
		update.putInt("signal_stop_without_path", 1);
		update.putInt("signal_distances", 1);
		signal.readCompoundTag(update);
		final SignalLightDisplay front = signal.getLightDisplay(false);
		update.putInt("signal_train_paths", 1);
		signal.readCompoundTag(update);
		assertSame(front, signal.getLightDisplay(false));
		for (int tick = 0; tick < 80; tick++) {
			front.tick(Layout.VR_INDICATOR.defaults, signal.getActualAspect(false, false) - 1);
			assertEquals(RED, front.getColor(0));
			assertEquals(tick == 0 ? UNLIT : YELLOW, front.getColor(1));
		}
	}

	@Test
	void losingAPathInterruptsTheSequenceButDisablingTheOptionRestoresTheLiveState() {
		update.putInt("signal_distances", 15);
		update.putInt("signal_stop_without_path", 2);
		signal.readCompoundTag(update);
		final SignalLightDisplay back = signal.getLightDisplay(true);
		update.putInt("signal_train_paths", 2);
		signal.readCompoundTag(update);
		back.tick(Layout.VR_INDICATOR.defaults, 3);
		assertEquals(UNLIT, signal.getLightDisplay(true).getColor(1));

		update.remove("signal_train_paths");
		signal.readCompoundTag(update);
		assertEquals(RED, signal.getLightDisplay(true).getColor(0));
		assertEquals(RED, signal.getLightDisplay(true).getColor(1));
		assertEquals(4, signal.getRedstoneAspect(1, true));
		update.remove("signal_stop_without_path");
		signal.readCompoundTag(update);
		assertEquals(GREEN, signal.getLightDisplay(true).getColor(0));
	}
}
