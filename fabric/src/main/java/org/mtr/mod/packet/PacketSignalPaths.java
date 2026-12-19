package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.Objects;

/** Query the signal being edited, never an arbitrary remote node supplied by the client. */
public final class PacketSignalPaths extends PacketHandler {

	private final BlockPos pos;
	private final boolean back;
	private final long requestId, token;
	@Nullable private final BlockPos expectedNode;
	@Nullable private final BlockPos expectedJunction, expectedApproach;
	@Nullable private final Position exit;
	private final int expectedMask, expectedChoice, color;

	private PacketSignalPaths(BlockPos pos, boolean back, long requestId, SignalRouteSource source, @Nullable Position exit, int expectedMask, int color, long token, @Nullable BlockPos expectedNode) {
		this.token = token;
		this.expectedNode = expectedNode;
		this.pos = pos;
		this.back = back;
		this.requestId = requestId;
		expectedJunction = source.junction;
		expectedApproach = source.approach;
		expectedChoice = exit == null ? SignalProfiles.DEFAULT_ROUTE : source.choices.getOrDefault(exit, SignalProfiles.DEFAULT_ROUTE);
		this.exit = exit;
		this.expectedMask = expectedMask;
		this.color = color;
	}

	public static PacketSignalPaths read(BlockPos pos, boolean back, long requestId) {
		return new PacketSignalPaths(pos, back, requestId, SignalRouteSource.LOCAL, null, 0, SignalProfiles.DEFAULT_ROUTE, 0, null);
	}

	public static PacketSignalPaths choose(BlockPos pos, boolean back, long requestId, SignalRouteSource source, Position exit, int expectedMask, int color, long token, BlockPos node) {
		return new PacketSignalPaths(pos, back, requestId, source, exit, expectedMask, color, token, node);
	}

	public PacketSignalPaths(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		back = buffer.readBoolean();
		requestId = buffer.readLong();
		final boolean edit = buffer.readBoolean();
		token = edit ? buffer.readLong() : 0;
		expectedNode = edit ? BlockPos.fromLong(buffer.readLong()) : null;
		expectedJunction = edit && buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		expectedApproach = edit && buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		exit = edit ? Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong())) : null;
		expectedMask = edit ? buffer.readInt() : 0;
		expectedChoice = edit ? buffer.readInt() : SignalProfiles.DEFAULT_ROUTE;
		color = edit ? buffer.readInt() : SignalProfiles.DEFAULT_ROUTE;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(back);
		buffer.writeLong(requestId);
		buffer.writeBoolean(exit != null);
		if (exit != null) {
			buffer.writeLong(token);
			buffer.writeLong(expectedNode.asLong());
			buffer.writeBoolean(expectedJunction != null);
			if (expectedJunction != null) buffer.writeLong(expectedJunction.asLong());
			buffer.writeBoolean(expectedApproach != null);
			if (expectedApproach != null) buffer.writeLong(expectedApproach.asLong());
			buffer.writeLong(Init.positionToBlockPos(exit).asLong());
			buffer.writeInt(expectedMask);
			buffer.writeInt(expectedChoice);
			buffer.writeInt(color);
		}
	}

	boolean canApply(SignalRouteSource source, SignalPaths paths, IntAVLTreeSet filter) {
		if (exit == null || source.manual || paths.missing || !Objects.equals(source.junction, expectedJunction) ||
				!Objects.equals(source.approach, expectedApproach) || !Objects.equals(paths.colors.get(exit), expectedMask) ||
				source.choices.getOrDefault(exit, SignalProfiles.DEFAULT_ROUTE) != expectedChoice) return false;
		return color == SignalProfiles.DEFAULT_ROUTE || (SignalPaths.bit(color) & expectedMask) != 0 &&
				(source.junction != null || filter.isEmpty() || filter.contains(color));
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final ConfigurableSignalEntity signal = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (signal == null || network == null) {
			reply(player, SignalPaths.MISSING, signal == null ? SignalRouteSource.LOCAL : signal.getRouteSource(back), SignalPathNames.EMPTY);
			return;
		}
		final SignalRouteSource source = signal.getRouteSource(back);
		final float angle = BlockSignalBase.getAngle(world.getBlockState(pos)) + (back ? 270 : 90);
		final Position node = ConfigurableSignalEntity.node(world, pos, angle);
		final Position junction = source.junction == null ? null : Init.blockPosToPosition(source.junction);
		final BlockPos origin = junction != null ? source.junction : node == null ? null : Init.positionToBlockPos(node);
		final boolean editing = token == signal.getEditToken() && Objects.equals(expectedNode, origin);
		final Position approach = source.approach == null ? null : Init.blockPosToPosition(source.approach);
		final IntAVLTreeSet filter = new IntAVLTreeSet(signal.getSignalColors(back));
		final Map<Position, Integer> choices = source.manual ? SignalJunctions.get(player.getServerWorld()).getExits(source.junction) : source.choices;
		network.run(() -> {
			final SignalPaths paths = network.getSignalPaths(node, angle, filter, junction, approach, source.manual, choices);
			final SignalRouteSource updated = editing && canApply(source, paths, filter) ? source.withChoice(exit, color) : source;
			final SignalPaths result = updated == source ? paths : network.getSignalPaths(node, angle, filter, junction, approach, false, updated.choices);
			server.execute(() -> {
				if (PacketLinkSignalJunction.editingSignal(player, world, pos, back) != signal) return;
				// A relink, local filter edit or another builder's edit supersedes an in-flight choice.
				if (signal.getRouteSource(back) != source || !filter.equals(signal.getSignalColors(back)) ||
						source.manual && choices != SignalJunctions.get(player.getServerWorld()).getExits(source.junction) ||
						junction == null && !Objects.equals(node, ConfigurableSignalEntity.node(world, pos, angle))) {
					read(pos, back, requestId).runServer(server, player);
					return;
				}
				if (updated != source) {
					signal.beginRouteJunctionEdit(back);
					signal.setRouteSource(back, updated);
				}
				final ItemStack brush = SignalJunctions.heldBrush(new PlayerEntity(player.data));
				final BlockPos remembered = brush == null ? null : SignalJunctions.remembered(brush, world);
				reply(player, result, updated, SignalPathNames.snapshot(SignalJunctions.get(player.getServerWorld()), origin, result.colors.keySet(), remembered));
			});
		});
	}

	private void reply(ServerPlayerEntity player, SignalPaths paths, SignalRouteSource source, SignalPathNames names) {
		Init.REGISTRY.sendPacketToClient(player, new PacketSignalPathsResponse(requestId, paths, source, names));
	}
}
