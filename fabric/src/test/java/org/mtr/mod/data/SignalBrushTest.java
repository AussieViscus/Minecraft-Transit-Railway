package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalBrush.Result;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.data.SignalProfiles.DEFAULT_ROUTE;
import static org.mtr.mod.data.SignalProfiles.DYE_COLORS;

class SignalBrushTest {

	private static final String WORLD = "minecraft/overworld";
	private static final int PINK = DYE_COLORS[6], RED = DYE_COLORS[14], BLUE = DYE_COLORS[11], ORANGE = DYE_COLORS[1];
	private static final BlockPos FORK = new BlockPos(300000, 72, -100000);
	private static final BlockPos APPROACH = new BlockPos(299985, 70, -100000);
	private static final Position EXIT = new Position(300025, 75, -100020);
	private static final SignalRouteSource LINK = new SignalRouteSource(FORK, APPROACH, false, Collections.singletonMap(EXIT, RED));
	private static final IntAVLTreeSet FILTER = new IntAVLTreeSet(new int[]{BLUE});
	private static final SignalAppearance INDICATOR = Layout.VR_INDICATOR.defaults.withDisplays(State.PROCEED, "\u2190", "007").withDisplays(State.STOP, "S", "0");

	@Test
	void pathPasteSurvivesOlderBrushDataAndOnlyChangesTheSpecifiedPath() {
		final CompoundTag tag = new CompoundTag();
		tag.putString("rail_styles", "test");
		tag.putLong("mtr_route_junction", FORK.asLong());
		INDICATOR.copyToBrush(tag, RED);
		final SignalProfiles target = new SignalProfiles(Layout.VR_INDICATOR.defaults);
		target.set(PINK, INDICATOR);
		final SignalBrush clip = SignalBrush.readPath(tag.copy(), Layout.VR_INDICATOR);
		assertNotNull(clip);
		assertEquals(SignalBrush.Scope.PATH, clip.scope);
		assertFalse(SignalBrush.bulkActive(tag));
		clip.pasteAppearances(target);
		assertSame(Layout.VR_INDICATOR.defaults, target.get(DEFAULT_ROUTE));
		assertSame(INDICATOR, target.get(PINK));
		assertArrayEquals(INDICATOR.encode(), target.get(RED).encode());

		SignalBrush.copyFace(tag, target, LINK, WORLD, null);
		assertTrue(SignalBrush.bulkActive(tag));
		assertEquals(RED, SignalBrush.readPath(tag, Layout.VR_INDICATOR).path);
		SignalBrush.copyPath(tag, DEFAULT_ROUTE, Layout.TWO.defaults);
		assertFalse(SignalBrush.bulkActive(tag));
		assertNotNull(SignalBrush.readFace(tag));
		assertEquals("test", tag.getString("rail_styles"));
		assertEquals(FORK.asLong(), tag.getLong("mtr_route_junction"));
	}

	@Test
	void faceSnapshotIncludesDisconnectedOverridesButOmitsLinkAndLeavesTheBackIndependent() {
		final int[] colors = INDICATOR.toArray();
		colors[0] = 0x120045;
		colors[1] = SignalAppearance.UNLIT;
		colors[State.COOLDOWN_2.ordinal() * 2] = 0x012345;
		final SignalProfiles front = new SignalProfiles(INDICATOR.withColors(colors));
		front.set(RED, INDICATOR);
		front.set(BLUE, Layout.VR_INDICATOR.defaults);
		final CompoundTag tag = new CompoundTag();
		SignalBrush.copyFace(tag, front, LINK, WORLD, null);
		SignalBrush.copyFace(tag, front, null, WORLD, null);
		front.set(BLUE, null);
		final SignalBrush clip = SignalBrush.readFace(tag.copy());
		assertNotNull(clip);
		assertEquals(SignalBrush.Scope.FACE, clip.scope);
		assertNull(clip.source);
		assertEquals(2, clip.overrides);
		final SignalProfiles target = new SignalProfiles(Layout.VR_INDICATOR.defaults);
		target.set(PINK, INDICATOR);
		final SignalProfiles back = target.copy();
		clip.pasteAppearances(target);
		assertFalse(target.hasOverride(PINK));
		assertTrue(target.hasOverride(BLUE));
		assertSame(Layout.VR_INDICATOR.defaults, target.get(BLUE));
		assertArrayEquals(colors, target.get(PINK).toArray());
		assertEquals("\u2190", target.get(PINK).getLeftDisplay(State.PROCEED));
		assertEquals("007", target.get(RED).getRightDisplay(State.PROCEED));
		assertEquals("0", target.get(RED).getRightDisplay(State.STOP));
		assertTrue(back.hasOverride(PINK));
		assertFalse(back.hasOverride(BLUE));
		assertSame(Layout.VR_INDICATOR.defaults, back.get(DEFAULT_ROUTE));
		target.set(BLUE, null);
		clip.pasteAppearances(target);
		assertTrue(target.hasOverride(BLUE), "Pastes must not share a mutable profile map");
	}

	@Test
	void fullSnapshotPreservesRemoteChoicesModeAndApproachWithoutCopyingSharedData() {
		final CompoundTag tag = new CompoundTag();
		final SignalProfiles profiles = new SignalProfiles(INDICATOR);
		for (SignalRouteSource link : new SignalRouteSource[]{LINK, LINK.withMode(true)}) {
			final SignalRouteSource stale = LINK.withChoice(EXIT.offset(4, 0, 0), PINK).withMode(link.manual);
			assertEquals(link, SignalBrush.relevant(stale, paths(RED), FILTER));
			assertEquals(2, stale.choices.size());
			SignalBrush.copyFace(tag, profiles, link, WORLD, null);
			final SignalBrush clip = SignalBrush.readFace(tag.copy());
			assertNotNull(clip);
			assertEquals(SignalBrush.Scope.FULL, clip.scope);
			assertEquals(link, clip.source);
			assertEquals(Result.READY, clip.validateSource(WORLD, null, paths(RED), FILTER), "A remote approach can have an unrelated local filter");
			assertEquals(Result.DIMENSION, clip.validateSource("minecraft/the_end", null, paths(RED), FILTER));
			assertEquals(Result.APPROACH, clip.validateSource(WORLD, null, SignalPaths.MISSING, FILTER));
			assertEquals(Result.CHOICE, clip.validateSource(WORLD, null, paths(PINK), FILTER));
			final SignalProfiles target = new SignalProfiles(Layout.VR_INDICATOR.defaults);
			clip.pasteAppearances(target);
			assertArrayEquals(INDICATOR.encode(), target.get(DEFAULT_ROUTE).encode());
		}
		final SignalRouteSource legacy = new SignalRouteSource(FORK, null, true, Collections.emptyMap());
		SignalBrush.copyFace(tag, profiles, legacy, WORLD, null);
		final SignalBrush restored = SignalBrush.readFace(tag.copy());
		assertEquals(legacy, restored.source);
		assertEquals(Result.JUNCTION, restored.validateSource(WORLD, null, SignalPaths.MISSING, FILTER));
		assertEquals(Result.READY, restored.validateSource(WORLD, null, paths(PINK), FILTER));
	}

	@Test
	void localChoicesRequireBothEndpointsAndTheDestinationFilter() {
		final Position node = new Position(0, 0, 0);
		final CompoundTag tag = new CompoundTag();
		final SignalRouteSource source = SignalRouteSource.LOCAL.withChoice(EXIT, RED);
		SignalBrush.copyFace(tag, new SignalProfiles(Layout.TWO.defaults), source, WORLD, node);
		final SignalBrush clip = SignalBrush.readFace(tag);
		assertEquals(source, clip.source);
		assertEquals(Result.LOCAL, clip.validateSource(WORLD, node.offset(1, 0, 0), paths(RED), FILTER));
		assertEquals(Result.CHOICE, clip.validateSource(WORLD, node, paths(RED), FILTER));
		assertEquals(Result.READY, clip.validateSource(WORLD, node, paths(RED), new IntAVLTreeSet()));
	}

	@Test
	void twoLampBrushPreservesDifferentDefaultsForPathsAndFaces() {
		final CompoundTag tag = new CompoundTag();
		for (Layout source : new Layout[]{Layout.TWO, Layout.VR_SMALL_LOWER}) {
			final Layout destination = source == Layout.TWO ? Layout.VR_SMALL_LOWER : Layout.TWO;
			final SignalProfiles target = new SignalProfiles(destination.defaults);
			SignalBrush.copyPath(tag, RED, source.defaults);
			SignalBrush.readPath(tag, destination).pasteAppearances(target);
			assertArrayEquals(source.defaults.toArray(), target.get(RED).toArray());
			SignalBrush.copyFace(tag, new SignalProfiles(source.defaults), null, WORLD, null);
			final SignalBrush face = SignalBrush.readFace(tag);
			assertFalse(face.compatible(Layout.VR_INDICATOR));
			face.pasteAppearances(target);
			assertSame(destination, target.get(DEFAULT_ROUTE).layout);
			assertArrayEquals(source.defaults.toArray(), target.get(DEFAULT_ROUTE).toArray());
		}
	}

	@Test
	void threeLampCompatibilityCopiesActualColoursAndRejectsIndicatorLoss() {
		final CompoundTag tag = new CompoundTag();
		final SignalProfiles source = new SignalProfiles(Layout.VR_CAUTION.defaults);
		source.set(RED, Layout.VR_CAUTION.fromArray(Layout.THREE.defaults.toArray()));
		SignalBrush.copyFace(tag, source, null, WORLD, null);
		final SignalBrush clip = SignalBrush.readFace(tag);
		final SignalProfiles target = new SignalProfiles(Layout.THREE.defaults);
		clip.pasteAppearances(target);
		assertArrayEquals(Layout.VR_CAUTION.defaults.toArray(), target.get(PINK).toArray());
		assertArrayEquals(Layout.THREE.defaults.toArray(), target.get(RED).toArray());
		SignalBrush.copyFace(tag, new SignalProfiles(INDICATOR), null, WORLD, null);
		final SignalBrush indicator = SignalBrush.readFace(tag);
		assertFalse(indicator.compatible(Layout.TWO));
		assertThrows(IllegalArgumentException.class, () -> indicator.pasteAppearances(new SignalProfiles(Layout.TWO.defaults)));
		assertThrows(IllegalArgumentException.class, () -> indicator.pasteAppearances(target));
		assertTrue(target.hasOverride(RED));
	}

	@Test
	void malformedOrPartialClipboardCannotSilentlyBecomeADefaultPalette() {
		final CompoundTag tag = new CompoundTag();
		final SignalProfiles profiles = new SignalProfiles(Layout.VR_INDICATOR.defaults);
		profiles.set(RED, INDICATOR);
		SignalBrush.copyFace(tag, profiles, LINK, WORLD, null);
		for (int[] mutation : new int[][]{{0, -2}, {1, 0x1000000}, {Layout.VR_INDICATOR.colorCount(), '?'}, {Layout.VR_INDICATOR.colorCount() + 1, 42}}) {
			final CompoundTag broken = tag.copy();
			final int[] row = INDICATOR.encode();
			row[mutation[0]] = mutation[1];
			broken.putIntArray("mtr_signal_face_14", row);
			assertNull(SignalBrush.readFace(broken));
		}
		for (String key : new String[]{"layout", "mask", "-1", "14", "dimension", "source"}) {
			final CompoundTag broken = tag.copy();
			broken.remove("mtr_signal_face_" + key);
			assertNull(SignalBrush.readFace(broken));
		}
		final long[] rows = tag.getLongArray("mtr_signal_face_source");
		rows[4] = RED + (1L << 32);
		tag.putLongArray("mtr_signal_face_source", rows);
		assertNull(SignalBrush.readFace(tag));
	}

	private static SignalPaths paths(int color) {
		return new SignalPaths(Collections.singletonMap(EXIT, SignalPaths.bit(color) | SignalPaths.bit(ORANGE)), Collections.singletonMap(EXIT, color),
				SignalPaths.bit(ORANGE), SignalPaths.bit(color), false, true);
	}
}
