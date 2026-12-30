package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class BridgeEndTest {
	private static StructureSpan deck(StructureSettings settings, int start, int length) {
		final List<Frame> frames = new ArrayList<>();
		for (int i = start; i <= start+8; i+=2) {
			frames.add(new Frame(i, new Vector(0.5, -60 + i/8., 0.5-i), 1, 0, settings.pair() ? 3 : 0, 0));
		}
		final StructureSpan span = new StructureSpan(settings, frames, length, -1);
		return Objects.requireNonNull(StructureSpan.decode(span.anchor, span.encode(), new int[0]));
	}

	@Test
	void decksMeetTheLastOccupiedRowAtBothEndsAfterReload() {
		for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) for (Tracks lanes : Tracks.values())
			for (BridgeStart start : BridgeStart.values()) for (Bed bed : Bed.values()) for (Open open : Open.values()) {
				// The end choices belong to the tunnel menu. Bridges must also
				// close correctly after the user switches tools or types.
				final StructureSettings cfg = new StructureSettings(kind, lanes, bed, open, Pier.NONE, 16,
						End.CONTINUE, End.STATION, Clearance.BORE, start);
				final StructureSpan span = deck(cfg, 0, 8);
				final Set<Position> bank = start == BridgeStart.GROUND ? Collections.singleton(new Position(0,-61,0)) : Collections.emptySet();
				for (int detail = 0; detail <= 2; detail++) {
					final StructureMesh mesh = StructureModel.build(span, detail, bank);
					for (boolean exit : new boolean[]{false, true}) {
						final Frame frame = exit ? span.last() : span.frames[0];
						final double[] area = {0};
						mesh.draw(false, (v, index, mat, face, colour) -> {
							if (face != 2) return;
							double twice = 0;
							for (int j = 0; j < 4; j++) {
								final int a = index + 3*j, b = index + 3*((j+1)%4);
								final double d = (v[a+2]+span.anchor.getZ()-frame.centre.z)*(exit ? -1 : 1);
								final double y = v[a+1]+span.anchor.getY()-frame.centre.y;
								if (d < -1E-6 || y < -0.05 || y > 0) return;
								assertTrue(d <= 0.500001, "extends into the next block");
								twice += (double)v[a+2]*v[b] - (double)v[a]*v[b+2];
							}
							area[0] += twice/2;
						});
						assertEquals(frame.width(), area[0], 1E-6, kind+" missing half-block at "+(exit ? "exit" : "start"));
					}
				}
			}
	}

	@Test
	void intermediateSpanBoundariesDoNotGetExtraSlabs() {
		for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) {
			final StructureSettings cfg = new StructureSettings(kind, Tracks.SINGLE, Bed.SLAB, Open.CLOSED, Pier.NONE, 16,
					End.CONTINUE, End.CONTINUE, Clearance.BORE);
			for (int from : new int[]{0,8,16}) {
				final StructureSpan span = deck(cfg, from, 24);
				StructureModel.build(span, 2).draw(false, (v, index, mat, face, colour) -> {
					if (mat != StructureMesh.Material.CONCRETE.ordinal()) return;
					for (int i = index; i < index+12; i+=3) {
						final double z = v[i+2]+span.anchor.getZ();
						assertTrue(from == 0 && z >= 0.5 || from == 16 && z <= -23.5, "interior slab");
					}
				});
			}
		}
	}
}
