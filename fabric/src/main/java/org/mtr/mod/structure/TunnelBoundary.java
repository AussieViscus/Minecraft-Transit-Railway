package org.mtr.mod.structure;

import org.mtr.core.data.Position;
import org.mtr.core.tool.Angle;
import org.mtr.core.tool.Vector;

/** A portal belongs to a track, not every train under a roof. Match the
 * surveyed centre of either bore, including the stagger on paired curves. */
public final class TunnelBoundary {
	private final Vector centre;
	private final Angle direction;
	private boolean ahead, behind;

	public TunnelBoundary(Position node, Angle direction) {
		centre = new Vector(node.getX() + 0.5, node.getY(), node.getZ() + 0.5);
		this.direction = direction;
	}

	public void include(StructureSpan span) {
		if (!span.settings.tunnel() || !span.touchesEnd()) return;
		if (span.frames[0].s == 0) end(span.frames[0], 1);
		if (span.last().s == span.length) end(span.last(), -1);
	}

	private void end(StructureSpan.Frame frame, int inward) {
		if (frame.point(-frame.half, 0).distanceTo(centre) > 0.1 && frame.point(frame.half, 0).distanceTo(centre) > 0.1) return;
		final double alignment = (frame.nz * direction.cos - frame.nx * direction.sin) * inward;
		if (alignment > 0.95) ahead = true;
		if (alignment < -0.95) behind = true;
	}

	public boolean portal() {
		return ahead != behind;
	}
}
