package org.mtr.mod.render;

import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.World;
import org.mtr.mod.block.BlockVictorianSignal;
import org.mtr.mod.block.SignalMount;
import org.mtr.mod.structure.StructureMesh;
import org.mtr.mod.structure.StructureSpan.Frame;

import java.util.Map;
import java.util.WeakHashMap;

import static org.mtr.mod.structure.StructureMesh.Material.*;

/** Galvanised access steelwork carried by the truss face, or a short
 * twin-arm wall bracket. Coordinates are relative to the signal stem. */
final class RenderSignalMount {
	private static final Map<SignalMount, StructureMesh> CACHE = new WeakHashMap<>();
	private static final int[] SIDES = {-1, 1};

	static void draw(BlockVictorianSignal.BlockEntity signal, World world, int light) {
		final SignalMount mount = signal.mount(world);
		if (mount == null || mount.kind == SignalMount.Kind.POST) return;
		final BlockPos p = signal.getPos2();
		StructureMesh mesh = CACHE.get(mount);
		if (mesh == null) {
			mesh = new StructureMesh(new Vector(p.getX(), p.getY(), p.getZ()));
			if (mount.kind == SignalMount.Kind.GANTRY_FACE) gantry(mesh, mount);
			else wall(mesh, mount);
			CACHE.put(mount, mesh.finish());
		}
		RenderStructure.queue(mesh, p, light);
	}

	private static void gantry(StructureMesh mesh, SignalMount mount) {
		final Frame f = mount.frame;
		final double back = -mount.distance + 0.235;
		final double landing = mount.bottom - 0.124;
		final double high = Math.max(mount.top - 0.3, mount.beamY + 0.88);
		final double low = Math.min(landing, mount.beamY + 0.11);
		// Two plates bolt over both chords, with outriggers to a second
		// upright just behind the signal. Keep the front clear of the hoods.
		for (int sign : SIDES) {
			final double x = sign*0.227;
			mesh.box(PLATE, f, x, mount.beamY+0.482, back, 0.151, 0.895, 0.136);
			for (double y : new double[]{mount.beamY+0.145, mount.beamY+0.8}) {
				mesh.bar(ZINC, f.local(x, y, back), f.local(x, y, -0.105), 0.095, 0.089);
				mesh.box(CLAMP, f, x, y, back+0.089, 0.16, 0.143, 0.075);
			}
			mesh.bar(STEEL, f.local(x, mount.beamY+0.176, back), f.local(x, low+0.08, -0.166), 0.062, 0.084);
		}
		mesh.box(STEEL, f, 0, (high+low)/2, -0.157, 0.143, high-low, 0.145);
		for (double y : new double[]{mount.bottom+0.651, mount.top-0.436}) {
			mesh.box(ZINC, f, 0, y, -0.091, 0.332, 0.078, 0.23);
		}
		for (double y : new double[]{mount.beamY+0.145, mount.beamY+0.8, landing}) {
			mesh.box(ZINC, f, 0, y, -0.153, 0.566, 0.093, 0.111);
		}
		// Access grating, kick strips and a guard cage outside the lamp
		// envelope. The short ladder is alongside the heads, never across them.
		final double rear = Math.min(-0.41, back+0.083);
		final double front = 0.292;
		final double depth = front-rear;
		mesh.box(GRATE, f, 0, landing, (front+rear)/2, 1.307, 0.071, depth);
		mesh.box(ZINC, f, 0, landing+0.028, front, 1.334, 0.138, 0.051);
		final double hand = landing+0.89;
		for (int sign : SIDES) {
			final double x = sign*0.643;
			mesh.box(ZINC, f, x, landing+0.036, (front+rear)/2, 0.051, 0.14, depth);
			for (double z : new double[]{rear, front}) mesh.rod(ZINC, f.local(x, landing, z), f.local(x, hand, z), 0.04);
			for (double y : new double[]{landing+0.484, hand}) mesh.rod(ZINC, f.local(x, y, rear), f.local(x, y, front), 0.042);
			mesh.bar(STEEL, f.local(x, landing-0.021, rear), f.local(x, mount.beamY+0.85, back), 0.065, 0.062);
			mesh.bar(STEEL, f.local(x, landing-0.043, front), f.local(x, landing-0.043, rear), 0.079, 0.072);
		}
		final double ladder = Math.max(mount.beamY+1.55, hand);
		for (double z : new double[]{rear, rear+0.346}) mesh.rod(ZINC, f.local(0.66, landing, z), f.local(0.66, ladder, z), 0.042);
		for (double y = landing+0.241; y < ladder; y += 0.249) mesh.rod(ZINC, f.local(0.66, y, rear), f.local(0.66, y, rear+0.346), 0.029);
	}

	private static void wall(StructureMesh mesh, SignalMount mount) {
		final Frame f = mount.frame;
		final double x = mount.distance;
		final double low = mount.bottom+0.666, high = mount.top-0.441;
		mesh.box(STEEL, f, x-0.047, (high+low)/2, 0, 0.128, high-low+0.487, 0.362);
		for (double y : new double[]{low, high}) {
			mesh.box(PLATE, f, x-0.127, y, 0, 0.092, 0.335, 0.421);
			mesh.box(ZINC, f, x/2, y, 0, x, 0.111, 0.154);
			mesh.box(CLAMP, f, 0, y, 0, 0.302, 0.084, 0.279);
			for (int side : SIDES) mesh.box(BOLTS, f, x-0.191, y, side*0.154, 0.049, 0.06, 0.057);
		}
		mesh.rod(STEEL, f.point(x-0.094, low+0.046), f.point(0.149, high-0.061), 0.078);
	}
}
