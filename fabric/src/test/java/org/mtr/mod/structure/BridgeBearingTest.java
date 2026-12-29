package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.structure.StructureMesh.Material.*;

class BridgeBearingTest {
	@Test
	void renderedColumnsReachBothGirdersAcrossTheWholeSeatOnGradedCurves() {
		for (Kind kind : new Kind[]{Kind.STEEL, Kind.CONCRETE}) for (double rise : new double[]{-0.78, 0, 0.78})
			for (double grade : new double[]{-0.21, 0, 0.21}) for (int support : new int[]{0, 4, 8}) {
				final boolean pair = rise != 0;
				final StructureSettings settings = new StructureSettings(kind, pair ? Tracks.SECOND_LEFT : Tracks.SINGLE,
						Bed.SLAB, Open.CLOSED, Pier.CONCRETE, 16, End.CONTINUE, End.CONTINUE, Clearance.BORE, BridgeStart.GROUND);
				final List<Frame> frames = new ArrayList<>();
				for (int i = 0; i <= 8; i++) {
					final double t = (i - 4.)/32;
					final Vector p = new Vector(0.5 + 32*(1-Math.cos(t)), 80 + i*grade, 0.5 - 32*Math.sin(t));
					frames.add(new Frame(i, p, Math.cos(t), Math.sin(t), pair ? 3 : 0, rise));
				}
				final StructureSpan span = new StructureSpan(settings, frames, 8, support).supported(pair ? new int[]{62, 66} : new int[]{62});
				final Frame f = frames.get(support);
				for (int lod = 0; lod < 3; lod++) {
					final StructureMesh mesh = StructureModel.build(span, lod);
					if (kind == Kind.CONCRETE) checkShaft(mesh, pair ? 2 : 1);
					for (int road : pair ? new int[]{-1, 1} : new int[]{0}) {
						for (double along : new double[]{-0.89, 0.89}) {
							if (support == 0 && along < 0 || support == 8 && along > 0) continue;
							for (double offset : kind == Kind.STEEL ? new double[]{-1.17,1.17} : new double[]{-1.17,0,1.17}) {
								final Vector p = f.local(road*f.half + offset, 0, along);
								final Hit hit = new Hit(span, mesh, p);
								assertTrue(Double.isFinite(hit.girder) && Double.isFinite(hit.seatTop));
								assertTrue(hit.seatTop >= hit.girder, "daylight above bearing");
								if (kind == Kind.CONCRETE) {
									assertTrue(Double.isNaN(hit.capTop), "shelf across separate piers");
									assertTrue(hit.seatBottom <= hit.flareTop, "bearing floating above pier");
									assertEquals(0.053, hit.girder-hit.flareTop, 0.025);
								} else {
									assertTrue(hit.seatBottom <= hit.capTop, "bearing floating above cap");
									assertEquals(hit.capBottom, hit.flareTop, 1E-5);
								}
							}
						}
					}
				}
			}
	}

	private static void checkShaft(StructureMesh mesh, int count) {
		final Set<String> shaft = new HashSet<>(), head = new HashSet<>();
		mesh.draw(false, (v, i, mat, face, colour) -> {
			if (mat == CONCRETE.ordinal() || mat == TAPER.ordinal()) {
				for (int j = i; j < i+12; j+=3) {
					(mat == TAPER.ordinal() ? head : shaft).add(Arrays.toString(Arrays.copyOfRange(v, j, j+3)));
				}
			}
		});
		shaft.retainAll(head);
		assertEquals(count*8, shaft.size(), "continuous shaft-to-flare ring");
	}

	// Intersect a vertical ray with the actual triangles, independently of
	// the builder's grade, element dimensions and top-of-pier calculations.
	private static final class Hit {
		double girder = Double.POSITIVE_INFINITY, seatTop = Double.NEGATIVE_INFINITY, seatBottom = Double.POSITIVE_INFINITY;
		double capTop = Double.NaN, capBottom = Double.NaN, flareTop = Double.NaN;

		Hit(StructureSpan span, StructureMesh mesh, Vector p) {
			final double x = p.x-span.anchor.getX(), z = p.z-span.anchor.getZ();
			mesh.draw(false, (v, index, mat, face, colour) -> {
				if (face != 2 && face != 3) return;
				for (int j = index+3; j <= index+6; j+=3) {
					final double ax = v[j]-v[index], az = v[j+2]-v[index+2];
					final double bx = v[j+3]-v[index], bz = v[j+5]-v[index+2];
					final double det = ax*bz-az*bx;
					if (Math.abs(det)<1E-8) continue;
					final double u = ((x-v[index])*bz - (z-v[index+2])*bx)/det;
					final double w = (ax*(z-v[index+2]) - az*(x-v[index]))/det;
					if (u < -1E-6 || w < -1E-6 || u+w > 1.000001) continue;
					final double y = v[index+1]*(1-u-w)+v[j+1]*u+v[j+4]*w + span.anchor.getY()-p.y;
					if (mat == (span.settings.kind == Kind.CONCRETE ? BOX : STEEL).ordinal()) girder = Math.min(girder, y);
					if (mat == (span.settings.kind == Kind.CONCRETE ? BEARING : CONCRETE).ordinal() && y > -3.5) {
						seatTop = Math.max(seatTop, y);
						seatBottom = Math.min(seatBottom, y);
					}
					if (mat == FORM.ordinal() && y < -1 && y > -3.5) {
						if (face == 2) capTop = y;
						else capBottom = y;
					}
					if (mat == TAPER.ordinal() && face == 2) flareTop = y;
				}
			});
		}
	}
}
