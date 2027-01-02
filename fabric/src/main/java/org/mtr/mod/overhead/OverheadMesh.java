package org.mtr.mod.overhead;

import org.joml.FrustumIntersection;
import org.mtr.core.data.Position;
import org.mtr.core.tool.Vector;
import org.mtr.mod.overhead.OverheadSupport.Kind;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.List;

import static org.mtr.mod.overhead.OverheadSupport.*;

/** Solid, lit quads in local block coordinates. Mesh caches contain only geometry
 * and material data, never a World or a block entity. */
public final class OverheadMesh {
	private static final int ZINC = 0, WEB = 1, STEEL = 2, BRACKET = 3, CONCRETE = 4, CERAMIC = 5, WIRE = 6, CONTACT_WIRE = 7;
	private static final int COPPER = 8, GLAZE = 9, CABLE = 10, BASE = 11, WARNING = 12, PLATE = 13, RAILING = 14, CLAMP = 15;
	private static final double WIRE_HEIGHT = 0.032;
	private static final double MAX_PIXEL_WIDTH = 0.26;
	private static final Vector Y = new Vector(0, 1, 0);
	private float[] vertices = new float[12 * 256];
	private byte[] faces = new byte[256];
	private int count;
	private final List<Member> members = new ArrayList<>();
	private float minX, minY, minZ, maxX, maxY, maxZ;

	public static OverheadMesh structure(OverheadSupport support, boolean detailed) {
		return structure(support, detailed, 0);
	}

	public static OverheadMesh structure(OverheadSupport support, boolean detailed, long topMounts) {
		return structure(support, detailed, topMounts, 0);
	}

	public static OverheadMesh structure(OverheadSupport support, boolean detailed, long topMounts, int hanging) {
		return structure(support, detailed, topMounts, hanging, Collections.emptyMap());
	}

	public static OverheadMesh structure(OverheadSupport support, boolean detailed, long topMounts, int hanging, Map<Integer, OverheadContact> arms) {
		return structure(support, detailed, topMounts, 0, hanging, arms);
	}

	public static OverheadMesh structure(OverheadSupport support, boolean detailed, long topMounts, long bottomMounts, int hanging, Map<Integer, OverheadContact> arms) {
		final Builder b = new Builder(support, detailed);
		b.structure(topMounts, bottomMounts, hanging, arms);
		return b.mesh.finish();
	}

	public static OverheadMesh span(OverheadSupport support, OverheadSupport other) {
		return span(support, other, support.connections(other));
	}

	public static OverheadMesh span(OverheadSupport support, OverheadSupport other, long lanes) {
		return span(support, other, lanes, Collections.emptyMap(), 0, 0);
	}

	public static OverheadMesh span(OverheadSupport support, OverheadSupport other, long lanes, Map<Long, OverheadWire> wires, int hanging, int otherHanging) {
		return span(support, other, lanes, wires, hanging, otherHanging, Collections.emptyMap(), Collections.emptyMap());
	}

	public static OverheadMesh span(OverheadSupport support, OverheadSupport other, long lanes, Map<Long, OverheadWire> wires, int hanging, int otherHanging,
			Map<Integer, OverheadContact> arms, Map<Integer, OverheadContact> otherArms) {
		final Builder b = new Builder(support, false);
		if (support.kind.isWired() && other.kind.isWired()) {
			// One feeder on each verge of the connected group, even on a
			// three-to-four track transition. Inner tracks get the contact
			// wire and messenger without duplicate coincident feeders.
			int low = SLOTS, high = -1;
			for (int i = 0; i < support.kind.lanes; i++) for (int j = 0; j < other.kind.lanes; j++) {
				final long bit = lanePair(i, j);
				if ((lanes & bit) != 0 && !wires.getOrDefault(bit, OverheadWire.STRAIGHT).branch) {
					low = Math.min(low, i);
					high = Math.max(high, i);
				}
			}
			for (int first = 0; first < support.kind.limit(); first++) {
				if (!available(support, first, arms)) continue;
				for (int second = 0; second < other.kind.limit(); second++) {
					final long bit = lanePair(first, second);
					if ((lanes & bit) == 0 || !available(other, second, otherArms)) continue;
					b.span(other, first, second, wires.getOrDefault(bit, OverheadWire.STRAIGHT), hanging, otherHanging,
							first < support.kind.lanes ? support.wire(first) : arms.get(first).point,
							second < other.kind.lanes ? other.wire(second) : otherArms.get(second).point, low, high);
				}
			}
		}
		return b.mesh.finish();
	}

	private static boolean available(OverheadSupport support, int lane, Map<Integer, OverheadContact> arms) {
		if (lane < support.kind.firstArm()) return lane < support.kind.lanes;
		return arms.containsKey(lane) && arms.get(lane).fits(support);
	}

	private OverheadMesh finish() {
		vertices = Arrays.copyOf(vertices, count * 12);
		faces = Arrays.copyOf(faces, count);
		if (count > 0) {
			minX = maxX = vertices[0];
			minY = maxY = vertices[1];
			minZ = maxZ = vertices[2];
			for (int i = 3; i < vertices.length; i += 3) {
				minX = Math.min(minX, vertices[i]);
				minY = Math.min(minY, vertices[i + 1]);
				minZ = Math.min(minZ, vertices[i + 2]);
				maxX = Math.max(maxX, vertices[i]);
				maxY = Math.max(maxY, vertices[i + 1]);
				maxZ = Math.max(maxZ, vertices[i + 2]);
			}
		}
		return this;
	}

	public boolean hasSolid() {
		return count > members.size() * 6;
	}

	public boolean hasThin() {
		return !members.isEmpty();
	}

	/** A wire can cross the view with both feet outside it. Test each full
	 * mesh independently, including sag, extra arms and the far end of a truss.
	 * Allow two widths for the growing cross section and offset contact base. */
	public boolean visible(FrustumIntersection frustum, float x, float y, float z) {
		final float pad = (float) (2 * MAX_PIXEL_WIDTH);
		return frustum.testAab(x + minX - pad, y + minY - pad, z + minZ - pad, x + maxX + pad, y + maxY + pad, z + maxZ + pad);
	}

	public void draw(Sink sink) {
		for (int i = 0; i < count; i++) emit(sink, i, vertices, i * 12, -1);
	}

	/** Solid parts use the normal cutout layer. Leave the thin rods and
	 * conductors for the pass that can blend a fraction of a pixel. */
	public void drawSolid(Sink sink) {
		int face = 0;
		for (Member member : members) {
			for (; face < member.first; face++) emit(sink, face, vertices, 12 * face, -1);
			face += 6;
		}
		for (; face < count; face++) emit(sink, face, vertices, 12 * face, -1);
	}

	/** A thin conductor can project to a fraction of a pixel and break into
	 * disconnected dashes. Here only the submitted faces grow to one pixel,
	 * with reduced coverage. Original coordinates remain exact at short range.
	 * Adjacent spans evaluate the same width at their common attachment. */
	public void drawThin(Sink sink, double x, double y, double z, double pixel) {
		float[] scratch = null;
		for (Member member : members) {
			int face = member.first;
			final double start = member.scale(member.a, x, y, z, pixel);
			final double end = member.scale(member.b, x, y, z, pixel);
			if (start == 1 && end == 1) {
				for (; face < member.first + 6; face++) emit(sink, face, vertices, 12 * face, -1);
				continue;
			}
			if (scratch == null) scratch = new float[12];
			final int alpha = (int) Math.round(255 * Math.pow(2 / (start + end), 0.7));
			for (int side = 0; side < 6; side++, face++) {
				for (int i = 0; i < 12; i += 3) {
					// Four lengthwise faces have two vertices on each end.
					// The remaining two faces close the start and end.
					final boolean first = side < 4 ? i < 6 : side == 4;
					final Vector base = first ? member.a : member.b;
					final double factor = first ? start : end;
					final int j = 12 * face + i;
					scratch[i] = (float) (base.x + factor * (vertices[j] - base.x));
					scratch[i + 1] = (float) (base.y + factor * (vertices[j + 1] - base.y));
					scratch[i + 2] = (float) (base.z + factor * (vertices[j + 2] - base.z));
				}
				emit(sink, face, scratch, 0, alpha << 24 | 0xFFFFFF);
			}
		}
	}

	private void emit(Sink sink, int face, float[] points, int offset, int color) {
		final int material = faces[face] & 15;
		final float u = (material % 4) * 0.25F;
		final float v = (material / 4) * 0.25F;
		sink.quad(points, offset, u + 0.003F, v + 0.003F, u + 0.247F, v + 0.247F, faces[face] >>> 4, color);
	}

	private static final class Member {
		private final int first;
		private final Vector a, b;
		private final double width;

		Member(int first, Vector a, Vector b, double width) {
			this.first = first;
			this.a = a;
			this.b = b;
			this.width = width;
		}

		double scale(Vector point, double x, double y, double z, double pixel) {
			final double dx = x - point.x, dy = y - point.y, dz = z - point.z;
			final double target = pixel * Math.sqrt(dx * dx + dy * dy + dz * dz);
			return Math.max(1, Math.min(MAX_PIXEL_WIDTH, target) / width);
		}
	}

	@FunctionalInterface
	public interface Sink {
		void quad(float[] vertices, int offset, float u1, float v1, float u2, float v2, int face, int color);
	}

	private void quad(int material, Vector a, Vector b, Vector c, Vector d) {
		if (count >= faces.length) {
			vertices = Arrays.copyOf(vertices, vertices.length * 2);
			faces = Arrays.copyOf(faces, faces.length * 2);
		}
		final Vector n = cross(sub(b, a), sub(d, a));
		final double x = Math.abs(n.x), y = Math.abs(n.y), z = Math.abs(n.z);
		final int normal = x > y && x > z ? n.x > 0 ? 0 : 1 : y > z ? n.y > 0 ? 2 : 3 : n.z > 0 ? 4 : 5;
		final int start = count * 12;
		put(start, a);
		put(start + 3, b);
		put(start + 6, c);
		put(start + 9, d);
		faces[count++] = (byte) (material | normal << 4);
	}

	private void put(int index, Vector p) {
		vertices[index] = (float) p.x;
		vertices[index + 1] = (float) p.y;
		vertices[index + 2] = (float) p.z;
	}

	private static Vector sub(Vector a, Vector b) {
		return a.add(-b.x, -b.y, -b.z);
	}

	private static Vector cross(Vector a, Vector b) {
		return new Vector(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x);
	}

	private static Vector times(Vector vector, double scale) {
		return vector.multiply(scale, scale, scale);
	}

	private static final class Builder {
		private final OverheadMesh mesh = new OverheadMesh();
		private final OverheadSupport support;
		private final Vector origin;
		private final double grade;
		private final boolean detailed;

		Builder(OverheadSupport support, boolean detailed) {
			this.detailed = detailed;
			this.support = support;
			origin = new Vector(support.block.getX(), support.block.getY(), support.block.getZ());
			grade = support.foot.y - origin.y;
		}

		private Vector p(double x, double y, double z) {
			return sub(support.point(x, y, z), origin);
		}

		private void box(int material, double x, double y, double z, double width, double height, double depth) {
			bar(material, p(x, y, z - depth / 2), p(x, y, z + depth / 2), width, height);
		}

		private void rod(int material, double x1, double y1, double z1, double x2, double y2, double z2, double size) {
			thin(material, p(x1, y1, z1), p(x2, y2, z2), size);
		}

		/** Keep the vertical faces of sloping and diagonal members upright. */
		private void bar(int material, Vector a, Vector b, double width, double height) {
			if (a.distanceTo(b) < 1E-6) return;
			final Vector axis = sub(b, a).normalize();
			final Vector ref = Math.abs(axis.y) > 0.9999 ? new Vector(support.dz, 0, -support.dx) : Y;
			final Vector u = cross(ref, axis).normalize();
			final Vector v = cross(axis, u);
			final Vector right = times(u, width / 2);
			final Vector up = times(v, height / 2);
			final Vector tl = sub(up, right), tr = up.add(right), bl = times(tr, -1), br = times(tl, -1);
			final Vector a0 = a.add(bl), a1 = a.add(br), a2 = a.add(tr), a3 = a.add(tl);
			final Vector b0 = b.add(bl), b1 = b.add(br), b2 = b.add(tr), b3 = b.add(tl);
			mesh.quad(material, a0, a1, b1, b0);
			mesh.quad(material, a1, a2, b2, b1);
			mesh.quad(material, a2, a3, b3, b2);
			mesh.quad(material, a3, a0, b0, b3);
			mesh.quad(material, a0, a3, a2, a1);
			mesh.quad(material, b0, b1, b2, b3);
		}

		private void structure(long topMounts, long bottomMounts, int hanging, Map<Integer, OverheadContact> arms) {
			final boolean gantry = support.kind.isGantry();
			final boolean centre = support.kind == Kind.CENTRE;
			final double beam = support.beamHeight - grade;
			final double top = gantry ? beam + 0.97 : support.mastTop();
			final double pole = gantry ? dropColumn(support.drop(0), arms) : 0;
			final double farPole = support.kind.tracks > 2 ? dropColumn(support.drop(2), arms) : pole;
			mast(0, top, support.kind == Kind.RIGHT ? 1 : -1, gantry);
			if (gantry) {
				mast(support.width(), top, 1, true);
				portal(beam, topMounts, bottomMounts);
				if (support.kind.isWired()) {
					suspension(beam, pole);
					if (support.kind.tracks > 2) suspension(beam, farPole);
				}
			}
			if (!support.kind.isWired()) return;
			for (int lane = 0; lane < support.kind.lanes; lane++) {
				final double arm = support.across(lane);
				cantilever(lane < 2 ? pole : farPole, arm, support.messengerOffset(lane, hanging), support.level(lane), support.lane(lane).along,
						lane % 2 == 0 || Math.abs(support.level(lane) - support.level(lane - 1)) > 0.001);
				if (lane != 0 && lane != support.kind.lanes - 1) continue;
				final double fx = support.feederOffset(lane);
				feeder(gantry && lane > 0 ? support.width() : 0, fx, centre);
			}
			for (OverheadContact arm : arms.values()) if (arm.fits(support)) registration(arm, beam, gantry);
		}

		/** Keep the central steel drop clear of a diagonal messenger
		 * passing under the middle of a portal. Only its seat moves. */
		private double dropColumn(double centre, Map<Integer, OverheadContact> arms) {
			if (arms.isEmpty()) return centre;
			double best = centre, score = -1;
			for (double offset : new double[]{0, -0.87, 0.87, -1.27, 1.27}) {
				final double x = centre + offset;
				double clearance = 0.83;
				for (OverheadContact arm : arms.values()) {
					final Vector p = support.point(x, 0, 0);
					final double distance = Math.abs((p.x - arm.point.x) * Math.sin(arm.angle) - (p.z - arm.point.z) * Math.cos(arm.angle));
					clearance = Math.min(clearance, distance);
				}
				if (clearance > score) {
					score = clearance;
					best = x;
				}
			}
			return best;
		}

		private void registration(OverheadContact arm, double beam, boolean gantry) {
			final double x = arm.across(support), z = arm.along(support);
			final double low = arm.point.y - support.foot.y;
			final double high = low + MESSENGER - CONTACT;
			final double side = Math.copySign(1, x);
			final double offset = Math.copySign(1, z);
			final double knuckle;
			if (gantry) {
				// A short outrigger sits on the truss face. Its braced hanger
				// carries the third (or fourth) contact independently.
				final double dir = x <= support.railMidpoint() ? -1 : 1;
				knuckle = x + dir * 0.58;
				box(BRACKET, x, beam + 0.127, offset * 0.31, 0.36, 0.25, 0.19);
				rod(ZINC, x, beam + 0.13, 0, x, beam + 0.13, z + offset * 0.14, 0.102);
				rod(WEB, x, beam + 0.85, offset * 0.31, x, beam + 0.13, z, 0.068);
				rod(STEEL, x, beam + 0.13, z, x, high + 0.413, z, 0.076);
				rod(WEB, x + dir * 0.76, beam + 0.071, offset * 0.31, x, high + 0.458, z, 0.046);
				rod(ZINC, x, high + 0.425, z, knuckle, high + 0.425, z, 0.061);
				rod(STEEL, knuckle, high + 0.425, z, knuckle, low + 0.149, z, 0.05);
				insulatorAt(knuckle, low + 0.679, z);
			} else {
				// Twin cantilever on the same face, offset along the line so
				// the second registration tube clears the through equipment.
				knuckle = x - side * 0.71;
				final double top = high + 0.43;
				final double steady = low + 0.354;
				for (double y : new double[]{steady, top}) {
					rod(BRACKET, 0, y, 0, 0, y, z + offset * 0.112, 0.097);
					rod(WEB, 0, y - 0.32, 0, 0, y, z, 0.058);
					box(CLAMP, 0, y, z, 0.13, 0.14, 0.135);
				}
				rod(ZINC, 0, top, z, x + side * 0.095, top, z, 0.071);
				rod(WEB, 0, high - 0.317, 0, x - side * 0.55, top, z, 0.06);
				rod(STEEL, 0, top + 0.185, 0, x - side * 0.55, top, z, 0.026);
				box(BRACKET, x - side * 0.55, top, z, 0.106, 0.097, 0.098);
				rod(ZINC, 0, steady, z, knuckle, steady, z, 0.057);
				rod(STEEL, knuckle, steady, z, knuckle, low + 0.149, z, 0.04);
				if (detailed) porcelain(p(side * 0.54, steady, z), new Vector(support.dx, 0, support.dz), 0.047, 0.073);
				else box(CERAMIC, side * 0.54, steady, z, 0.224, 0.128, 0.128);
			}
			insulatorAt(x, high + 0.212, z);
			box(BRACKET, knuckle, low + 0.149, z, 0.087, 0.075, 0.096);
			rod(BRACKET, knuckle, low + 0.149, z, x, low + 0.062, z, 0.035);
			// Both jaws follow the turnout heading, not the parallel road.
			final Vector jaw = new Vector(Math.cos(arm.angle) * 0.114, 0, Math.sin(arm.angle) * 0.114);
			for (double y : new double[]{low + 0.058, high + 0.014}) {
				final Vector seat = p(x, y, z);
				bar(CLAMP, sub(seat, jaw), seat.add(jaw), 0.073, 0.061);
			}
		}

		private void mast(double x, double top, int outside, boolean portal) {
			final double width = portal ? 0.34 : 0.265;
			// Bored footing, grouted sole plate, four exposed anchor nuts.
			box(CONCRETE, x, (0.32 - grade) / 2, 0, 0.62, 0.32 + grade, 0.62);
			box(BASE, x, 0.352, 0, 0.53, 0.064, 0.53);
			if (detailed) for (int i : new int[]{-1, 1}) {
				for (int j : new int[]{-1, 1}) {
					box(BRACKET, x + i * 0.212, 0.419, j * 0.208, 0.06, 0.075, 0.06);
				}
			}
			column(x, 0.384, top, width);
			box(BRACKET, x, top + 0.016, 0, width + 0.032, 0.032, width + 0.032);
			if (!detailed || !support.kind.isWired()) return;
			// A dark downlead tucked into the web runs to the earth bond.
			final double lead = x + outside * (width / 2 + 0.025);
			rod(CABLE, lead, 0.37, 0, lead, 1.315, 0, 0.024);
			box(BRACKET, lead, 1.266, 0, 0.078, 0.142, 0.07);
			for (int i : new int[]{-1, 1}) {
				final double z = i * (width / 2 + 0.011);
				box(STEEL, x, 2.22, z, 0.31, 0.315, 0.021);
				box(WEB, x, 2.553, z, 0.31, 0.15, 0.02);
				decal(WARNING, x, 2.22, z + i * 0.012, 0.293, 0.298, i);
				decal(PLATE, x, 2.553, z + i * 0.011, 0.292, 0.137, i);
			}
		}

		private void decal(int tile, double x, double y, double z, double w, double h, int side) {
			final double d = -w * side / 2;
			mesh.quad(tile, p(x - d, y - h / 2, z), p(x + d, y - h / 2, z), p(x + d, y + h / 2, z), p(x - d, y + h / 2, z));
		}

		private void column(double x, double low, double top, double width) {
			final double y = (low + top) / 2;
			box(WEB, x, y, 0, 0.054, top - low, width - 0.059);
			for (int sign : new int[]{-1, 1}) {
				box(ZINC, x, y, sign * (width - 0.032) / 2, width, top - low, 0.032);
			}
		}

		private void sleeve(double x, double y, double d) {
			box(STEEL, x, y, 0, d + 0.072, 0.112, d + 0.064);
			if (detailed) for (int sign : new int[]{-1, 1}) {
				box(CLAMP, x, y, sign * (d + 0.087) / 2, 0.154, 0.063, 0.042);
			}
		}

		private void cantilever(double pole, double contact, double offset, double level, double along, boolean mount) {
			final double target = contact + offset;
			final double high = MESSENGER + level;
			final double low = CONTACT + level;
			// Swing both booms about the drop column. A staggered end
			// registration can be several metres ahead of the beam.
			final double reach = Math.max(1E-7, Math.hypot(target - pole, along));
			final double x = (target - pole) / reach, z = along / reach;
			// Twin stays, upper boom and suspended messenger insulator.
			if (mount) {
				sleeve(pole, high + 0.435, 0.265);
				sleeve(pole, high - 0.397, 0.265);
			}
			final double braceX = target - x * 0.598, braceZ = along - z * 0.598;
			rod(ZINC, pole + x * 0.115, high + 0.438, z * 0.115, target + x * 0.105, high + 0.438, along + z * 0.105, 0.071);
			rod(WEB, pole, high - 0.394, 0, braceX, high + 0.438, braceZ, 0.065);
			rod(STEEL, pole, high + 0.603, 0, target - x * 0.645, high + 0.454, along - z * 0.645, 0.021);
			box(BRACKET, braceX, high + 0.438, braceZ, 0.108, 0.103, 0.104);
			insulatorAt(target, high + 0.212, along);
			box(CLAMP, target, high + 0.014, along, 0.093, 0.074, 0.123);
			// The registration tube is insulated at the mast. Its short,
			// cranked steady arm bears on the top of the contact clamp.
			final double steady = low + 0.29;
			if (mount) sleeve(pole, steady, 0.265);
			final double tip = offset == 0 ? 0.395 : 0.064;
			rod(ZINC, pole, steady, 0, target + x * tip, steady, along + z * tip, 0.056);
			final double collar = pole + x * 0.435;
			if (detailed) {
				final Vector axis = new Vector(x * support.dx + z * support.dz, 0, x * support.dz - z * support.dx);
				porcelain(p(collar, steady, z * 0.435), axis, 0.047, 0.073);
			} else {
				box(CERAMIC, collar, steady, z * 0.435, 0.221, 0.127, 0.127);
			}
			final double joint = reach / 2 + Math.min(0.365, reach / 4);
			final double kx = pole + x * joint, kz = z * joint;
			box(BRACKET, kx, steady, kz, 0.11, 0.098, 0.09);
			rod(STEEL, kx, steady, kz, kx, low + 0.092, kz, 0.037);
			rod(STEEL, kx, low + 0.092, kz, kx + x * 0.218, low + 0.184, kz + z * 0.218, 0.034);
			rod(BRACKET, kx + x * 0.218, low + 0.184, kz + z * 0.218, contact, low + 0.048, along, 0.033);
			box(CLAMP, contact, low + 0.049, along, 0.076, 0.049, 0.098);
		}

		private void insulator(double x, double y) {
			insulatorAt(x, y, 0);
		}

		private void insulatorAt(double x, double y, double z) {
			box(BRACKET, x, y, z, 0.056, 0.42, 0.056);
			if (detailed) {
				porcelain(p(x, y, z), Y, 0.051, 0.09);
				box(CLAMP, x, y + 0.145, z, 0.081, 0.05, 0.081);
				box(CLAMP, x, y - 0.145, z, 0.081, 0.05, 0.081);
			} else {
				box(CERAMIC, x, y, z, 0.15, 0.25, 0.15);
			}
		}

		// Five flared porcelain sheds. The skirt and the narrow glazed edge
		// catch different amounts of light, even on the horizontal insulator.
		private void porcelain(Vector centre, Vector axis, double pitch, double radius) {
			final Vector u = axis.y == 0 ? new Vector(axis.z, 0, -axis.x) : new Vector(support.dz, 0, -support.dx);
			final Vector v = cross(axis, u);
			final int sides = 8;
			final Vector[] rim = new Vector[sides];
			for (int i = 0; i < sides; i++) {
				final double angle = i * (Math.PI * 2 / sides);
				rim[i] = times(u, Math.cos(angle)).add(times(v, Math.sin(angle)));
			}
			for (int i = -2; i <= 2; i++) {
				final double r = radius * (i == -2 ? 0.91 : 1);
				final Vector base = centre.add(times(axis, pitch * i));
				final Vector a = base.add(times(axis, -0.50 * pitch));
				final Vector b = base.add(times(axis, -0.36 * pitch));
				final Vector c = base.add(times(axis, -0.12 * pitch));
				final Vector d = base.add(times(axis, 0.50 * pitch));
				final double core = radius * 0.49;
				for (int j = 0; j < sides; j++) {
					final Vector l = rim[j];
					final Vector h = rim[(j + 1) % sides];
					final Vector bl = b.add(times(l, r)), bh = b.add(times(h, r));
					final Vector cl = c.add(times(l, r)), ch = c.add(times(h, r));
					mesh.quad(CERAMIC, a.add(times(l, core)), a.add(times(h, core)), bh, bl);
					mesh.quad(GLAZE, bl, bh, ch, cl);
					mesh.quad(CERAMIC, cl, ch, d.add(times(h, core)), d.add(times(l, core)));
				}
			}
		}

		private void feeder(double pole, double offset, boolean central) {
			final int side = pole > offset ? -1 : 1;
			final double y = FEEDER;
			final double top = y + 0.386;
			if (!central || side < 0) sleeve(pole, top, support.kind.isGantry() ? 0.34 : 0.265);
			rod(BRACKET, pole + side * 0.112, top, 0, offset + side * 0.083, top, 0, 0.067);
			rod(WEB, pole + side * 0.121, top - 0.262, 0, offset - side * 0.188, top, 0, 0.044);
			insulator(offset, y + 0.19);
			box(STEEL, offset, y, 0, 0.101, 0.075, 0.136);
		}

		/** Warren truss, end haunches, service deck, handrails and suspended
		 * central headspan. The overhead stays at the same rail datum on
		 * the original and shorter portals. */
		private void portal(double y, long topMounts, long bottomMounts) {
			final double width = support.width();
			final double x = width / 2;
			final int bays = Math.max(12, 2 * (int) Math.round(width / 2));
			final double step = width / bays;
			for (int side : new int[]{-1, 1}) {
				final double z = side * 0.307;
				rod(ZINC, -0.225, y + 0.081, z, width + 0.225, y + 0.081, z, 0.144);
				rod(ZINC, -0.225, y + 0.884, z, width + 0.225, y + 0.884, z, 0.138);
				for (int i = 0; i < bays; i++) {
					final boolean up = i % 2 == 0;
					rod(WEB, i * step, y + (up ? 0.12 : 0.85), z, (i + 1) * step, y + (up ? 0.85 : 0.12), z, 0.081);
					if (i % 2 == 0) box(BRACKET, i * step, y + 0.153, z, 0.164, 0.156, 0.099);
				}
			}
			// Recess both outer faces a few millimetres behind the mounting
			// plates to avoid a coplanar flash at the socket.
			box(STEEL, x, y + 0.968, 0, width + 0.484, 0.052, 0.83);
			mountsAndHandrails(y, width, topMounts, bottomMounts);
			for (int i = 0; i <= bays; i += 2) {
				box(WEB, i * step, y + 0.085, 0, 0.116, 0.118, 0.673);
			}
			for (int end : new int[]{0, 1}) {
				final double at = end * width;
				final int side = end == 0 ? 1 : -1;
				rod(WEB, at, y - 1.275, 0, at + side * 1.259, y + 0.093, 0, 0.157);
				sleeve(at, y - 1.258, 0.34);
				box(BRACKET, at, y + 0.48, 0, 0.42, 0.86, 0.449);
			}
		}

		private void suspension(double y, double column) {
			column(column, CONTACT + 0.053, y + 0.92, 0.265);
			box(BRACKET, column, y - 0.051, 0, 0.476, 0.113, 0.74);
			for (int sign : new int[]{-1, 1}) {
				rod(WEB, column, y - 0.877, 0, column + sign * 0.904, y + 0.062, 0, 0.076);
			}
		}

		private void mountsAndHandrails(double y, double width, long mounted, long suspended) {
			double start = 0;
			if ((mounted | suspended) != 0) {
				// Keep the lower lamp, including an offset or double-sided head,
				// clear of both rails. Merge adjacent gaps on the same beam.
				for (Position cell : support.beamCells()) {
					if ((suspended & 1) != 0) mountingPlate(cell, false);
					if ((mounted & 1) != 0) {
						mountingPlate(cell, true);
						final double at = (cell.getX() + 0.5 - support.foot.x) * support.dx + (cell.getZ() + 0.5 - support.foot.z) * support.dz;
						railingRun(y, start, at - 0.84);
						start = Math.max(start, at + 0.84);
					}
					mounted >>>= 1;
					suspended >>>= 1;
					if ((mounted | suspended) == 0) break;
				}
			}
			railingRun(y, start, width);
		}

		// Keep plates on the gantry mesh so a separately loaded socket cannot
		// leave them floating. The signal stem follows the grid even on a diagonal.
		private void mountingPlate(Position cell, boolean top) {
			final double x = cell.getX() + 0.5 - origin.x, z = cell.getZ() + 0.5 - origin.z;
			final double y = cell.getY() - origin.y + (top ? 1 : 0);
			final double inward = (top ? -1 : 1) / 16.0;
			plateLayer(x, y + 0.625 * inward, z, 9 / 16.0, 1.25 / 16);
			plateLayer(x, y + 1.625 * inward, z, 5 / 16.0, 0.75 / 16);
		}

		private void plateLayer(double x, double y, double z, double width, double height) {
			bar(BRACKET, new Vector(x, y, z - width / 2), new Vector(x, y, z + width / 2), width, height);
		}

		private void railingRun(double y, double start, double end) {
			final double length = end - start;
			if (length < 0.35) return;
			final int bays = Math.max(1, (int) Math.ceil(length / 2.25));
			for (int side : new int[]{-1, 1}) {
				for (int i = 0; i <= bays; i++) {
					final double at = start + i * length / bays;
					rod(RAILING, at, y + 0.944, side * 0.37, at, y + 1.884, side * 0.37, 0.04);
				}
				for (double h : new double[]{1.425, 1.875}) {
					rod(RAILING, start - 0.033, y + h, side * 0.37, end + 0.033, y + h, side * 0.37, 0.038);
				}
			}
		}

		private void thin(int material, Vector a, Vector b, double size) {
			if (a.distanceTo(b) < 1E-6) return;
			mesh.members.add(new Member(mesh.count, a, b, size));
			bar(material, a, b, size, size);
		}

		private void span(OverheadSupport other, int first, int second, OverheadWire wire, int hanging, int otherHanging, Vector start, Vector end, int low, int high) {
			final int last = wire.size() + 1;
			final Vector[] path = new Vector[last + 1];
			final double[] distance = new double[path.length];
			path[0] = sub(start, origin);
			for (int i = 1; i <= last; i++) {
				final Vector a = path[i - 1];
				final Vector b = path[i] = sub(i == last ? end : wire.knot(i - 1), origin);
				final double step = a.distanceTo(b);
				distance[i] = distance[i - 1] + step;
			}
			final double length = distance[last];
			if (length < 0.05) return;
			final Vector[][] contacts = wire.spread == 0 ? new Vector[][]{path} :
					new Vector[][]{offset(path, distance, wire.spread), offset(path, distance, -wire.spread)};
			for (Vector[] contact : contacts) {
				for (int i = 1; i <= last; i++) {
					final Vector a = contact[i - 1], b = contact[i];
					if (a.distanceTo(b) < 1E-6) continue;
					// Register the underside so a distant wire never grows into a train.
					mesh.members.add(new Member(mesh.count, a, b, WIRE_HEIGHT));
					bar(CONTACT_WIRE, a.add(0, WIRE_HEIGHT / 2, 0), b.add(0, WIRE_HEIGHT / 2, 0), 0.034, WIRE_HEIGHT);
				}
			}
			final int bays = Math.max(1, (int) Math.round(length / 4));
			final double sag = Math.min(0.51, 0.335 * Math.pow(length / OverheadLayout.SPAN, 2));
			final boolean outerRun = !wire.branch && (first == low || first == high);
			final boolean reversed = support.dx * other.dx + support.dz * other.dz < 0;
			final Vector fa = sub(support.feeder(low == high ? first : first == low ? 0 : support.kind.lanes - 1), origin);
			final Vector fb = sub(other.feeder(low == high ? second : (first == low) != reversed ? 0 : other.kind.lanes - 1), origin);
			final Vector left = swing(support, first, hanging);
			final Vector right = swing(other, second, otherHanging);
			final double transition = Math.min(4, length / 2);
			Vector upper = path[0].add(0, MESSENGER - CONTACT, 0).add(left);
			Vector outer = fa;
			int segment = 1;
			for (int i = 1; i <= 2 * bays; i++) {
				final double t = i / (2D * bays);
				final double at = length * t;
				// Measure dropper spacing along the curve, not the chord across it.
				while (segment < last && distance[segment] < at) segment++;
				final double step = distance[segment] - distance[segment - 1];
				final double fraction = step < 1E-6 ? 1 : (at - distance[segment - 1]) / step;
				final Vector lower = interpolate(path, segment, fraction);
				final double drop = 4 * sag * t * (1 - t);
				final Vector nextUpper = lower.add(0, MESSENGER - CONTACT - drop, 0)
						.add(times(left, Math.max(0, 1 - at / transition))).add(times(right, Math.max(0, 1 - (length - at) / transition)));
				thin(WIRE, upper, nextUpper, 0.033);
				if (outerRun) {
					final Vector nextOuter = fa.add(times(sub(fb, fa), t)).add(0, -drop * 0.72, 0);
					thin(CABLE, outer, nextOuter, 0.024);
					outer = nextOuter;
				}
				upper = nextUpper;
				if (i % 2 == 0 && i < 2 * bays) {
					for (Vector[] contact : contacts) {
						final Vector point = interpolate(contact, segment, fraction);
						thin(COPPER, point.add(0, WIRE_HEIGHT, 0), upper, 0.015);
						bar(CLAMP, point.add(0, 0.024, 0), point.add(0, 0.074, 0), 0.058, 0.055);
					}
					bar(CLAMP, upper.add(0, -0.040, 0), upper.add(0, 0.022, 0), 0.053, 0.056);
				}
			}
		}

		private static Vector interpolate(Vector[] path, int segment, double fraction) {
			final Vector a = path[segment - 1];
			return a.add(times(sub(path[segment], a), fraction));
		}

		private static Vector[] offset(Vector[] path, double[] distance, double spread) {
			final Vector[] points = path.clone();
			final int last = path.length - 1;
			for (int i = 1; i < last; i++) {
				final double taper = Math.min(1, Math.min(distance[i], distance[last] - distance[i]) / 2.5);
				final Vector t = sub(path[i + 1], path[i - 1]);
				final double scale = spread * taper / Math.max(1E-6, Math.hypot(t.x, t.z));
				points[i] = path[i].add(-t.z * scale, 0, t.x * scale);
			}
			return points;
		}

		private static Vector swing(OverheadSupport support, int lane, int hanging) {
			final double offset = support.messengerOffset(lane, hanging);
			return new Vector(support.dx * offset, 0, support.dz * offset);
		}
	}
}
