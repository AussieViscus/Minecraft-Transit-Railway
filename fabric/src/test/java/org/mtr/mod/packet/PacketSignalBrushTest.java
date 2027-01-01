package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalBrush;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import java.util.Collections;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PacketSignalBrushTest {

	private static final String DIMENSION = "minecraft/overworld";
	private static final BlockPos POST = new BlockPos(0, 72, -200);
	private static final int RED = SignalProfiles.DYE_COLORS[14];
	private static final int BLUE = SignalProfiles.DYE_COLORS[11];
	private static final SignalAppearance OVERRIDE = SignalAppearance.Layout.VR_INDICATOR.defaults.withDisplays(SignalAppearance.State.PROCEED, "\u2192", "008");

	@Test
	void bothHandsAndSidesSurviveEachWireOperation() {
		for (boolean back : new boolean[]{false, true}) {
			for (boolean offHand : new boolean[]{false, true}) {
				for (PacketSignalBrush.Action action : PacketSignalBrush.Action.values()) {
					final PacketSignalBrush packet = new PacketSignalBrush(31, 43, DIMENSION, POST, back, offHand, 9, 8, action, RED);
					final ByteBuf bytes = frame(packet);
					try {
						PacketBufferReceiver.receive(bytes, in -> {
							assertEquals(31, in.readLong());
							assertEquals(43, in.readLong());
							assertEquals(DIMENSION, in.readString());
							assertEquals(POST.asLong(), in.readLong());
							assertEquals(back, in.readBoolean());
							assertEquals(offHand, in.readBoolean());
							assertEquals(9, in.readInt());
							assertEquals(8, in.readInt());
							assertEquals(action.ordinal(), in.readInt());
							assertEquals(RED, in.readInt());
						}, Runnable::run);
					} finally {
						bytes.release();
					}
					roundTrip(packet, PacketSignalBrush::new);
				}
			}
		}
		for (SignalBrush.Result result : SignalBrush.Result.values()) {
			roundTrip(new PacketSignalBrushResponse(31, result, "A", "B"), PacketSignalBrushResponse::new);
		}
	}

	@Test
	void wholeFaceSnapshotAgreesAfterSyncAndRejectsChangedBrushTargetSourceAndFilter() {
		final SignalProfiles profiles = new SignalProfiles(OVERRIDE);
		profiles.set(RED, OVERRIDE.layout.defaults);
		final SignalRouteSource source = new SignalRouteSource(new BlockPos(45000, 64, -500), BlockPos.fromLong(0), true,
				Collections.singletonMap(new Position(45020, 66, -502), RED));
		final IntAVLTreeSet filter = new IntAVLTreeSet(new int[]{BLUE});
		final int version = PacketSignalBrush.version(profiles, source, filter);
		final CompoundTag brush = new CompoundTag();
		SignalBrush.copyFace(brush, profiles, source, DIMENSION, null);
		final PacketSignalBrush packet = new PacketSignalBrush(1, 123, DIMENSION, POST, true, true, version, brush.hashCode(), PacketSignalBrush.Action.PASTE_FULL, -1);
		assertTrue(packet.matches(123, DIMENSION, version, brush.copy().hashCode()));
		for (boolean back : new boolean[]{false, true}) {
			final CompoundTag tag = new CompoundTag();
			profiles.write(tag, back);
			source.write(tag, back);
			final SignalProfiles client = SignalProfiles.read(tag.copy(), OVERRIDE.layout, back);
			final SignalRouteSource restored = SignalRouteSource.read(tag.copy(), back);
			assertEquals(source.hashCode(), restored.hashCode());
			assertEquals(version, PacketSignalBrush.version(client, restored, new IntAVLTreeSet(filter)));
		}

		assertFalse(packet.matches(124, DIMENSION, version, brush.hashCode()), "A replacement block at the same position has its own token");
		assertFalse(packet.matches(123, "minecraft/the_nether", version, brush.hashCode()));
		assertFalse(packet.matches(123, DIMENSION, PacketSignalBrush.version(profiles, source.withMode(false), filter), brush.hashCode()));
		assertFalse(packet.matches(123, DIMENSION, PacketSignalBrush.version(profiles, source, new IntAVLTreeSet()), brush.hashCode()));
		profiles.set(BLUE, OVERRIDE);
		assertFalse(packet.matches(123, DIMENSION, PacketSignalBrush.version(profiles, source, filter), brush.hashCode()));
		SignalBrush.copyPath(brush, RED, OVERRIDE);
		assertFalse(packet.matches(123, DIMENSION, version, brush.hashCode()));
	}

	@Test
	void filterTransactionsAreBoundedAndRejectStaleRedstoneOrDyes() {
		final IntAVLTreeSet blue = new IntAVLTreeSet(new int[]{BLUE});
		final IntAVLTreeSet allDyes = new IntAVLTreeSet(SignalProfiles.DYE_COLORS);
		final IntAVLTreeSet allTracks = new IntAVLTreeSet();
		final int original = PacketUpdateSignalConfig.settings(true, false, blue);
		final int changed = PacketUpdateSignalConfig.settings(false, true, allDyes);
		for (boolean back : new boolean[]{false, true}) {
			final PacketUpdateSignalConfig packet = new PacketUpdateSignalConfig(POST, back, DIMENSION, 11, original, changed);
			roundTrip(packet, PacketUpdateSignalConfig::new);
			assertEquals(allDyes, packet.colors());
			assertTrue(packet.matches(DIMENSION, 11, original));
			assertFalse(packet.matches(DIMENSION, 11, PacketUpdateSignalConfig.settings(false, false, blue)));
			assertFalse(packet.matches(DIMENSION, 11, PacketUpdateSignalConfig.settings(true, false, allTracks)));
			assertFalse(packet.matches(DIMENSION, 12, original));
			assertFalse(packet.matches("minecraft/the_end", 11, original));
			final PacketUpdateSignalConfig clear = new PacketUpdateSignalConfig(POST, back, DIMENSION, 11, changed, 0);
			assertTrue(clear.colors().isEmpty());
			assertTrue(clear.matches(DIMENSION, 11, changed));
			for (int invalid : new int[]{-1, 1 << 20, PacketUpdateSignalConfig.settings(true, true, allTracks)}) {
				assertFalse(new PacketUpdateSignalConfig(POST, back, DIMENSION, 11, original, invalid).matches(DIMENSION, 11, original));
			}
		}
	}

	@Test
	void idleStopIsAnIndependentFaceSettingAndRespectsStaleEditChecks() {
		final IntAVLTreeSet blue = new IntAVLTreeSet(new int[]{BLUE});
		final int base = PacketUpdateSignalConfig.settings(false, true, blue);
		final int idleStop = PacketUpdateSignalConfig.settings(false, true, blue, true);
		assertNotEquals(base, idleStop);
		assertEquals(base, PacketUpdateSignalConfig.settings(false, true, blue, false));
		for (boolean back : new boolean[]{false, true}) {
			final PacketUpdateSignalConfig edit = new PacketUpdateSignalConfig(POST, back, DIMENSION, 11, base, idleStop);
			roundTrip(edit, PacketUpdateSignalConfig::new);
			assertTrue(edit.matches(DIMENSION, 11, base));
			assertFalse(edit.matches(DIMENSION, 11, idleStop));
			assertEquals(blue, edit.colors());
			assertFalse(new PacketUpdateSignalConfig(POST, back, DIMENSION, 11, base,
					PacketUpdateSignalConfig.settings(true, true, blue, true)).matches(DIMENSION, 11, base));
		}
	}

	@Test
	void profileEditsRequireTheSameBlockAndOriginalOverrideIncludingInheritance() {
		final SignalProfiles profiles = new SignalProfiles(OVERRIDE.layout.defaults);
		final PacketUpdateSignalAppearance packet = PacketUpdateSignalAppearance.edit(POST, true, RED, profiles, OVERRIDE, 42);
		roundTrip(packet, PacketUpdateSignalAppearance::new);
		roundTrip(new PacketUpdateSignalAppearance.CopyToBrush(POST, true, RED, OVERRIDE, 42), PacketUpdateSignalAppearance.CopyToBrush::new);
		assertTrue(packet.current(42, profiles));
		assertFalse(packet.current(43, profiles));
		assertFalse(new PacketUpdateSignalAppearance(POST, true, RED, OVERRIDE).current(42, profiles));
		profiles.set(BLUE, OVERRIDE);
		assertTrue(packet.current(42, profiles));
		profiles.set(RED, OVERRIDE.layout.defaults);
		assertFalse(packet.current(42, profiles));
		profiles.set(RED, OVERRIDE);
		final PacketUpdateSignalAppearance remove = PacketUpdateSignalAppearance.edit(POST, true, RED, profiles, null, 42);
		roundTrip(remove, PacketUpdateSignalAppearance::new);
		assertTrue(remove.current(42, profiles));
		profiles.set(RED, OVERRIDE.withDisplays(SignalAppearance.State.PROCEED, "\u2191", "005"));
		assertFalse(remove.current(42, profiles));
	}

	private static ByteBuf frame(PacketHandler packet) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		packet.write(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run);
		return bytes;
	}

	private static void roundTrip(PacketHandler packet, Function<PacketBufferReceiver, PacketHandler> decode) {
		final ByteBuf bytes = frame(packet);
		try {
			PacketBufferReceiver.receive(bytes, reader -> {
				final ByteBuf restored = frame(decode.apply(reader));
				try {
					assertEquals(bytes, restored);
				} finally {
					restored.release();
				}
			}, Runnable::run);
		} finally {
			bytes.release();
		}
	}
}
