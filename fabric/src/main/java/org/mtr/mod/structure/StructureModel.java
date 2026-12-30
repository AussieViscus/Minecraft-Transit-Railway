package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureMesh.Material;
import org.mtr.mod.structure.StructureSettings.Bed;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Collections;
import java.util.Set;

import static org.mtr.mod.structure.StructureMesh.Material.*;
import static org.mtr.mod.structure.StructureMesh.rectangle;

/** Profile geometry shared by bridges, tunnel inverts and station throats.
 * Rail heads, fastenings and sleepers remain the user's own MTR rail. */
public abstract class StructureModel {
	static final double BRIDGE_DEPTH = 0.43;
	final StructureSpan span;
	final StructureSettings settings;
	final int detail;
	final StructureMesh mesh;
	final int[] roads, sides = {-1, 1};
	Frame a, b;
	boolean start, end;

	StructureModel(StructureSpan span, int detail) {
		this.span = span;
		this.settings = span.settings;
		this.detail = detail;
		final Position origin = span.anchor;
		mesh = new StructureMesh(new Vector(origin.getX(), origin.getY(), origin.getZ()));
		roads = settings.pair() ? sides : new int[]{0};
	}

	public static StructureMesh build(StructureSpan span, int detail) {
		return build(span, detail, Collections.emptySet());
	}

	public static StructureMesh build(StructureSpan span, int detail, Set<Position> bankCells) {
		final StructureModel model = span.settings.tunnel() ? new TunnelModel(span, detail) : new BridgeModel(span, detail);
		for (int i = 1; i < span.frames.length; i++) {
			model.a = span.frames[i-1];
			model.b = span.frames[i];
			model.start = model.a.s == 0;
			model.end = model.b.s == span.length;
			model.light();
			model.deck();
			model.section();
		}
		model.mesh.shade(1);
		model.fittings();
		if (!span.settings.tunnel()) {
			final Set<Position> bank = span.settings.bridgeStart == StructureSettings.BridgeStart.GROUND ? bankCells : Collections.emptySet();
			if (!bank.isEmpty()) BridgeModel.bank(model.mesh, bank);
			if (span.frames[0].s == 0) DeckApron.bridge(model.mesh, span.frames[0], false, bank);
			if (span.last().s == span.length) DeckApron.bridge(model.mesh, span.last(), true, bank);
		}
		return model.mesh.finish();
	}

	void light() {
	}

	abstract void section();
	abstract void fittings();

	private void deck() {
		final double depth = settings.tunnel() ? 1 : BRIDGE_DEPTH;
		// The full-width compression slab remains under every open side.
		for (int side : sides) {
			verge(FORM, side, settings.pair() ? -StructureSpan.BED_HALF_WIDTH : 0, -depth/2 - 0.028, depth - 0.056);
		}
		if (settings.pair()) {
			mesh.loft(FORM, rectangle(a, 0, -depth/2 - 0.028, 2*a.gap(), depth - 0.056, 0),
					rectangle(b, 0, -depth/2 - 0.028, 2*b.gap(), depth - 0.056, 0), start, end);
		}
		final boolean rock = settings.bed == Bed.BALLAST;
		for (int road : roads) {
			final double x = road * a.half, y = road * b.half;
			// Meet the underside of the sleepers without burying the 2-D rail.
			for (int sign : sides) {
				final double w = rock ? 1.40 : 1.32;
				final double h = rock ? 0.031 : 0.004;
				final double slope = rock ? 0.25 : 0.025;
				mesh.strip(rock ? BALLAST : SLAB, a.point(x, h), a.point(x + sign*w, h), b.point(y + sign*w, h), b.point(y, h), sign < 0);
				mesh.strip(rock ? BALLAST : JOINT, a.point(x + sign*w, h), a.point(x + sign*(w+slope), -0.058),
						b.point(y + sign*(w+slope), -0.058), b.point(y + sign*w, h), sign < 0);
				if (start) lip(a, x, w, h, slope, sign, false);
				if (end) lip(b, y, w, h, slope, sign, true);
			}
			if (detail > 0 && !rock) {
				final Material channel = settings.kind == StructureSettings.Kind.CITY_LOOP ? DRAIN : CHANNEL;
				band(channel, x, y, 0.008, 0.44, 0.006);
			}
		}
		for (int side : sides) {
			final boolean opened = settings.open(side);
			final double offset = opened ? StructureSpan.BED_HALF_WIDTH : 1.91;
			verge(opened ? CONCRETE : WALK, side, offset, -0.03, 0.055);
			if (!opened && detail > 0) band(GRATE, side * (a.half + 1.81), side * (b.half + 1.81), -0.028, 0.2, 0.058);
		}
		if (settings.pair()) {
			mesh.loft(WALK, rectangle(a, 0, -0.03, 2*a.gap(), 0.055, 0),
					rectangle(b, 0, -0.03, 2*b.gap(), 0.055, 0), start, end);
		}
	}

	private void lip(Frame f, double x, double w, double h, double slope, int sign, boolean exit) {
		mesh.strip(settings.bed == Bed.BALLAST ? BALLAST : SLAB, f.point(x, h), f.point(x + sign*w, h),
				f.point(x + sign*(w+slope), -0.058), f.point(x, -0.058), (sign < 0) == exit);
	}

	private void verge(Material m, int side, double inset, double y, double height) {
		final double wa = a.margin - inset, wb = b.margin - inset;
		mesh.loft(m, rectangle(a, side * (a.width() - wa/2), y, wa, height, 0),
				rectangle(b, side * (b.width() - wb/2), y, wb, height, 0), start, end);
	}

	void band(Material m, double x1, double x2, double y, double width, double height) {
		mesh.loft(m, rectangle(a, x1, y, width, height, 0), rectangle(b, x2, y, width, height, 0), start, end);
	}

	void edge(Material m, int side, double inset, double height, double width, double depth) {
		band(m, side*(a.width() - inset), side*(b.width() - inset), height, width, depth);
	}

	/** Place repetitive fittings by chainage rather than tessellation.
	 * A joint belongs to just one piece even on a subdivided radius. */
	void atIntervals(double interval, double offset, java.util.function.Consumer<Frame> consumer) {
		final double from = span.frames[0].s;
		final double first = Math.ceil((from - offset) / interval - 1E-8) * interval + offset;
		for (double d = first; d < span.last().s - 1E-8; d += interval) {
			if (d >= 0 && d <= span.length) consumer.accept(span.at(d));
		}
	}
}
