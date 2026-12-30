package org.mtr.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockStructure;
import org.mtr.mod.block.BridgeSignalBases;
import org.mtr.mod.structure.StructureMesh;
import org.mtr.mod.structure.StructureModel;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.StructureSettings;

import java.util.Map;
import java.util.WeakHashMap;

public final class RenderStructure extends BlockEntityRenderer<BlockStructure.BlockEntity> {
	private static final Identifier ATLAS = new Identifier(Init.MOD_ID, "textures/block/vr_infrastructure.png");
	private static final Direction[] NORMALS = {Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN, Direction.SOUTH, Direction.NORTH};
	private final Map<StructureSpan, CachedSpan> cached = new WeakHashMap<>();

	private static final class CachedSpan {
		final StructureMesh[] levels = new StructureMesh[3];
		final BridgeSignalBases signals;

		CachedSpan(StructureSpan span) {
			signals = span.settings.tunnel() ? null : new BridgeSignalBases(span);
		}
	}

	public RenderStructure(Argument dispatcher) {
		super(dispatcher);
	}

	@Override
	public int getRenderDistance2() {
		return BlockStructure.RENDER_DISTANCE;
	}

	@Override
	public boolean rendersOutsideBoundingBox2(BlockStructure.BlockEntity entity) {
		return true;
	}

	@Override
	public void render(BlockStructure.BlockEntity entity, float delta, GraphicsHolder graphics, int light, int overlay) {
		final StructureSpan span = entity.span();
		if (span == null) return;
		final Camera view = MinecraftClient.getInstance().getGameRendererMapped().getCamera();
		final Vector3d camera = view.getPos();
		final Vector centre = span.frames[span.frames.length / 2].centre;
		final double x = camera.getXMapped() - centre.x, z = camera.getZMapped() - centre.z;
		final double y = Math.max(0, camera.getYMapped() - centre.y - 10) + Math.min(0, camera.getYMapped() - centre.y + 4);
		final double d = x*x + y*y + z*z;
		final int level = d < 48*48 ? 2 : d < 104*104 ? 1 : 0;
		final CachedSpan entry = cached.computeIfAbsent(span, CachedSpan::new);
		final StructureMesh[] meshes = entry.levels;
		if (meshes[level] == null) meshes[level] = StructureModel.build(span, level, entity.bankCells());
		// These spans render outside their anchor block. Avoid sending the
		// entire line behind the driver to the vertex buffers every frame.
		final double diagonal = Math.hypot(1 / RenderSystem.getProjectionMatrix().m00(), 1 / RenderSystem.getProjectionMatrix().m11());
		if (!meshes[level].visible(camera.getXMapped(), camera.getYMapped(), camera.getZMapped(),
				Math.toRadians(view.getYaw()), Math.toRadians(view.getPitch()), diagonal * 1.1 + 0.1)) return;
		// The deck anchor is below track level. Use a low ambient floor in
		// the bore, independently of the actual pools of light on the track.
		final int minimum = span.settings.kind == StructureSettings.Kind.METRO ? 192 : 144;
		final int ambient = span.settings.tunnel() ? (light & 0xFFFF0000) | Math.max(minimum, light & 0xFFFF) : light;
		final BlockPos pos = entity.getPos2();
		queue(meshes[level], pos, ambient);
		if (entry.signals != null) {
			final StructureMesh bases = entry.signals.get(entity, span);
			if (bases != null) queue(bases, pos, ambient);
		}
	}

	static void queue(StructureMesh mesh, BlockPos pos, int light) {
		final StoredMatrixTransformations matrices = new StoredMatrixTransformations(pos.getX(), pos.getY(), pos.getZ());
		pass(mesh, matrices, false, light);
		if (mesh.hasLights()) pass(mesh, matrices, true, GraphicsHolder.getDefaultLight());
	}

	private static void pass(StructureMesh mesh, StoredMatrixTransformations matrices, boolean lights, int light) {
		MainRenderer.scheduleRender(ATLAS, false, lights ? QueuedRenderLayer.LIGHT : QueuedRenderLayer.EXTERIOR, (g, offset) -> {
			matrices.transform(g, offset);
			mesh.draw(lights, (v, i, tile, face, colour) -> {
				final float u = (tile & 7) * 0.125F, t = (tile >> 3) * 0.125F;
				g.drawTextureInWorld(v[i], v[i+1], v[i+2], v[i+3], v[i+4], v[i+5], v[i+6], v[i+7], v[i+8],
						v[i+9], v[i+10], v[i+11], u+0.002F, t+0.002F, u+0.123F, t+0.123F, NORMALS[face], colour, light);
			});
			g.pop();
		});
	}
}
