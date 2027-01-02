package org.mtr.mod.sound;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;

import static org.junit.jupiter.api.Assertions.*;

class SoundDistancesTest {
	@Test
	void audioOnlyCarsPlayJustExplicitlyRangedDoorCues() {
		class Doors extends VehicleSoundBase {
			int opens, closes;

			@Override
			protected boolean hasDoorRange(boolean open) {
				return open;
			}

			@Override
			protected void playDoorSound(BlockPos position, boolean open) {
				if (open) opens++;
				else closes++;
			}

			@Override
			protected double getDoorCloseSoundTime() {
				return 0.5;
			}

			@Override
			public void playMotorSound(BlockPos position, float speed, float change, float acceleration, boolean onRoute) {
			}

			@Override
			public void dispose() {
			}
		}
		final Doors doors = new Doors();
		final BlockPos pos = new BlockPos(0, 0, 0);
		doors.playDoorSound(pos, 0.1, 0, true);
		doors.playDoorSound(pos, 0.3, 0.1, true);
		doors.playDoorSound(pos, 0.4, 0.5, true);
		assertEquals(1, doors.opens);
		assertEquals(0, doors.closes);
		doors.playDoorSound(pos, 0.4, 0.5);
		assertEquals(1, doors.closes);
	}

	@Test
	void noOptInKeepsTheSelectedSamplesNativeRadiusAndVolumeScaling() {
		final SoundDistances distances = SoundDistances.read(new String[]{"[Motor]", "0 = motor.wav", "[MTR]", "MotorVolumeMultiply = 2"}, 40);
		assertEquals(0, distances.maximum());
		assertEquals(0, distances.motor(0, distances.file("motor")));
		assertEquals(56.5F, AudibleSound.radius(new Object(), 56.5F));
		assertEquals(56.5F, AudibleSound.radius((AudibleSound) () -> 0, 56.5F));
		assertEquals(56.5F, AudibleSound.radius((AudibleSound) () -> -1, 56.5F));
	}

	@Test
	void twoMotorsUsingOneRecordingCanHaveDifferentRanges() {
		final SoundDistances distances = SoundDistances.read(new String[]{
				"[Motor]", "0 = hum.wav", "1 = hum.wav", "2 = hum.wav",
				" [Audible Distance] ; blocks", "0 = 24", "1 = 96 # traction", "Hum.WAV = 72 // other motors",
				"dooropn.ogg = 48", "apply = 8", "[Door]", "open = dooropn.wav", "2 = 300"
		}, 40);
		assertEquals(24, distances.motor(0, distances.file("hum")));
		assertEquals(96, distances.motor(1, distances.file("hum")));
		assertEquals(72, distances.motor(2, distances.file("hum")));
		assertEquals(0, distances.motor(3, distances.file("motor")));
		assertEquals(48, distances.file("dooropn"));
		assertEquals(8, distances.file("apply"));
		assertEquals(96, distances.maximum());
		assertEquals(24F, AudibleSound.radius((AudibleSound) () -> 24, 40));
		assertEquals(96F, AudibleSound.radius((AudibleSound) () -> 96, 40));
	}

	@Test
	void malformedAndOutOfRangeSettingsAreInert() {
		final SoundDistances distances = SoundDistances.read(new String[]{
				"[audibledistance]", "0 = -12", "1 = 0", "2 = six", "3 = 1e4", "4 = 1.5", "5 = 8000000000",
				"40 = 999", "123456789123456789 = 999", "-1 = 999", " = 999", "#skip = 999", "6 = 120", "6 = 80"
		}, 40);
		for (int i = 0; i < 6; i++) assertEquals(0, distances.motor(i, 0));
		assertEquals(80, distances.maximum());
		assertEquals(80, distances.motor(6, 0));
	}

	@Test
	void legacySpeedGroupsAndDoorsCanOptInWithoutBveTables() {
		final SoundDistances distances = SoundDistances.read(new String[]{
				"[AudibleDistance]", "0 = 125", "acceleration_0b = 70", "deceleration_0b = 50", "door_close = 30"
		}, 12);
		assertEquals(125, distances.motor(0, 0));
		assertEquals(70, distances.motor(1, distances.file("acceleration_0b")));
		assertEquals(50, distances.motor(1, distances.file("deceleration_0b")));
		assertEquals(30, distances.file("door_close"));
		assertEquals(0, distances.file("door_open"));
		assertEquals(125, distances.maximum());
	}
}
