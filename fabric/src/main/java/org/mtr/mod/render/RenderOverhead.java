package org.mtr.mod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.FrustumIntersection;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockOverhead;
import org.mtr.mod.block.BlockOverheadSection;
import org.mtr.mod.overhead.OverheadMesh;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.overhead.OverheadWire;
import org.mtr.mod.overhead.OverheadContact;

import java.util.Map;
import java.util.WeakHashMap;

/** One draw queue per texture. Geometry is cached for the life of the
 * surveyed support, rather than rebuilding poles and hangers per frame. */
public final class RenderOverhead extends BlockEntityRenderer<BlockOverhead.BlockEntity> {

	private static final Identifier ATLAS = new Identifier(Init.MOD_ID, "textures/block/vr_overhead.png");
	private final OverheadSupport.Kind kind;
	private final Map<OverheadSupport, Hardware> hardware = new WeakHashMap<>();
	private final Map<OverheadSupport, Map<OverheadSupport, Span>> spans = new WeakHashMap<>();

	/** Beam block states are synchronised by Minecraft. Only remake the
	 * plates and handrail openings when the attachment pattern changes.
	 * Values in this weak cache must not retain their support or world. */
	private static final class Hardware {
		final BlockPos[] beam;
		private long lastCheck = Long.MIN_VALUE;
		private long mounted, suspended;
		private int hanging;
		private Map<Integer, OverheadContact> arms;
		private OverheadMesh near, far;

		Hardware(OverheadSupport support) {
			beam = support.beamCells().stream().map(Init::positionToBlockPos).toArray(BlockPos[]::new);
		}

		int update(OverheadSupport support, World world, Map<Integer, OverheadContact> currentArms) {
			if (arms != currentArms) {
				arms = currentArms;
				near = far = null;
			}
			if (beam.length > 0 && lastCheck != world.getTime()) {
				lastCheck = world.getTime();
				long current = 0, bottom = 0;
				for (int i = 0; i < beam.length; i++) {
					final BlockState state = world.getBlockState(beam[i]);
					if (BlockOverheadSection.hasTopMount(state)) current |= 1L << i;
					if (BlockOverheadSection.hasBottomMount(state)) bottom |= 1L << i;
				}
				if (mounted != current || suspended != bottom) {
					mounted = current;
					suspended = bottom;
					hanging = support.hangingLanes(bottom);
					near = far = null;
				}
			}
			return hanging;
		}

		OverheadMesh mesh(OverheadSupport support, boolean detail) {
			if (detail) {
				if (near == null) near = OverheadMesh.structure(support, true, mounted, suspended, hanging, arms);
				return near;
			}
			if (far == null) far = OverheadMesh.structure(support, false, mounted, suspended, hanging, arms);
			return far;
		}
	}

	private static final class Span {
		final long lanes;
		final int hanging, otherHanging;
		final Map<Long, OverheadWire> wires;
		final Map<Integer, OverheadContact> arms, otherArms;
		final OverheadMesh mesh;

		Span(OverheadSupport a, OverheadSupport b, long lanes, Map<Long, OverheadWire> wires, int hanging, int otherHanging,
				Map<Integer, OverheadContact> arms, Map<Integer, OverheadContact> otherArms) {
			this.lanes = lanes;
			this.wires = wires;
			this.hanging = hanging;
			this.otherHanging = otherHanging;
			this.arms = arms;
			this.otherArms = otherArms;
			mesh = OverheadMesh.span(a, b, lanes, wires, hanging, otherHanging, arms, otherArms);
		}
	}

	public RenderOverhead(Argument dispatcher, OverheadSupport.Kind kind) {
		super(dispatcher);
		this.kind = kind;
	}

	@Override
	public int getRenderDistance2() {
		return kind.renderDistance(InitClient.getRenderDistanceInBlocks());
	}

	@Override
	public boolean rendersOutsideBoundingBox2(BlockOverhead.BlockEntity entity) {
		return true;
	}

	@Override
	public void render(BlockOverhead.BlockEntity entity, float delta, GraphicsHolder graphics, int light, int overlay) {
		final World world = entity.getWorld2();
		if (world == null) return;
		final BlockPos pos = entity.getPos2();
		final OverheadSupport support = entity.support();
		final MinecraftClient client = MinecraftClient.getInstance();
		final Vector3d camera = client.getGameRendererMapped().getCamera().getPos();
		final double x = camera.getXMapped() - support.foot.x;
		final double y = camera.getYMapped() - support.foot.y - OverheadSupport.CONTACT;
		final double z = camera.getZMapped() - support.foot.z;
		final boolean detail = x * x + y * y + z * z < 64 * 64;
		// The live projection follows FOV changes, zoom and framebuffer scale.
		final double height = client.getWindow().getFramebufferHeight() * Math.abs(RenderSystem.getProjectionMatrix().m11());
		final double pixel = height > 1 ? 2.1 / height : 0;
		final double cx = camera.getXMapped() - pos.getX();
		final double cy = camera.getYMapped() - pos.getY();
		final double cz = camera.getZMapped() - pos.getZ();
		final Hardware source = hardware.computeIfAbsent(support, Hardware::new);
		final int hanging = source.update(support, world, entity.contacts());
		queue(source.mesh(support, detail), pos, light, pixel, cx, cy, cz);
		for (long link : entity.links()) {
			// Both ends persist the joint. Exactly one emits the mesh, and a
			// one-sided record can never leave a wire floating in mid-air.
			if (link <= pos.asLong()) continue;
			final BlockPos target = BlockPos.fromLong(link);
			if (!world.isRegionLoaded(target, target)) continue;
			final BlockOverhead.BlockEntity other = BlockOverhead.get(world, target);
			if (other == null) continue;
			final long lanes = entity.lanes(link) & OverheadSupport.reverseLanes(other.lanes(pos.asLong()));
			if (lanes == 0) continue;
			final Map<OverheadSupport, Span> spanCache = spans.computeIfAbsent(support, unused -> new WeakHashMap<>());
			Span span = spanCache.get(other.support());
			final Map<Long, OverheadWire> wires = entity.wires(link);
			final int otherHanging = hardware.computeIfAbsent(other.support(), Hardware::new).update(other.support(), world, other.contacts());
			if (span == null || span.lanes != lanes || span.wires != wires || span.hanging != hanging || span.otherHanging != otherHanging ||
					span.arms != entity.contacts() || span.otherArms != other.contacts()) {
				span = new Span(support, other.support(), lanes, wires, hanging, otherHanging, entity.contacts(), other.contacts());
				spanCache.put(other.support(), span);
			}
			queue(span.mesh, pos, light, pixel, cx, cy, cz);
		}
	}

	private static void queue(OverheadMesh mesh, BlockPos pos, int light, double pixel, double x, double y, double z) {
		if (mesh.hasSolid()) {
			MainRenderer.scheduleRender(ATLAS, false, QueuedRenderLayer.EXTERIOR, (g, offset) -> {
				if (!begin(mesh, pos, g, offset)) return;
				mesh.drawSolid(sink(g, light));
				g.pop();
			});
		}
		if (mesh.hasThin()) {
			MainRenderer.scheduleRender(ATLAS, false, QueuedRenderLayer.EXTERIOR_TRANSLUCENT, (g, offset) -> {
				if (!begin(mesh, pos, g, offset)) return;
				mesh.drawThin(sink(g, light), x, y, z, pixel);
				g.pop();
			});
		}
	}

	private static boolean begin(OverheadMesh mesh, BlockPos pos, GraphicsHolder graphics, Vector3d offset) {
		final double x = pos.getX() - offset.getXMapped(), y = pos.getY() - offset.getYMapped(), z = pos.getZ() - offset.getZMapped();
		final FrustumIntersection frustum = MainRenderer.drawFrustum();
		if (frustum != null && !mesh.visible(frustum, (float) x, (float) y, (float) z)) return false;
		graphics.push();
		graphics.translate(x, y, z);
		return true;
	}

	private static OverheadMesh.Sink sink(GraphicsHolder g, int light) {
		if (MainRenderer.drawFrustum() != null && (Object) g instanceof WorldBuffer) {
			final OverheadMesh.Sink direct = ((WorldBuffer) (Object) g).mtr$overheadSink(light);
			if (direct != null) return direct;
		}
		return (v, i, u1, v1, u2, v2, face, color) ->
				g.drawTextureInWorld(v[i], v[i + 1], v[i + 2], v[i + 3], v[i + 4], v[i + 5], v[i + 6], v[i + 7], v[i + 8],
						v[i + 9], v[i + 10], v[i + 11], u1, v1, u2, v2, normal(face), color, light);
	}

	private static Direction normal(int face) {
		switch (face) {
			case 0: return Direction.EAST;
			case 1: return Direction.WEST;
			case 2: return Direction.UP;
			case 3: return Direction.DOWN;
			case 4: return Direction.SOUTH;
			default: return Direction.NORTH;
		}
	}
}
