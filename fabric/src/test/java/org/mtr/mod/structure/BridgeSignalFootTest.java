package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class BridgeSignalFootTest {
	@Test
	void allThreeSideBracesOverlapBothTheSlabAndTheClamps() {
		for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) for (int degrees = 0; degrees < 360; degrees += 15) {
			final double a = Math.toRadians(degrees), nx = Math.cos(a), nz = Math.sin(a);
			final StructureSettings settings = new StructureSettings(kind, Tracks.SINGLE, Bed.SLAB, Open.RIGHT,
					Pier.NONE, 16, End.CONTINUE, End.CONTINUE, Clearance.BORE);
			final Frame start = new Frame(0, new Vector(-4*nz, -0.7, 4*nx), nx, nz, 0, 0);
			final Frame end = new Frame(8, new Vector(4*nz, 0.7, -4*nx), nx, nz, 0, 0);
			final StructureSpan span = new StructureSpan(settings, Arrays.asList(start, end), 8, -1);
			for (int side : new int[]{-1, 1}) for (double overhang : new double[]{0.1, 0.5, 1.53})
				for (double gap : new double[]{-0.09, -0.5, -1.01, -1.95}) for (boolean bare : new boolean[]{true, false}) {
					final double x = side*nx*(start.width()+overhang), z = side*nz*(start.width()+overhang);
					final StructureMesh mesh = new StructureMesh(new Vector(x, 0, z));
					BridgeSignalFoot.add(mesh, span, x, gap, z, bare);
					final Set<Integer> slab = new HashSet<>(), pole = new HashSet<>();
					mesh.finish().draw(false, (v, i, material, face, colour) -> {
						if (material != StructureMesh.Material.STEEL.ordinal() && material != StructureMesh.Material.WEB.ordinal()) return;
						// Six faces per rectangular bar. Each bar must have
						// vertices inside the fascia and the square collar.
						final int bar = i / (6*12);
						for (int j = i; j < i+12; j+=3) {
							final double across = Math.abs((x+v[j])*nx + (z+v[j+2])*nz);
							if (across < start.width() && v[j+1] < -0.056 && v[j+1] > -0.43) slab.add(bar);
							if (Math.max(Math.abs(v[j]), Math.abs(v[j+2])) < 0.155 &&
									v[j+1] > (bare ? gap : gap-0.35) && v[j+1] < (bare ? gap+1 : gap)) pole.add(bar);
						}
					});
					assertEquals(3, slab.size(), "brace outside slab");
					assertEquals(slab, pole, "brace detached from signal pole");
				}
		}
	}

	@Test
	void socketConnectsTheGridPoleToTheDeckOnBothSidesOfRisingAndFallingBends() {
		int outboard = 0, inside = 0;
		for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) for (Open open : Open.values())
			for (double grade : new double[]{-0.21, 0, 0.21}) for (double half : new double[]{0, 3}) {
				final StructureSettings settings = new StructureSettings(kind, half == 0 ? Tracks.SINGLE : Tracks.SECOND_RIGHT,
						Bed.SLAB, open, Pier.NONE, 16, End.CONTINUE, End.CONTINUE, Clearance.BORE);
				final List<Frame> frames = new ArrayList<>();
				for (int i = 0; i <= 8; i++) {
					final double t = 0.63 + i/32.;
					frames.add(new Frame(i, new Vector(28000000.5 - 32*Math.cos(t), -50.5 + grade*i, -28500000.5 - 32*Math.sin(t)),
							Math.cos(t), Math.sin(t), half, half == 0 ? 0 : 0.7, 4.5 + 0.1*i));
				}
				final StructureSpan span = new StructureSpan(settings, frames, 8, -1);
				for (StructureFootprint.Column c : StructureFootprint.survey(Collections.singletonList(span))) {
					if (Math.abs(c.across) < c.width - 1.6) continue;
					final boolean handrail = c.edge() && !settings.open(c.side());
					final double x = c.x + 0.5, z = c.z + 0.5;
					final Frame f = span.nearest(x, z);
					final double y = f.point(c.across, 0).y;
					for (double trim : new double[]{0, 8.85/16}) {
						final double bottom = c.deck() + (handrail ? 2 : 1) + trim;
						final StructureMesh mesh = new StructureMesh(new Vector(x, y, z));
						BridgeSignalFoot.add(mesh, span, x, bottom, z, false);
						mesh.finish();
						if (Math.abs(c.across) > c.width + 0.05 && bottom < y-0.08) {
							assertTrue(reaches(mesh, 0, 0, bottom-y-0.25) >= bottom-y-1E-5, "trimmed stem above clamp");
							continue;
						}
						// Trace the square pole through the collar, down to the bearer.
						for (double dx : new double[]{-0.1, 0.1}) for (double dz : new double[]{-0.1, 0.1}) {
							assertTrue(reaches(mesh, dx, dz, -0.065) >= bottom-y-1E-5, "post above socket");
						}
						if (Math.abs(c.across) > c.width) {
							outboard++;
							// Follow the bracket horizontally back inside the rendered slab.
							final Vector deck = f.point(c.side()*(f.width()-0.12), 0);
							for (double t = 0; t <= 1; t+=0.125) {
								assertTrue(reaches(mesh, (deck.x-x)*t, (deck.z-z)*t, -0.065) > -0.065, "bracket misses fascia");
							}
						} else inside++;
					}
				}
			}
		assertTrue(outboard > 100 && inside > 100);
	}

	/** Intersect horizontal faces with a vertical ray. Accumulate overlapping
	 * solids and stop at the first air gap above the chosen datum. */
	private static double reaches(StructureMesh mesh, double x, double z, double start) {
		final TreeMap<Double, Integer> crossings = new TreeMap<>();
		mesh.draw(false, (v, i, material, face, colour) -> {
			if (face != 2 && face != 3) return;
			for (int j = i; j < i + 12; j+=3) {
				final int k = j == i+9 ? i : j+3;
				if (Math.abs(v[j+1]-v[i+1]) > 1E-6) return;
				final double cross = (v[k+2]-v[j+2])*(x-v[j]) - (v[k]-v[j])*(z-v[j+2]);
				if ((face == 2 ? cross : -cross) < -1E-6) return;
			}
			crossings.merge((double)v[i+1], face == 2 ? -1 : 1, Integer::sum);
		});
		int depth = 0;
		for (Map.Entry<Double, Integer> hit : crossings.entrySet()) {
			if (hit.getKey() > start && depth == 0) return start;
			depth += hit.getValue();
			if (depth == 0 && hit.getKey() >= start) return hit.getKey();
		}
		return start;
	}
}
