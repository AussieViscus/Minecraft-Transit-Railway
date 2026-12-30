package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.structure.StructureMesh.Material.*;

class TunnelEndTest {
	private static StructureSpan bore(Kind kind, Tracks tracks, Open open, End end) {
		final StructureSettings style = new StructureSettings(kind, tracks, Bed.SLAB, open, Pier.NONE, 24, end, end, Clearance.BORE);
		final List<Frame> frames = new ArrayList<>();
		for (int i = 0; i <= 8; i++) frames.add(new Frame(i, new Vector(0.5, -60, 0.5 - i), 1, 0, style.pair() ? 3 : 0, 0));
		return new StructureSpan(style, frames, 8, -1);
	}

	@Test
	void fittedBoresKeepWireContactAndUseOnlyShortHangers() {
		for (Kind kind : new Kind[]{Kind.CITY_LOOP, Kind.METRO}) for (Tracks tracks : Tracks.values())
			for (Open open : Open.values()) for (End e : End.values()) {
				final StructureSpan s = bore(kind, tracks, open, e);
				assertEquals(6, s.crown());
				assertEquals(5.62, s.soffit(), 1E-9);
				for (int detail = 0; detail <= 2; detail++) {
					final StructureMesh mesh = StructureModel.build(s, detail);
					final DoubleSummaryStatistics contact = new DoubleSummaryStatistics(), poles = new DoubleSummaryStatistics();
					final DoubleSummaryStatistics overhead = new DoubleSummaryStatistics();
					mesh.draw(false, (v, offset, material, face, color) -> {
						for (int j = offset; j < offset + 12; j += 3) {
							final double y = (double)v[j+1] + s.anchor.getY() + 60;
							final double road = Math.abs(v[j] + s.anchor.getX() - 0.5) - s.frames[0].half;
							if (Math.abs(road) > 0.23 || y < 4) continue;
							if (material == RAIL.ordinal()) contact.accept(y);
							if (material == TRUSS.ordinal()) poles.accept(y);
							if (material == (kind == Kind.METRO ? CLAMP : CABLE).ordinal()) overhead.accept(y);
							if (material == LIGHT.ordinal() || material == LAMP_CASE.ordinal() || material == SHADOW.ordinal() ||
									material == METRO_SIGN.ordinal() || material == LOOP_SIGN.ordinal()) assertTrue(y > OverheadSupport.CONTACT + 0.22);
						}
					});
					assertEquals(OverheadSupport.CONTACT, contact.getMin(), 1E-6);
					assertTrue(poles.getCount() > 0);
					assertEquals(s.soffit()-0.036, poles.getMax(), 1E-6);
					assertTrue(poles.getMax()-poles.getMin() < 0.13);
					assertTrue(s.soffit()-overhead.getMax() > 0.11 && s.soffit()-overhead.getMax() < 0.18);
				}
			}
	}

	@Test
	void olderBoresKeepTheirCutAndGetTheSameLowerLining() {
		for (Kind kind : new Kind[]{Kind.CITY_LOOP, Kind.METRO}) for (Tracks tracks : Tracks.values()) {
			final StructureSpan fresh = bore(kind, tracks, Open.CLOSED, End.CONTINUE);
			final long[] data = fresh.encode();
			data[0] = fresh.settings.encode(); // exact header used before the roof was lowered
			final StructureSpan old = Objects.requireNonNull(StructureSpan.decode(fresh.anchor, data, new int[0]));
			assertArrayEquals(data, old.encode());
			assertEquals(kind == Kind.METRO ? 8 : 7, old.crown());
			assertEquals(fresh.soffit(), old.soffit());
			assertEquals(6, Objects.requireNonNull(StructureSpan.decode(fresh.anchor, fresh.encode(), new int[0])).crown());
			for (Frame f : old.frames) for (int side : new int[]{-1,1}) for (int i = 0; i <= StructureSpan.ARC; i++) {
				assertEquals(0, old.roof(f, side, i, true).distanceTo(fresh.roof(f, side, i, true)), 1E-8);
				assertTrue(old.roof(f, side, i, false).y >= fresh.roof(f, side, i, false).y - 1E-8);
			}
			for (StructureFootprint.Column c : StructureFootprint.survey(Collections.singletonList(old))) {
				if (c.x == 0) assertEquals(-61 + old.crown(), c.high);
			}
			data[0] |= 1L << 33;
			assertNull(StructureSpan.decode(fresh.anchor, data, new int[0]));
		}
	}
}
