package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.*;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalRouteSource;
import org.mtr.mod.data.SignalProfiles;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class SignalHighlightTest {

	private static final int BLUE = SignalProfiles.DYE_COLORS[11], ORANGE = SignalProfiles.DYE_COLORS[1];
	private static final int PINK = SignalProfiles.DYE_COLORS[6], RED = SignalProfiles.DYE_COLORS[14];
	private static final Position IN = new Position(-24, 64, 0), NODE = new Position(0, 64, 0);
	private static final Position MAIN = new Position(40, 65, 0), LOOP = new Position(40, 68, 8);
	private final Map<Position, Map<Position, Rail>> graph = new HashMap<>();

	private Rail add(Position from, Position to, int... colors) {
		final Rail rail = Rail.newRail(from, Angle.E, to, Angle.W, Rail.Shape.QUADRATIC, 0,
				new ObjectArrayList<>(), 80, 80, false, false, true, false, true, TransportMode.TRAIN);
		final SignalModification modification = new SignalModification(from, to, false);
		for (int color : colors) modification.putColorToAdd(color);
		rail.applyModification(modification);
		graph.computeIfAbsent(from, key -> new HashMap<>()).put(to, rail);
		graph.computeIfAbsent(to, key -> new HashMap<>()).put(from, rail);
		return rail;
	}

	private SignalPaths example(int loop) {
		add(IN, NODE, BLUE);
		add(NODE, MAIN, PINK, ORANGE);
		add(NODE, LOOP, loop, ORANGE);
		final Map<Position, Integer> masks = new HashMap<>(), routes = new HashMap<>();
		for (Position end : Arrays.asList(MAIN, LOOP)) {
			masks.put(end, SignalPaths.mask(graph.get(NODE).get(end).getSignalColors()));
			routes.put(end, end.equals(MAIN) ? PINK : loop);
		}
		return new SignalPaths(masks, routes, SignalPaths.bit(ORANGE), SignalPaths.bit(PINK) | SignalPaths.bit(loop), false);
	}

	@Test
	void blueApproachAndGradedLoopHaveArrowsWhileSharedProtectionCoversBothExits() {
		final SignalPaths paths = example(RED);
		assertEquals(Collections.singletonList(LOOP), paths.group(RED, false));
		final List<SignalHighlight.Leg> legs = SignalHighlight.plan(graph, NODE, IN, paths.group(RED, false), RED, paths, SignalRouteSource.LOCAL, 0);
		assertEquals(3, legs.size());
		assertEquals(IN, legs.get(0).from);
		assertEquals(NODE, legs.get(0).to);
		final SignalHighlight.Leg loop = legs.stream().filter(l -> l.to.equals(LOOP)).findFirst().get();
		assertEquals(RED, loop.color & 0xFFFFFF);
		assertEquals(SignalPaths.bit(ORANGE), loop.protection);
		final SignalHighlight.Leg main = legs.stream().filter(l -> l.to.equals(MAIN)).findFirst().get();
		assertEquals(0, main.color);
		assertEquals(loop.protection, main.protection);
		final Rail rail = graph.get(NODE).get(LOOP);
		assertTrue(rail.railMath.getLength() > 40);
		final List<RailRenderGeometry.Segment> samples = new RailRenderGeometry(rail.railMath).samples(0.75, -0.34F, 0.34F)
				.visibleSegments(new RailRenderGeometry.View(0, 64, -10, 0, 0, 128));
		assertTrue(samples.stream().anyMatch(s -> s.y1 > 64 && s.y1 < 68 && s.z1 > 1 && s.z1 < 7));
		final SignalHighlight.Leg reverse = new SignalHighlight.Leg(LOOP, NODE, rail, RED, 0);
		assertNotEquals(loop.reversed, reverse.reversed);
	}

	@Test
	void oneAppearanceHighlightsEveryGroupedExitAndDoesNotInventDistantRails() {
		final SignalPaths paths = example(PINK);
		final List<Position> group = paths.group(PINK, false);
		assertEquals(2, group.size());
		assertTrue(paths.group(ORANGE, false).isEmpty());
		assertEquals(2, SignalHighlight.plan(graph, NODE, IN, group, PINK, paths, SignalRouteSource.LOCAL, 0).stream()
				.filter(leg -> (leg.color & 0xFFFFFF) == PINK).count());
		assertTrue(SignalHighlight.plan(Collections.emptyMap(), NODE, IN, group, PINK, paths, SignalRouteSource.LOCAL, 0).isEmpty());
		graph.remove(IN);
		assertTrue(SignalHighlight.plan(graph, NODE, IN, group, PINK, paths, SignalRouteSource.LOCAL, 0).isEmpty());
		graph.get(NODE).remove(LOOP);
		assertTrue(SignalHighlight.plan(graph, NODE, null, Collections.singletonList(LOOP), PINK, paths, SignalRouteSource.LOCAL, 0).isEmpty());
	}

	@Test
	void manualAppearanceAndNodePreviewKeepPhysicalProtectionSeparateFromTheSelectedLabel() {
		final SignalPaths physical = example(RED);
		final SignalRouteSource manual = new SignalRouteSource(new BlockPos(0, 64, 0), new BlockPos(-24, 64, 0), true, Collections.emptyMap());
		final SignalPaths labels = new SignalPaths(physical.colors, Collections.singletonMap(MAIN, BLUE), 0, SignalPaths.bit(BLUE), false);
		for (SignalRouteSource source : new SignalRouteSource[]{manual, null}) {
			final List<SignalHighlight.Leg> legs = SignalHighlight.plan(graph, NODE, IN, Collections.singletonList(MAIN), BLUE, labels, source, 0);
			assertEquals(3, legs.size());
			assertEquals(2, legs.stream().filter(leg -> leg.protection == SignalPaths.bit(ORANGE)).count());
			assertTrue(legs.stream().anyMatch(leg -> leg.to.equals(MAIN) && (leg.color & 0xFFFFFF) == (source == null ? PINK : BLUE)));
			assertTrue(legs.stream().anyMatch(leg -> leg.to.equals(LOOP) && leg.color == 0));
		}
	}

	@Test
	void localSharedEntryReachesOnlyTheSelectedDirectionThroughTheSplit() {
		final SignalPaths split = example(RED);
		final Rail entry = add(IN, NODE, PINK, RED, ORANGE);
		final int mask = SignalPaths.mask(entry.getSignalColors());
		final SignalPaths local = new SignalPaths(Collections.singletonMap(NODE, mask), Collections.singletonMap(NODE, -1), 0, split.available, false);
		for (int color : new int[]{PINK, RED}) {
			final List<SignalHighlight.Leg> legs = SignalHighlight.plan(graph, IN, null, local.group(color, true), color, local, SignalRouteSource.LOCAL, 0);
			assertEquals(3, legs.size());
			assertEquals(2, legs.stream().filter(leg -> leg.color != 0).count());
			assertTrue(legs.stream().anyMatch(leg -> leg.to.equals(color == PINK ? MAIN : LOOP) && leg.color != 0));
		}
	}

	@Test
	void cancelExpiryTargetLossDisconnectAndDimensionChangeEndThePreview() {
		final Object world = new Object();
		assertTrue(SignalHighlight.keep(world, world, 299, false, true));
		assertFalse(SignalHighlight.keep(world, world, 300, false, true));
		assertFalse(SignalHighlight.keep(world, world, 1, true, true));
		assertFalse(SignalHighlight.keep(world, world, 1, false, false));
		assertFalse(SignalHighlight.keep(world, null, 1, false, true));
		assertFalse(SignalHighlight.keep(world, new Object(), 1, false, true));
	}
}
