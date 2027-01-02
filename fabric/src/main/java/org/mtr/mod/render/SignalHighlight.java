package org.mtr.mod.render;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalNodeConnection;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import javax.annotation.Nullable;
import java.util.*;

/** A short, local inspection of directed rails. Never request rail data or a chunk for this overlay. */
public final class SignalHighlight {

	private static final int DURATION = 300, CYAN = 0xFF37DCFF, HIGHLIGHT = 0xFFFFE756;
	@Nullable private static SignalHighlight active;
	private final Object world;
	private final BlockPos target;
	private final BlockPos origin;
	private final boolean back;
	private final long token;
	private final int filter;
	@Nullable private final SignalRouteSource source;
	private final List<Leg> legs;
	private int ticks;

	private SignalHighlight(Object world, BlockPos target, boolean back, long token, @Nullable SignalRouteSource source, int filter, Position origin, List<Leg> legs) {
		this.world = world;
		this.target = target;
		this.origin = Init.positionToBlockPos(origin);
		this.back = back;
		this.token = token;
		this.filter = filter;
		this.source = source;
		this.legs = legs;
	}

	static final class Leg {
		final Position from, to;
		final int color, protection, mask;
		final boolean reversed;

		Leg(Position from, Position to, Rail rail, int color, int protection) {
			this.from = from;
			this.to = to;
			this.color = color;
			this.protection = protection;
			mask = SignalPaths.mask(rail.getSignalColors());
			// RailMath may store the geometry in the opposite order to the node pair.
			final Vector start = rail.railMath.getPosition(0, false);
			reversed = distance(start, from) > distance(start, to);
		}

		private static double distance(Vector start, Position node) {
			return Math.hypot(start.x - node.getX() - 0.5, start.z - node.getZ() - 0.5);
		}
	}

	@Nullable
	private static Rail outgoing(Map<Position, ? extends Map<Position, Rail>> graph, Position from, Position to) {
		final Map<Position, Rail> edges = graph.get(from);
		final Rail rail = edges == null ? null : edges.get(to);
		return rail != null && rail.getTransportMode() == TransportMode.TRAIN && rail.getSpeedLimitMetersPerMillisecond(from) > 0 ? rail : null;
	}

	static List<Leg> plan(Map<Position, ? extends Map<Position, Rail>> graph, Position node, @Nullable Position approach,
						  List<Position> selected, int route, SignalPaths paths, @Nullable SignalRouteSource source, int filter) {
		final boolean atNode = source == null;
		final List<Leg> result = new ArrayList<>();
		final Rail incoming = approach == null ? null : outgoing(graph, approach, node);
		if (!atNode && approach != null && incoming == null) return result;
		final Map<Position, Integer> masks = new HashMap<>();
		for (Map.Entry<Position, Integer> entry : paths.colors.entrySet()) {
			final Rail rail = outgoing(graph, node, entry.getKey());
			if (rail != null && SignalPaths.mask(rail.getSignalColors()) == entry.getValue() &&
					(incoming == null || rail.getStartAngle(node) == incoming.getStartAngle(node).getOpposite())) masks.put(entry.getKey(), entry.getValue());
		}
		// A node editor also lists the return track. Never draw a U-turn from the selected approach.
		final boolean aligned = selected.stream().anyMatch(masks::containsKey);
		if (aligned && incoming != null) result.add(new Leg(approach, node, incoming, CYAN, 0));
		if (!aligned && atNode) masks.putAll(paths.colors);
		final int shared = atNode ? SignalPaths.shared(masks, SignalPaths.ALL) :
				source.manual ? SignalPaths.shared(paths.colors, SignalPaths.ALL) : paths.shared;
		boolean found = false;
		for (Map.Entry<Position, Integer> entry : masks.entrySet()) {
			final Position end = entry.getKey();
			final Rail rail = outgoing(graph, node, end);
			if (rail == null || SignalPaths.mask(rail.getSignalColors()) != entry.getValue()) continue;
			final boolean chosen = selected.contains(end);
			final int protection = entry.getValue() & shared;
			if (!chosen && protection == 0) continue;
			final int dye = atNode ? SignalPaths.singleColor(entry.getValue() & ~shared) : route;
			final int color = dye == SignalProfiles.DEFAULT_ROUTE ? HIGHLIGHT : 0xFF000000 | dye;
			result.add(new Leg(node, end, rail, chosen ? color : 0, protection));
			if (chosen && source != null && source.junction == null && route != SignalProfiles.DEFAULT_ROUTE &&
					paths.routes.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE) == SignalProfiles.DEFAULT_ROUTE) {
				final int remaining = SignalPaths.candidates(entry.getValue(), filter == 0 ? SignalPaths.ALL : filter, shared, SignalProfiles.DEFAULT_ROUTE);
				followSplit(graph, result, rail, end, remaining, route);
			}
			found |= chosen;
		}
		return found ? result : Collections.emptyList();
	}

	/** Follow only loaded, direction-compatible continuations of an unresolved local entry, up to the split. */
	private static void followSplit(Map<Position, ? extends Map<Position, Rail>> graph, List<Leg> result, Rail incoming, Position node, int choices, int route) {
		final Deque<Branch> queue = new ArrayDeque<>();
		queue.add(new Branch(incoming, node, choices));
		final Set<Rail> visited = new HashSet<>();
		visited.add(incoming);
		while (!queue.isEmpty() && result.size() < 256) {
			final Branch branch = queue.removeFirst();
			final Map<Position, Rail> adjacent = graph.get(branch.node);
			if (adjacent == null) continue;
			final Map<Position, Integer> masks = new HashMap<>();
			for (Position end : adjacent.keySet()) {
				final Rail next = outgoing(graph, branch.node, end);
				if (next != null && next.getStartAngle(branch.node) == branch.rail.getStartAngle(branch.node).getOpposite()) {
					masks.put(end, SignalPaths.mask(next.getSignalColors()));
				}
			}
			final int common = SignalPaths.shared(masks, branch.choices);
			for (Map.Entry<Position, Integer> exit : masks.entrySet()) {
				final Rail next = adjacent.get(exit.getKey());
				final int narrowed = SignalPaths.candidates(exit.getValue(), branch.choices, common, SignalProfiles.DEFAULT_ROUTE);
				final boolean selected = (narrowed & SignalPaths.bit(route)) != 0;
				final int protection = common & exit.getValue();
				if ((!selected && protection == 0) || !visited.add(next)) continue;
				result.add(new Leg(branch.node, exit.getKey(), next, selected ? 0xFF000000 | route : 0, protection));
				if (selected && Integer.bitCount(narrowed) > 1) queue.add(new Branch(next, exit.getKey(), narrowed));
				if (result.size() >= 256) break;
			}
		}
	}

	private static final class Branch {
		final Rail rail;
		final Position node;
		final int choices;

		Branch(Rail rail, Position node, int choices) {
			this.rail = rail;
			this.node = node;
			this.choices = choices;
		}
	}

	public static boolean start(BlockPos target, boolean back, long token, @Nullable SignalRouteSource source, int filter, Position node,
								@Nullable Position approach, List<Position> selected, int route, SignalPaths paths) {
		clear();
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		if (world == null || !loaded(world, node.getX(), node.getZ())) return false;
		final List<Leg> legs = plan(MinecraftClientData.getInstance().positionsToRail, node, approach, selected, route, paths, source, filter);
		if (legs.isEmpty()) return false;
		active = new SignalHighlight(world.data, target, back, token, source, filter, node, legs);
		client.openScreen(null);
		return true;
	}

	private static boolean loaded(ClientWorld world, double x, double z) {
		return world.getChunkManager().getWorldChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4, false) != null;
	}

	public static void clear() {
		active = null;
	}

	static boolean keep(Object original, @Nullable Object world, int age, boolean dismissed, boolean targetValid) {
		return original == world && age < DURATION && !dismissed && targetValid;
	}

	public static void tick() {
		if (active == null) return;
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		if (world == null || player == null || !keep(active.world, world.data, active.ticks,
				client.getCurrentScreenMapped() != null || player.isSneaking() || SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null,
				active.world == world.data && active.valid(world))) {
			clear();
			return;
		}
		if (active.ticks++ % 20 == 0) {
			final boolean shared = active.legs.stream().anyMatch(leg -> leg.protection != 0);
			player.sendMessage(new Text(TextHelper.translatable(shared ? "gui.mtr.signal_paths_active" : "gui.mtr.signal_paths_plain").data), true);
		}
	}

	private boolean valid(ClientWorld world) {
		if (!loaded(world, target.getX(), target.getZ())) return false;
		if (source == null) {
			if (!SignalNodeConnection.isNode(world.getBlockState(target).getBlock().data)) return false;
		} else {
			final BlockEntity entity = world.getBlockEntity(target);
			if (entity == null || !(entity.data instanceof ConfigurableSignalEntity)) return false;
			final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
			if (token != signal.getEditToken() || back && !signal.isDoubleSided || !source.equals(signal.getRouteSource(back)) ||
					filter != SignalPaths.mask(signal.getSignalColors(back))) return false;
			if (source.junction == null && !origin.equals(signal.getRenderNode(new World(world.data), back))) return false;
		}
		for (Leg leg : legs) {
			final Rail rail = outgoing(MinecraftClientData.getInstance().positionsToRail, leg.from, leg.to);
			if (rail == null || SignalPaths.mask(rail.getSignalColors()) != leg.mask) return false;
		}
		return true;
	}

	static void render(ClientWorld world, RailRenderGeometry.View view) {
		if (active == null || active.world != world.data) return;
		final MinecraftClientData data = MinecraftClientData.getInstance();
		for (Leg leg : active.legs) {
			final Rail rail = outgoing(data.positionsToRail, leg.from, leg.to);
			if (rail == null) continue;
			final MinecraftClientData.RailWrapper wrapper = data.railWrapperList.get(rail.getHexId());
			if (wrapper == null) continue;
			if (leg.color != 0) band(world, view, wrapper.geometry, -0.34F, 0.34F, leg.color, leg);
			int stripe = 0;
			for (int i = 0; i < SignalProfiles.DYE_COLORS.length; i++) {
				if ((leg.protection & 1 << i) == 0) continue;
				final float left = 0.48F + stripe++ * 0.13F;
				band(world, view, wrapper.geometry, left, left + 0.1F, 0xFF000000 | SignalProfiles.DYE_COLORS[i], null);
			}
		}
	}

	private static void band(ClientWorld world, RailRenderGeometry.View view, RailRenderGeometry geometry, float left, float right, int color, @Nullable Leg leg) {
		final List<RailRenderGeometry.Segment> samples = geometry.samples(0.75, left, right).visibleSegments(view);
		samples.removeIf(s -> !loaded(world, s.x1, s.z1) || !loaded(world, s.x3, s.z3));
		if (samples.isEmpty()) return;
		MainRenderer.scheduleRender(new Identifier(Init.MOD_ID, "textures/block/white.png"), false, QueuedRenderLayer.EXTERIOR,
				(graphics, offset) -> samples.forEach(s -> {
					final double y = s.y1 + 0.31, endY = s.y2 + 0.31;
					IDrawing.drawTexture(graphics, s.x1, y, s.z1, s.x2, y, s.z2, s.x3, endY, s.z3, s.x4, endY, s.z4, offset, 0, 0, 1, 1, Direction.UP, color, GraphicsHolder.getDefaultLight());
					IDrawing.drawTexture(graphics, s.x2, y, s.z2, s.x1, y, s.z1, s.x4, endY, s.z4, s.x3, endY, s.z3, offset, 0, 0, 1, 1, Direction.UP, color, GraphicsHolder.getDefaultLight());
				}));
		if (leg == null) return;
		final int contrast = ((color >> 16 & 255) * 3 + (color >> 8 & 255) * 6 + (color & 255)) > 1450 ? 0xFF141414 : 0xFFFFFFFF;
		MainRenderer.scheduleRender(QueuedRenderLayer.LINES, (graphics, offset) -> {
			for (int i = 0; i < samples.size(); i += 2) {
				final RailRenderGeometry.Segment s = samples.get(i);
				final float x = (float) ((leg.reversed ? s.x1 + s.x2 : s.x3 + s.x4) / 2 - offset.getXMapped());
				final float z = (float) ((leg.reversed ? s.z1 + s.z2 : s.z3 + s.z4) / 2 - offset.getZMapped());
				final float y = (float) ((leg.reversed ? s.y1 : s.y2) + 0.34 - offset.getYMapped());
				final float startY = (float) ((leg.reversed ? s.y2 : s.y1) + 0.34 - offset.getYMapped());
				graphics.drawLineInWorld((float) ((leg.reversed ? s.x3 : s.x1) - offset.getXMapped()), startY, (float) ((leg.reversed ? s.z3 : s.z1) - offset.getZMapped()), x, y, z, contrast);
				graphics.drawLineInWorld((float) ((leg.reversed ? s.x4 : s.x2) - offset.getXMapped()), startY, (float) ((leg.reversed ? s.z4 : s.z2) - offset.getZMapped()), x, y, z, contrast);
			}
		});
	}
}
