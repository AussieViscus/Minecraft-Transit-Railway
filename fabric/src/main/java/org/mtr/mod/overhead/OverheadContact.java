package org.mtr.mod.overhead;

import org.mtr.core.tool.Vector;

/** Additional registration on a through support. A position on the turnout
 * plus its local heading, independent of the placement direction of the mast. */
public final class OverheadContact {
	public final Vector point;
	public final double angle;

	public OverheadContact(Vector point, double angle) {
		this.point = point;
		this.angle = angle;
	}

	public double across(OverheadSupport host) {
		return (point.x - host.foot.x) * host.dx + (point.z - host.foot.z) * host.dz;
	}

	public double along(OverheadSupport host) {
		return (point.x - host.foot.x) * host.dz - (point.z - host.foot.z) * host.dx;
	}

	public boolean fits(OverheadSupport host) {
		final double x = across(host);
		if (!Double.isFinite(angle) || !(Math.abs(point.y - host.foot.y - OverheadSupport.CONTACT) < 1.1) || !(Math.abs(along(host)) <= 2.4)) return false;
		if (host.kind.isGantry()) return host.kind.isWired() && x > 1 && x < host.width() - 1;
		switch (host.kind) {
			case LEFT: return x > 1 && x <= 12;
			case RIGHT: return x < -1 && x >= -12;
			case CENTRE: return Math.abs(x) > 2 && Math.abs(x) < 5;
			default: return false;
		}
	}

	public boolean same(OverheadContact other) {
		return point.distanceTo(other.point) < 0.05 && Math.abs(Math.cos(angle - other.angle)) > 0.995;
	}
}
