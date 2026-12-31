package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.End;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DeckApronTest {
	@Test
	void staggeredApronFollowsBothBedEndsAndTurnsAtTheShoulders() {
		for (boolean exit : new boolean[]{false, true}) for (double stagger : new double[]{-2, 2}) {
			final Frame f = new Frame(0, new Vector(0.5, 65, 0.5), 0, 1, 3, 0, 4.5, stagger);
			final StructureMesh mesh = new StructureMesh(f.centre);
			DeckApron.bridge(mesh, f, exit, Collections.emptySet());
			final boolean[] covered = new boolean[3];
			mesh.finish().draw(false, (v, index, material, face, colour) -> {
				if (face != 2) return;
				for (int j = 0; j < 4; j++) {
					final int a = index + j * 3;
					final double z = v[a + 2];
					final double end = Math.max(-1, Math.min(1, z / f.gap())) * stagger / 2;
					final double outside = (exit ? 1 : -1) * (v[a] - end);
					assertTrue(outside >= -1E-6);
					assertEquals(-0.01 - 0.025 * outside, v[a + 1], 1E-6);
					covered[z < -2 ? 0 : z > 2 ? 2 : 1] = true;
				}
			});
			assertArrayEquals(new boolean[]{true, true, true}, covered);
		}
	}

	@Test
	void apronCoversOnlyTheOutsideFractionOfEveryIntersectedEndCell() {
		for (int degrees = 0; degrees < 360; degrees += 5) {
			final double t = Math.toRadians(degrees);
			for (double half : new double[]{0, 3}) for (boolean exit : new boolean[]{false, true}) {
				final double x = exit ? 28989999.5 : -0.5, z = exit ? -28500000.5 : 43.5;
				final Frame f = new Frame(exit ? 8 : 0, new Vector(x, 65, z), Math.cos(t), Math.sin(t), half, 0);
				final StructureMesh bridge = new StructureMesh(f.centre);
				DeckApron.bridge(bridge, f, exit, Collections.emptySet());
				checkCoverage(bridge, f, exit, 0.01, 0.025);
				for (End end : End.values()) {
					final StructureMesh tunnel = new StructureMesh(f.centre);
					DeckApron.tunnel(tunnel, f, exit, end);
					final boolean joint = end == End.CONTINUE;
					checkCoverage(tunnel, f, exit, joint ? 0.064 : 0.003, joint ? 0.25 : 0);
				}
			}
		}
	}

	private static void checkCoverage(StructureMesh apron, Frame f, boolean exit, double recess, double fall) {
		final double nx = f.nx, nz = f.nz;
		final Map<Integer, Double> areas = new HashMap<>();
		apron.finish().draw(false, (v, index, material, face, colour) -> {
			if (face != 2) return;
			double u = 0, w = 0, area = 0;
			for (int j = 0; j < 4; j++) {
				final int a = index + j*3, b = index + (j+1)%4*3;
				u += v[a];
				w += v[a+2];
				area += (double)v[a+2]*v[b] - (double)v[a]*v[b+2];
				final double distance = (exit ? 1 : -1)*(v[a]*nz - v[a+2]*nx);
				assertTrue(distance >= -1E-6);
				assertEquals(-recess - fall*distance, v[a+1], 1E-6);
			}
			assertTrue(area > 0);
			areas.merge(32*(int)Math.round(u/4) + (int)Math.round(w/4), area/2, Double::sum);
		});
		// Independent check: intersect the finite segment with each
		// square by parameter range, then integrate its outside area.
		for (int i = -9; i <= 9; i++) for (int j = -9; j <= 9; j++) {
			final double low = Math.max(-f.width(), Math.max(lower(i, nx), lower(j, nz)));
			final double high = Math.min(f.width(), Math.min(-lower(-i, nx), -lower(-j, nz)));
			if (low + 1E-7 >= high) continue;
			final double d = (i*nz - j*nx)*(exit ? 1 : -1);
			final double a = Math.abs(nx), b = Math.abs(nz), q = (a+b)/2 + d;
			final double expected = a*b < 1E-8 ? q : (q*q - square(q-a) - square(q-b))/(2*a*b);
			assertEquals(expected, areas.getOrDefault(32*i+j, 0.), 1E-6);
			areas.remove(32*i+j);
		}
		assertTrue(areas.isEmpty(), "apron extended into untouched terrain");
	}

	private static double lower(int cell, double unit) {
		if (Math.abs(unit) < 1E-8) return cell == 0 ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY;
		return (cell - Math.copySign(0.5, unit))/unit;
	}

	private static double square(double d) {
		return d > 0 ? d*d : 0;
	}
}
