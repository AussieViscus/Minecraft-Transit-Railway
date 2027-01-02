package org.mtr.mod.overhead;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport.Kind;

import static org.junit.jupiter.api.Assertions.*;

class OverheadMeshTest {
	private static final Position ORIGIN = new Position(0, 0, 0);

	private static OverheadSupport post(Kind kind, int z, boolean reverse) {
		final int x = kind == Kind.CENTRE ? 3 : kind == Kind.RIGHT ? 9 : reverse && kind.isGantry() ? kind.tracks * 6 + (kind.wideCentre() ? 1 : 0) - 3 : -3;
		return OverheadSupport.manual(kind, ORIGIN.offset(x, 0, z), reverse ? 0 : 180);
	}

	private static int tile(float u, float v) {
		return (int) (4 * u) + (int) (4 * v) * 4;
	}

	@Test
	void visibleSpanDoesNotDependOnEitherPostBeingOnScreen() {
		final OverheadSupport a = post(Kind.LEFT, 0, false);
		final OverheadSupport b = post(Kind.LEFT, -40, false);
		final OverheadMesh span = OverheadMesh.span(a, b);
		final FrustumIntersection middle = new FrustumIntersection(new Matrix4f().ortho(-1, 1, 5, 7, 19, 21), false);
		assertFalse(OverheadMesh.structure(a, true).visible(middle, -3, 0, 0));
		assertFalse(OverheadMesh.structure(b, true).visible(middle, -3, 0, -40));
		assertTrue(span.visible(middle, -3, 0, 0));
		assertFalse(span.visible(middle, 90, 0, 0));
		assertFalse(span.visible(middle, -3, 0, 50));
		assertTrue(span.hasSolid());
		assertTrue(span.hasThin());
		final OverheadMesh empty = OverheadMesh.span(a, b, 0);
		assertFalse(empty.hasSolid());
		assertFalse(empty.hasThin());
	}

	@Test
	void boundsIncludeRotatedTrussesAndWidenedConductorsAtTheEdgeOfTheView() {
		for (Kind kind : Kind.values()) {
			final OverheadSupport a = OverheadSupport.atYaw(kind, ORIGIN, 137.5);
			final OverheadSupport b = OverheadSupport.atYaw(kind, ORIGIN.offset(29, 2, -30), 132.5);
			for (OverheadMesh mesh : new OverheadMesh[]{OverheadMesh.structure(a, true), OverheadMesh.structure(a, false), OverheadMesh.span(a, b)}) {
				final float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
				final OverheadMesh.Sink collect = (v, i, u1, v1, u2, v2, face, color) -> {
					for (int j = 0; j < 12; j++) {
						final int axis = j % 3;
						bounds[axis] = Math.min(bounds[axis], v[i + j]);
						bounds[axis + 3] = Math.max(bounds[axis + 3], v[i + j]);
					}
				};
				mesh.drawSolid(collect);
				mesh.drawThin(collect, 240, 240, 240, 0.02);
				if (bounds[0] > bounds[3]) continue;
				final FrustumIntersection view = new FrustumIntersection(new Matrix4f().ortho(-1, 1, -1, 1, -1, 1), false);
				for (int corner = 0; corner < 8; corner++) {
					final float x = (corner & 1) == 0 ? 1 - bounds[0] : -1 - bounds[3];
					final float y = (corner & 2) == 0 ? 1 - bounds[1] : -1 - bounds[4];
					final float z = (corner & 4) == 0 ? 1 - bounds[2] : -1 - bounds[5];
					assertTrue(mesh.visible(view, x, y, z));
				}
			}
		}
	}

	@Test
	void contactRunsAtCollectorHeightForEveryChangeOfStructureAndInEitherOrder() {
		for (Kind a : Kind.values()) {
			for (Kind b : Kind.values()) {
				for (boolean reverse : new boolean[]{false, true}) {
					final OverheadSupport first = post(a, 0, false);
					final OverheadSupport second = post(b, -20, (b.paired() || b.isGantry()) && reverse);
					if (!a.isWired() || !b.isWired()) {
						assertEquals(0, first.connections(second));
						assertEquals(0, validate(OverheadMesh.span(first, second)));
						// A stale link mask must not bypass the lack of attachments.
						first.connections(second, 0xF, (i, j) -> fail("Unexpected wire attachment"));
						assertEquals(0, validate(OverheadMesh.span(first, second, 0xF)));
						continue;
					}
					final int[] counts = new int[16];
					OverheadMesh.span(first, second).draw((v, start, u1, v1, u2, v2, face, color) -> {
						final int tile = tile(u1, v1);
						counts[tile]++;
						for (int i = start; i < start + 12; i += 3) {
							if (tile == 7) {
								final float y = v[i + 1];
								assertTrue(Math.abs(y - OverheadSupport.CONTACT) < 1E-6 || Math.abs(y - OverheadSupport.CONTACT - 0.032) < 1E-6);
							}
							if (tile == 6 || tile == 10) assertTrue(v[i + 1] > OverheadSupport.CONTACT + 0.8);
						}
					});
					final int tracks = Math.min(a.lanes, b.lanes);
					assertEquals(6 * tracks, counts[7]);
					assertEquals(60 * tracks, counts[6]);
					assertEquals(60 * Math.min(2, tracks), counts[10]);
					assertEquals(24 * tracks, counts[8]);
				}
			}
		}
	}

	@Test
	void farContactKeepsTheSameUndersideAndMeetsAtTheClamp() {
		final OverheadSupport a = post(Kind.LEFT, 0, false);
		final OverheadSupport b = post(Kind.GANTRY, -20, true);
		final OverheadSupport c = post(Kind.LEFT, -40, false);
		final double[] values = new double[2];
		int index = 0;
		for (OverheadSupport start : new OverheadSupport[]{a, c}) {
			final OverheadMesh mesh = OverheadMesh.span(start, b);
			final int faces = validate(mesh);
			final double x = 64.5 - start.block.getX();
			final double z = -19.5 - start.block.getZ();
			for (double pixel : new double[]{0.0001, 0.002, 0.0001}) {
				final double[] height = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
				final int[] count = {0};
				mesh.drawSolid((v, i, u1, v1, u2, v2, face, color) -> {
					count[0]++;
					assertEquals(15, tile(u1, v1));
				});
				mesh.drawThin((v, i, u1, v1, u2, v2, face, color) -> {
					count[0]++;
					if (tile(u1, v1) != 7) return;
					if (pixel < 0.001) assertEquals(-1, color);
					else assertTrue((color >>> 24) > 0 && (color >>> 24) < 255);
					for (int j = i; j < i + 12; j += 3) {
						if (Math.abs(v[j + 2] - z) > 0.001) continue;
						height[0] = Math.min(height[0], v[j + 1]);
						height[1] = Math.max(height[1], v[j + 1]);
					}
				}, x, OverheadSupport.CONTACT, z, pixel);
				assertEquals(faces, count[0]);
				assertEquals(OverheadSupport.CONTACT, height[0], 1E-6);
				assertEquals(Math.max(0.032, pixel * 64), height[1] - height[0], 2E-6);
				if (pixel > 0.001) values[index] = height[1];
			}
			index++;
		}
		assertEquals(values[0], values[1], 1E-6);
	}

	@Test
	void twoSurveysCanWireDifferentTracksBetweenTheSamePairOfSupports() {
		final OverheadSupport first = post(Kind.CENTRE, 0, false);
		final OverheadSupport second = post(Kind.GANTRY, -20, true);
		for (int lane = 0; lane < 2; lane++) {
			final int other = 1 - lane;
			final long mask = OverheadSupport.lanePair(lane, other);
			assertEquals(OverheadSupport.lanePair(other, lane), OverheadSupport.reverseLanes(mask));
			assertEquals(mask, OverheadSupport.reverseLanes(OverheadSupport.reverseLanes(mask)));
			assertEquals(lane, first.laneAt(second.wire(other)));
			assertEquals(other, second.laneAt(first.wire(lane)));
			final int[] faces = {0};
			final double x = first.wire(lane).x - first.block.getX();
			OverheadMesh.span(first, second, mask).draw((v, i, u1, v1, u2, v2, face, color) -> {
				if (tile(u1, v1) == 7) {
					for (int j = i; j < i + 12; j += 3) assertEquals(x, v[j], 0.018);
					faces[0]++;
				}
			});
			assertEquals(6, faces[0]);
		}
		assertEquals(6, first.connections(second));
		assertEquals(6, second.connections(first));
	}

	@Test
	void anglesInclinesAndDropperMeshesProduceFiniteFacesOfPositiveArea() {
		for (Kind kind : Kind.values()) {
			for (int i = 0; i < 16; i++) {
				final double angle = i * Math.PI / 8;
				final OverheadSupport a = new OverheadSupport(kind, new Vector(0.03, 86.98, -12.419), Math.cos(angle), Math.sin(angle), 6, i % 2 == 0 ? 0 : 0.42);
				final OverheadSupport b = new OverheadSupport(kind, a.point(0.9, -2.5, 19.2), Math.cos(angle + 0.13), Math.sin(angle + 0.13), 6, -0.14);
				final int near = validate(OverheadMesh.structure(a, true));
				final int far = validate(OverheadMesh.structure(a, false));
				assertTrue(near > far);
				assertTrue(far > 50);
				final int span = validate(OverheadMesh.span(a, b));
				if (kind.isWired()) assertTrue(span > 100);
				else assertEquals(0, span);
			}
		}
	}

	@Test
	void mountingPlatesFollowTheGantryMeshAtTheActualSignalSockets() {
		for (Kind kind : new Kind[]{Kind.GANTRY_4_WIDE, Kind.REGIONAL_4_WIDE}) {
			final OverheadSupport s = OverheadSupport.manual(kind, new Position(-39, 77, 14), 22.5F);
			final java.util.List<Position> cells = s.beamCells();
			final int last = cells.size() - 2;
			for (boolean detailed : new boolean[]{false, true}) {
				final long top = 1L << 3, bottom = 1L << last;
				final OverheadMesh mesh = OverheadMesh.structure(s, detailed, top, bottom, s.hangingLanes(bottom), java.util.Collections.emptyMap());
				final int[] plates = new int[2];
				mesh.drawSolid((v, start, u1, v1, u2, v2, face, color) -> {
					if (face != 2 && face != 3) return;
					final boolean above = face == 2;
					if (v[start + 1] != s.beamHeight + (above ? 1 : 0)) return;
					final Position cell = cells.get(above ? 3 : last);
					for (int p = start; p < start + 12; p += 3) {
						assertEquals(4.5 / 16, Math.abs(v[p] + s.block.getX() - cell.getX() - 0.5), 1E-6);
						assertEquals(4.5 / 16, Math.abs(v[p + 2] + s.block.getZ() - cell.getZ() - 0.5), 1E-6);
					}
					plates[above ? 0 : 1]++;
				});
				assertArrayEquals(new int[]{1, 1}, plates);
			}
		}
	}

	@Test
	void topSignalsHaveClearSightLinesAndHandrailsReturnAfterRemoval() {
		checkTopSignals(Kind.GANTRY);
		checkTopSignals(Kind.REGIONAL);
	}

	private static void checkTopSignals(Kind kind) {
		for (int i = 0; i < 16; i++) {
			final OverheadSupport s = OverheadSupport.manual(kind, ORIGIN, 22.5F * i);
			final java.util.List<Position> cells = s.beamCells();
			assertTrue(cells.size() > 8 && cells.size() < 32);
			final int centre = cells.size() / 2;
			final long pair = 1L << 2 | 1L << centre | 1L << (centre + 1);
			for (long occupied : new long[]{0, pair, 0}) {
				final int[] rails = {0};
				final int[] across = {0};
				OverheadMesh.structure(s, false, occupied).draw((v, start, u1, v1, u2, v2, face, color) -> {
					if (tile(u1, v1) != 14) return;
					rails[0]++;
					double low = Double.POSITIVE_INFINITY;
					double high = Double.NEGATIVE_INFINITY;
					for (int p = start; p < start + 12; p += 3) {
						final double x = (v[p] - 0.5) * s.dx + (v[p + 2] - 0.5) * s.dz;
						low = Math.min(low, x);
						high = Math.max(high, x);
					}
					for (int k : new int[]{2, centre, centre + 1}) {
						final Position cell = cells.get(k);
						final double at = cell.getX() * s.dx + cell.getZ() * s.dz;
						if (low < at + 0.80 && high > at - 0.80) across[0]++;
					}
				});
				assertTrue(rails[0] > 0);
				assertEquals(occupied == 0, across[0] > 0);
			}
		}
	}

	@Test
	void regionalFrameHasClearSpaceUnderTheTrussAtBothDetailLevels() {
		final OverheadSupport s = OverheadSupport.manual(Kind.REGIONAL, ORIGIN, 180);
		for (boolean detailed : new boolean[]{false, true}) {
			final int[] counts = new int[16];
			OverheadMesh.structure(s, detailed).draw((v, start, u1, v1, u2, v2, face, color) -> {
				final int material = tile(u1, v1);
				counts[material]++;
				// The diagonal braces are confined to the ends of the beam.
				// Below those, only the legs and concrete feet should remain.
				for (int p = start; p < start + 12; p += 3) {
					final double x = v[p] - 0.5;
					final double fromLeg = Math.min(Math.abs(x), Math.abs(x - s.width()));
					if (v[p + 1] < OverheadSupport.BEAM) assertTrue(fromLeg < 1.5);
					if (v[p + 1] < OverheadSupport.BEAM - 1.5) assertTrue(fromLeg < 0.32);
				}
			});
			// No insulators, conductors, earth leads, warning signs or voltage plates.
			for (int tile : new int[]{5, 6, 7, 8, 9, 10, 12, 13}) assertEquals(0, counts[tile]);
			assertEquals(12, counts[4]); // Two concrete foundations
			assertEquals(12, counts[11]); // Two sole plates
			assertTrue(counts[14] > 0); // Walkway handrails
		}
	}

	private static int validate(OverheadMesh mesh) {
		final int[] count = {0};
		mesh.draw((v, i, u1, v1, u2, v2, normal, color) -> {
			assertTrue(u1 > 0 && v1 > 0 && u1 < u2 && v1 < v2 && u2 < 1 && v2 < 1);
			assertEquals(tile(u1, v1), tile(u2, v2));
			assertTrue(normal >= 0 && normal < 6);
			for (int j = i; j < i + 12; j++) assertTrue(Float.isFinite(v[j]));
			final double x = v[i + 3] - v[i], y = v[i + 4] - v[i + 1], z = v[i + 5] - v[i + 2];
			final double a = v[i + 9] - v[i], b = v[i + 10] - v[i + 1], c = v[i + 11] - v[i + 2];
			assertTrue(Math.abs(y * c - z * b) + Math.abs(z * a - x * c) + Math.abs(x * b - y * a) > 1E-7);
			count[0]++;
		});
		// The opaque and blended passes must partition the original faces,
		// including the short clamps between consecutive droppers.
		final java.util.Set<Integer> offsets = new java.util.HashSet<>();
		final OverheadMesh.Sink close = (v, i, u1, v1, u2, v2, face, color) -> {
			assertEquals(-1, color);
			assertTrue(offsets.add(i));
		};
		mesh.drawSolid(close);
		mesh.drawThin(close, 1, 2, 3, 0.00001);
		assertEquals(count[0], offsets.size());
		final int[] projected = {0};
		final OverheadMesh.Sink far = (v, i, u1, v1, u2, v2, face, color) -> {
			assertTrue((color >>> 24) > 0);
			for (int j = i; j < i + 12; j++) assertTrue(Float.isFinite(v[j]));
			projected[0]++;
		};
		mesh.drawSolid(far);
		mesh.drawThin(far, 105, -19, 42, 0.002);
		assertEquals(count[0], projected[0]);
		return count[0];
	}

	@Test
	void voltageAndWarningPlatesFaceOutwardsOnBothSides() {
		for (Kind kind : Kind.values()) {
			final int[] signs = new int[6];
			OverheadMesh.structure(post(kind, 0, false), true).draw((v, i, u1, v1, u2, v2, face, color) -> {
				final int tile = tile(u1, v1);
				if (tile == 12 || tile == 13) {
					assertEquals(v[i + 2] > 0.5 ? 4 : 5, face);
					signs[face]++;
				}
			});
			assertEquals(!kind.isWired() ? 0 : kind.isGantry() ? 4 : 2, signs[4]);
			assertEquals(signs[4], signs[5]);
		}
	}
}
