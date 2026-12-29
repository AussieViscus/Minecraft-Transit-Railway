package org.mtr.mod.structure;

import org.mtr.core.tool.Vector;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Arrays;

/** Packed, immutable after construction. World positions stay double until
 * after the section origin is subtracted. The cache never retains a world. */
public final class StructureMesh {
	// 8 x 8 tile atlas. Keep in sync with tools/victrains/structure_art.py.
	public enum Material {
		CONCRETE, FORM, BOX, JOINT, BALLAST, SLAB, WALK, KERB,
		STEEL, WEB, ZINC, SHADOW, TRUSS, BEARING, RUST, TREAD,
		LOOP, METRO, SOOT, RIB, TRAY, CABLE, FIRE, PIPE,
		BAND, LIGHT, AMBER, DARK, DRAIN, GRATE, WALL, HOOD,
		LOOP_SIGN, METRO_SIGN, EXIT, STRIPE, PLATE, MESH, RED, MARK,
		CHANNEL, FOOTING, BLUE, TRACK, BOLTS, COPING, RUBBER, RAIL,
		CONDUIT, CLAMP, TAPER, LAMP_CASE, WARNING, WEATHER, SEAM, FENCE
	}
	private static final Vector Y = new Vector(0, 1, 0);
	private final Vector origin;
	private float[] points = new float[12 * 128];
	private short[] faces = new short[128];
	private int count, solids;
	private int shade = 127;
	private double centreX, centreY, centreZ, radius;

	public StructureMesh(Vector origin) {
		this.origin = origin;
	}

	public int size() {
		return count;
	}

	public StructureMesh finish() {
		points = Arrays.copyOf(points, 12 * count);
		faces = Arrays.copyOf(faces, count);
		if (count > 0) {
			double x1 = points[0], y1 = points[1], z1 = points[2], x2 = x1, y2 = y1, z2 = z1;
			for (int i = 3; i < points.length; i += 3) {
				x1 = Math.min(x1, points[i]);
				y1 = Math.min(y1, points[i + 1]);
				z1 = Math.min(z1, points[i + 2]);
				x2 = Math.max(x2, points[i]);
				y2 = Math.max(y2, points[i + 1]);
				z2 = Math.max(z2, points[i + 2]);
			}
			centreX = origin.x + (x1+x2)/2;
			centreY = origin.y + (y1+y2)/2;
			centreZ = origin.z + (z1+z2)/2;
			radius = Math.hypot(Math.hypot(x2-x1, y2-y1), z2-z1)/2 + 1;
		}
		// Pack bulbs and wayfinding into the last few faces. The ordinary
		// material and light passes each submit only their own geometry.
		solids = count;
		for (int i = 0; i < solids;) {
			if (lit(faces[i] & 63)) {
				final short value = faces[i];
				faces[i] = faces[--solids];
				faces[solids] = value;
				for (int j = 0; j < 12; j++) {
					final float point = points[i*12 + j];
					points[i*12 + j] = points[solids*12 + j];
					points[solids*12 + j] = point;
				}
			} else i++;
		}
		return this;
	}

	/** A conservative cone around the screen diagonal. The bounding
	 * sphere includes the foundations, even when the deck is off screen. */
	public boolean visible(double x, double y, double z, double yaw, double pitch, double slope) {
		if (!Double.isFinite(slope) || slope <= 0) return true;
		final double dx = centreX-x, dy = centreY-y, dz = centreZ-z;
		final double forward = (dz*Math.cos(yaw) - dx*Math.sin(yaw))*Math.cos(pitch) - dy*Math.sin(pitch);
		if (forward < -radius) return false;
		final double reach = forward*slope + radius*Math.hypot(1, slope);
		return dx*dx + dy*dy + dz*dz - forward*forward <= reach*reach;
	}

	private static boolean lit(int material) {
		return material == Material.LIGHT.ordinal() || material == Material.AMBER.ordinal() || material == Material.EXIT.ordinal();
	}

	public boolean hasLights() {
		return count > solids;
	}

	void shade(double factor) {
		shade = Math.max(0, Math.min(127, (int) Math.round(127 * factor)));
	}

	@FunctionalInterface
	public interface Sink {
		void draw(float[] points, int start, int material, int direction, int colour);
	}

	public void draw(boolean lights, Sink sink) {
		final int end = lights ? count : solids;
		for (int i = lights ? solids : 0; i < end; i++) {
			final int intensity = lights ? 255 : ((faces[i] >> 9 & 127) * 2 + 1);
			sink.draw(points, 12 * i, faces[i] & 63, faces[i] >> 6 & 7, 0xFF000000 | intensity * 0x10101);
		}
	}

	private static Vector cross(Vector a, Vector b) {
		return new Vector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
	}

	static Vector sub(Vector a, Vector b) {
		return a.add(-b.x, -b.y, -b.z);
	}

	static Vector mul(Vector a, double k) {
		return a.multiply(k, k, k);
	}

	private void point(int index, Vector v) {
		points[index] = (float) (v.x - origin.x);
		points[index + 1] = (float) (v.y - origin.y);
		points[index + 2] = (float) (v.z - origin.z);
	}

	public void quad(Material material, Vector a, Vector b, Vector c, Vector d) {
		final Vector n = cross(sub(c, a), sub(d, b));
		final double x = Math.abs(n.x), y = Math.abs(n.y), z = Math.abs(n.z);
		if (Math.max(x, Math.max(y, z)) < 1E-10) return;
		final int normal = x > y && x > z ? n.x > 0 ? 0 : 1 : y > z ? n.y > 0 ? 2 : 3 : n.z > 0 ? 4 : 5;
		if (count == faces.length) {
			faces = Arrays.copyOf(faces, count * 2);
			points = Arrays.copyOf(points, count * 24);
		}
		final int i = count * 12;
		point(i, a);
		point(i + 3, b);
		point(i + 6, c);
		point(i + 9, d);
		faces[count++] = (short) (material.ordinal() | normal << 6 | shade << 9);
	}

	/** Follow a strip with the same edges at both ends of the span.
	 * The winding follows the profile clockwise from its upper left. */
	void strip(Material material, Vector a, Vector b, Vector c, Vector d, boolean flip) {
		if (flip) quad(material, b, a, d, c);
		else quad(material, a, b, c, d);
	}

	/** Extrude a rectangular or tapered cross-section with four corners
	 * ordered clockwise, looking down the rail. */
	void loft(Material m, Vector[] a, Vector[] b, boolean start, boolean end) {
		for (int i = 0; i < 4; i++) {
			final int j = (i + 1) % 4;
			quad(m, a[i], a[j], b[j], b[i]);
		}
		if (start) quad(m, a[3], a[2], a[1], a[0]);
		if (end) quad(m, b[0], b[1], b[2], b[3]);
	}

	static Vector[] rectangle(Frame f, double x, double y, double w, double h, double along) {
		return new Vector[]{
				f.local(x - w/2, y + h/2, along), f.local(x + w/2, y + h/2, along),
				f.local(x + w/2, y - h/2, along), f.local(x - w/2, y - h/2, along)};
	}

	public void box(Material m, Frame f, double x, double y, double z, double width, double height, double depth) {
		loft(m, rectangle(f, x, y, width, height, z - depth / 2), rectangle(f, x, y, width, height, z + depth / 2), true, true);
	}

	public void bar(Material m, Vector a, Vector b, double width, double depth) {
		if (a.distanceTo(b) < 1E-5) return;
		final Vector axis = sub(b, a).normalize();
		final Vector u = cross(Math.abs(axis.y) > 0.99999 ? new Vector(0, 0, 1) : Y, axis).normalize();
		final Vector v = cross(axis, u);
		final Vector x = mul(u, width/2), y = mul(v, depth/2);
		final Vector p = sub(y, x), q = x.add(y), r = mul(p, -1), s = mul(q, -1);
		loft(m, new Vector[]{a.add(s), a.add(r), a.add(q), a.add(p)}, new Vector[]{b.add(s), b.add(r), b.add(q), b.add(p)}, true, true);
	}

	public void rod(Material m, Vector a, Vector b, double diameter) {
		bar(m, a, b, diameter, diameter);
	}
}
