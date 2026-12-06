package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.RailMath;
import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RailRenderGeometryTest {

	@Test
	void retainsDistinctSampleInputsAndClearsThemOnReload() {
		final CountingRail rail = new CountingRail();
		final RailRenderGeometry geometry = new RailRenderGeometry(rail);
		final RailRenderGeometry.Samples path = geometry.samples(0.5, -1, 1);
		assertSame(path, geometry.samples(0.5, -1, 1));
		assertNotSame(path, geometry.samples(1, -1, 1));
		assertNotSame(path, geometry.samples(0.5, 1, -1));
		assertEquals(3, rail.calls);
		geometry.clear();
		assertNotSame(path, geometry.samples(0.5, -1, 1));
		assertEquals(4, rail.calls);
	}

	@Test
	void cachedCurvesMatchOriginalSamplesAndCameraRotationsInOrder() {
		final CountingRail rail = new CountingRail();
		final RailRenderGeometry.Samples path = new RailRenderGeometry(rail).samples(0.5, -1, 1);
		for (final float yaw : new float[]{0, 90, 180, -53.75F}) {
			for (final float pitch : new float[]{-90, 0, 37.25F, 90}) {
				final Vector3d camera = new Vector3d(-8.5, 70, 2);
				final List<double[]> expected = originalVisible(rail, 0.5, -1, 1, camera, yaw, pitch, 67);
				final List<double[]> actual = new ArrayList<>();
				path.visibleSegments(new RailRenderGeometry.View(-8.5, 70, 2, yaw, pitch, 67)).forEach(sample -> actual.add(coordinates(sample)));
				assertSamples(expected, actual);
			}
		}
		assertTrue(path.visibleSegments(new RailRenderGeometry.View(10000, 0, 10000, 0, 0, 32)).isEmpty());
	}

	@Test
	void preservesTheNearCylinderAndInclusiveRenderDistanceBoundaries() {
		final RailMath rail = new CountingRail() {
			@Override
			public void render(RenderRail callback, double interval, float radius1, float radius2) {
				for (final double z : new double[]{-32, -Math.nextDown(32D), 63, 64, Math.nextUp(64D), Double.NaN}) {
					callback.renderRail(0, z, 0, z, 1, z, 1, z, 9999, 9999);
				}
			}
		};
		final List<Double> visible = new ArrayList<>();
		new RailRenderGeometry(rail).samples(1, 0, 0).forEachVisible(new RailRenderGeometry.View(0, 0, 0, 0, 0, 64), segment -> visible.add(segment.z1));
		assertEquals(java.util.Arrays.asList(-Math.nextDown(32D), 63D, 64D), visible);
	}

	@Test
	void sharesModelPlacementsOnlyForMatchingFlipAndOffset() {
		final RailRenderGeometry.Samples path = new RailRenderGeometry(new CountingRail()).samples(0.5, 0, 0);
		final RailRenderGeometry.View view = new RailRenderGeometry.View(0, 64, -128, 0, 0, 512);
		final List<StoredMatrixTransformations> baseline = placements(path, view, 1.75, false);
		assertFalse(baseline.isEmpty());
		final List<StoredMatrixTransformations> repeated = placements(path, view, 1.75, false);
		assertEquals(baseline.size(), repeated.size());
		for (int i = 0; i < repeated.size(); i++) {
			assertSame(baseline.get(i), repeated.get(i));
		}
		assertNotSame(baseline.get(0), placements(path, view, 1.75, true).get(0));
		assertNotSame(baseline.get(0), placements(path, view, 1.76, false).get(0));
	}

	@Test
	void tinyRepeatsAndPreviewPathsStreamEverySampleWithoutRetention() {
		final CountingRail rail = new CountingRail();
		final RailRenderGeometry.View view = new RailRenderGeometry.View(0, 64, -128, 0, 0, 512);
		for (final double interval : new double[]{0.01, 0.5}) {
			final RailRenderGeometry geometry = interval == 0.5 ? RailRenderGeometry.preview(rail) : new RailRenderGeometry(rail);
			final RailRenderGeometry.Samples path = geometry.samples(interval, 0, 0);
			assertNotSame(path, geometry.samples(interval, 0, 0));
			final List<double[]> expected = originalVisible(rail, interval, 0, 0, new Vector3d(0, 64, -128), 0, 0, 512);
			final int beforeDrawing = rail.calls;
			for (int pass = 0; pass < 2; pass++) {
				final List<double[]> actual = new ArrayList<>();
				path.forEachVisible(view, sample -> actual.add(coordinates(sample)));
				assertSamples(expected, actual);
			}
			assertEquals(beforeDrawing + 2, rail.calls);
		}
	}

	private static List<double[]> originalVisible(RailMath rail, double interval, float width1, float width2, Vector3d camera, float yaw, float pitch, int distance) {
		final List<double[]> result = new ArrayList<>();
		rail.render((x1, z1, x2, z2, x3, z3, x4, z4, y1, y2) -> {
			final double horizontal = new Vector3d(x1, 0, z1).distanceTo(new Vector3d(camera.getXMapped(), 0, camera.getZMapped()));
			if (horizontal <= distance && (horizontal < 32 || new Vector3d(x1, y1, z1).subtract(camera).rotateY((float) Math.toRadians(yaw)).rotateX((float) Math.toRadians(pitch)).getZMapped() > 0)) {
				result.add(new double[]{x1, z1, x2, z2, x3, z3, x4, z4, y1, y2});
			}
		}, interval, width1, width2);
		return result;
	}

	private static double[] coordinates(RailRenderGeometry.Segment s) {
		return new double[]{s.x1, s.z1, s.x2, s.z2, s.x3, s.z3, s.x4, s.z4, s.y1, s.y2};
	}

	private static void assertSamples(List<double[]> expected, List<double[]> actual) {
		assertEquals(expected.size(), actual.size());
		for (int i = 0; i < actual.size(); i++) {
			assertArrayEquals(expected.get(i), actual.get(i));
		}
	}

	private static List<StoredMatrixTransformations> placements(RailRenderGeometry.Samples path, RailRenderGeometry.View view, double offset, boolean flip) {
		final List<StoredMatrixTransformations> result = new ArrayList<>();
		path.forEachVisibleModel(view, offset, flip, (segment, transform) -> result.add(transform));
		return result;
	}

	private static class CountingRail extends RailMath {

		int calls;

		CountingRail() {
			super(new Position(-64, 61, -8), Angle.E, new Position(96, 76, 24), Angle.W, Rail.Shape.QUADRATIC, 0);
			calls = 0;
		}

		@Override
		public void render(RenderRail callback, double interval, float radius1, float radius2) {
			calls++;
			super.render(callback, interval, radius1, radius2);
		}
	}
}
