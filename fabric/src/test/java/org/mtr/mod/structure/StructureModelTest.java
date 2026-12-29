package org.mtr.mod.structure;

import org.junit.jupiter.api.Test;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSettings.*;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mtr.mod.structure.StructureMesh.Material;
import static org.mtr.mod.structure.StructureMesh.Material.*;

class StructureModelTest {
	private static final double Y = 81;
	private static final Material[] MATERIALS = Material.values();

	private static StructureSettings style(Kind kind, Tracks tracks, Bed bed, Open open, Pier pier, End start, End end, Clearance clearance) {
		final StructureSettings value = new StructureSettings(kind, tracks, bed, open, pier, 20, start, end, clearance);
		final StructureSettings decoded = StructureSettings.decode(value.encode());
		assertNotNull(decoded);
		assertEquals(value.encode(), decoded.encode());
		return decoded;
	}

	private static StructureSpan span(StructureSettings style) {
		final List<Frame> frames = new ArrayList<>();
		for (int i = 0; i <= 8; i += 2) frames.add(new Frame(i, new Vector(0.5, Y, 0.5 - i), 1, 0, style.pair() ? 3 : 0, 0));
		final boolean support = !style.tunnel() && style.pier != Pier.NONE;
		final StructureSpan s = new StructureSpan(style, frames, 8, support ? 2 : -1);
		final int[] feet = new int[s.feet().length];
		for (int i = 0; i < feet.length; i++) feet[i] = 59 + i;
		return Objects.requireNonNull(StructureSpan.decode(s.anchor, s.encode(), feet));
	}

	private static Map<Material, Integer> inspect(StructureSpan s, int lod) {
		final StructureMesh mesh = StructureModel.build(s, lod);
		final Map<Material, Integer> materials = new EnumMap<>(Material.class);
		for (boolean lights : new boolean[]{false, true}) {
			mesh.draw(lights, (vertices, i, tile, face, colour) -> {
				final Material m = MATERIALS[tile];
				assertEquals(lights, m == LIGHT || m == AMBER || m == EXIT);
				materials.merge(m, 1, Integer::sum);
				assertTrue(face >= 0 && face <= 5);
				assertEquals(255, colour >>> 24);
				for (int j = 0; j < 12; j += 3) {
					final double x = vertices[i+j] + s.anchor.getX() - 0.5;
					final double y = vertices[i+j+1] + s.anchor.getY() - Y;
					final double z = vertices[i+j+2] + s.anchor.getZ() - 0.5;
					assertTrue(Double.isFinite(x+y+z));
					assertTrue(Math.abs(x) <= s.frames[0].width()+0.12);
					if (s.settings.tunnel() && m == CONCRETE && y < 0) assertTrue(z >= -8.5 && z <= 0.5);
					else assertTrue(z > -8.2 && z < 0.2);
					assertTrue(y >= (s.settings.tunnel() ? -1.00001 : -23) && y < (s.settings.tunnel() ? s.crown()+0.1 : 1.5));
				}
			});
		}
		assertEquals(mesh.size(), materials.values().stream().mapToInt(Integer::intValue).sum());
		assertEquals(mesh.hasLights(), materials.containsKey(LIGHT) || materials.containsKey(AMBER));
		assertEquals(s.settings.bed == Bed.BALLAST, materials.containsKey(BALLAST));
		assertEquals(s.settings.bed == Bed.SLAB, materials.containsKey(SLAB));
		return materials;
	}

	@Test
	void decksAndSupportsAreIndependentAndSurviveSavingAndDetailChanges() {
		for (Kind kind : new Kind[]{Kind.CONCRETE, Kind.STEEL}) {
			for (Pier pier : Pier.values()) {
				for (Tracks tracks : Tracks.values()) {
					for (Bed bed : Bed.values()) {
						final StructureSpan s = span(style(kind, tracks, bed, Open.CLOSED, pier, End.CONTINUE, End.CONTINUE, Clearance.BORE));
						assertEquals(pier == Pier.NONE ? 0 : pier == Pier.STEEL ? 4 : s.settings.pair() ? 2 : 1, s.foundations.length);
						for (int lod = 0; lod < 3; lod++) {
							final Map<Material, Integer> m = inspect(s, lod);
							assertTrue(m.containsKey(kind == Kind.CONCRETE ? BOX : WEB));
							assertEquals(pier != Pier.NONE, m.containsKey(FOOTING));
							assertEquals(pier == Pier.CONCRETE, m.containsKey(TAPER));
							assertEquals(pier == Pier.STEEL, m.containsKey(RUST));
						}
					}
				}
			}
		}
	}

	@Test
	void tunnelProfilesKeepTheirIdentityAndRespectIndependentEnds() {
		for (Kind kind : new Kind[]{Kind.CITY_LOOP, Kind.METRO}) {
			for (Tracks tracks : Tracks.values()) {
				for (End start : End.values()) {
					for (End end : End.values()) {
						for (Clearance clearance : Clearance.values()) {
							final StructureSpan s = span(style(kind, tracks, Bed.SLAB, Open.CLOSED, Pier.NONE, start, end, clearance));
							assertEquals(clearance == Clearance.GANTRY ? 13 : clearance == Clearance.MASTS ? 10 : 6, s.crown());
							final int portals = (start == End.ENTRANCE ? 1 : 0) + (end == End.ENTRANCE ? 1 : 0);
							final Map<Material, Integer> m = inspect(s, 2);
							assertTrue(m.containsKey(kind == Kind.METRO ? METRO : LOOP));
							assertEquals(portals * (s.settings.pair() ? 2 : 1), m.getOrDefault(kind == Kind.METRO ? METRO_SIGN : LOOP_SIGN, 0));
							assertEquals(clearance == Clearance.BORE, m.containsKey(RAIL));
							assertTrue(m.containsKey(kind == Kind.METRO ? LIGHT : AMBER));
							assertEquals(start != End.CONTINUE, s.haunch(s.frames[0], 1) == 0);
							assertEquals(end != End.CONTINUE, s.haunch(s.last(), -1) == 0);
						}
					}
				}
			}
		}
	}

	@Test
	void openingAPlatformRemovesSideSteelworkButNeverCutsTheUnderside() {
		for (Kind kind : Kind.values()) {
			for (Tracks tracks : Tracks.values()) {
				final List<String> underside = new ArrayList<>();
				for (Open open : Open.values()) {
					final StructureSpan s = span(style(kind, tracks, Bed.BALLAST, open, Pier.NONE, End.CONTINUE, End.CONTINUE, Clearance.BORE));
					final List<String> current = new ArrayList<>();
					final double depth = s.settings.tunnel() ? 1 : 0.43;
					StructureModel.build(s, 2).draw(false, (v, i, mat, face, colour) -> {
						if (face == 3 && MATERIALS[mat] == FORM && Math.abs(v[i+1] + s.anchor.getY() - Y + depth) < 1E-5) {
							current.add(Arrays.toString(Arrays.copyOfRange(v, i, i + 12)));
						}
						for (int j = i; j < i+12; j += 3) {
							final double x = v[j] + s.anchor.getX() - 0.5;
							final double y = v[j+1] + s.anchor.getY() - Y;
							if (s.settings.open(x < 0 ? -1 : 1) && Math.abs(x) > s.frames[0].half + 1.67) {
								assertFalse(y > 0.05 && y < 4.55, "side fitting in the passenger opening");
							}
						}
					});
					assertEquals(s.settings.pair() ? 12 : 8, current.size());
					Collections.sort(current);
					if (open == Open.CLOSED) underside.addAll(current);
					else assertEquals(underside, current);
				}
			}
		}
	}

	@Test
	void differentVerticalCurvesLeaveBothSleeperSeatsLevel() {
		for (Kind kind : Kind.values()) {
			for (double rise : new double[]{-0.78, 0.6}) {
				final StructureSettings pair = style(kind, Tracks.SECOND_RIGHT, Bed.SLAB, Open.CLOSED, Pier.NONE, End.CONTINUE, End.CONTINUE, Clearance.BORE);
				final List<Frame> frames = new ArrayList<>();
				for (int i = 0; i <= 8; i += 2) {
					final Frame f = new Frame(i, new Vector(0.5, Y, 0.5-i), 1, 0, 3, rise);
					frames.add(f);
					for (int sign : new int[]{-1, 1}) {
						for (double offset : new double[]{-1.65, -0.75, 0, 0.75, 1.65}) {
							assertEquals(Y + sign * rise / 2, f.point(sign*3 + offset, 0).y, 1E-9);
						}
						assertEquals(Y + sign * rise / 4, f.point(sign*f.gap()/2, 0).y, 1E-9);
					}
				}
				final StructureSpan span = new StructureSpan(pair, frames, 8, -1);
				StructureModel.build(span, 2).draw(false, (v, i, mat, face, colour) -> {
					if (face == 2 && MATERIALS[mat] == SLAB) {
						for (int j = i; j < i+12; j += 3) {
							final double sign = Math.signum(v[j] + span.anchor.getX() - 0.5);
							assertEquals(Y + sign*rise/2 + 0.004, (double) v[j+1] + span.anchor.getY(), 1E-6);
						}
					}
				});
				for (StructureFootprint.Column c : StructureFootprint.survey(Collections.singletonList(span))) {
					if (Math.abs(c.x) >= 2) assertEquals((int)Math.floor(Y - 1 + Math.signum(c.x)*rise/2), c.low);
				}
			}
		}
	}

	@Test
	void aSideViewOfTheTrestleStaysVisibleEvenWhenLookingBelowTheAnchor() {
		final StructureSpan span = span(style(Kind.STEEL, Tracks.SINGLE, Bed.BALLAST, Open.CLOSED, Pier.STEEL, End.CONTINUE, End.CONTINUE, Clearance.BORE));
		final StructureMesh mesh = StructureModel.build(span, 2);
		assertTrue(mesh.visible(0, 59, 12, Math.PI, 0, 0.1));
		assertTrue(mesh.visible(0, 81, -60, 0, 0, 1.2));
		assertFalse(mesh.visible(0, 81, -60, Math.PI, 0, 1.2));
		assertFalse(mesh.visible(0, 80, 70, Math.PI/2, 0, 0.25));
		assertTrue(mesh.visible(0, 40, -4, 0, -Math.PI/2, 0.4));
		assertTrue(mesh.visible(0, 81, 50, Math.PI/2, 0, Double.POSITIVE_INFINITY));
	}

	@Test
	void everySelectableModeRoundTripsWithoutAliasing() {
		final Set<Integer> codes = new HashSet<>();
		for (Kind kind : Kind.values()) for (Tracks tracks : Tracks.values()) for (Bed bed : Bed.values()) for (Open open : Open.values())
			for (Pier pier : Pier.values()) for (End start : End.values()) for (End end : End.values()) for (Clearance c : Clearance.values()) {
				final StructureSettings settings = style(kind, tracks, bed, open, pier, start, end, c);
				assertTrue(codes.add(settings.encode()));
			}
	}
}
