package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalProfiles;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class PacketSignalJunction extends PacketHandler {

	private static final int READ = 0, SET = 1, COPY = 2;
	private final String dimension;
	private final BlockPos junction;
	private final long requestId;
	private final int operation, expectedColor, newColor;
	@Nullable
	private final Position exit;

	private PacketSignalJunction(String dimension, BlockPos junction, long requestId, int operation, @Nullable Position exit, int expectedColor, int newColor) {
		this.dimension = dimension;
		this.junction = junction;
		this.requestId = requestId;
		this.operation = operation;
		this.exit = exit;
		this.expectedColor = expectedColor;
		this.newColor = newColor;
	}

	public static PacketSignalJunction read(String dimension, BlockPos junction, long requestId) {
		return new PacketSignalJunction(dimension, junction, requestId, READ, null, -1, -1);
	}

	public static PacketSignalJunction copy(String dimension, BlockPos junction, long requestId) {
		return new PacketSignalJunction(dimension, junction, requestId, COPY, null, -1, -1);
	}

	public static PacketSignalJunction set(String dimension, BlockPos junction, long requestId, Position exit, int expectedColor, int newColor) {
		return new PacketSignalJunction(dimension, junction, requestId, SET, exit, expectedColor, newColor);
	}

	public PacketSignalJunction(PacketBufferReceiver buffer) {
		dimension = buffer.readString();
		junction = BlockPos.fromLong(buffer.readLong());
		requestId = buffer.readLong();
		operation = buffer.readInt();
		exit = operation == SET ? Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong())) : null;
		expectedColor = operation == SET ? buffer.readInt() : -1;
		newColor = operation == SET ? buffer.readInt() : -1;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeString(dimension);
		buffer.writeLong(junction.asLong());
		buffer.writeLong(requestId);
		buffer.writeInt(operation);
		if (operation == SET && exit != null) {
			buffer.writeLong(Init.positionToBlockPos(exit).asLong());
			buffer.writeInt(expectedColor);
			buffer.writeInt(newColor);
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (operation < READ || operation > COPY || !dimension.equals(Init.getWorldId(world)) ||
				!SignalProfiles.isRouteColor(expectedColor) || !SignalProfiles.isRouteColor(newColor)) return;
		final ItemStack brush = editingBrush(player, world);
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (brush == null || network == null) {
			reply(player, Collections.emptyMap(), false);
			return;
		}
		network.run(() -> {
			final List<Position> liveExits = network.getOutgoingTrainExits(Init.blockPosToPosition(junction));
			server.execute(() -> {
				final ItemStack current = editingBrush(player, world);
				if (current == null || current.data != brush.data) {
					reply(player, Collections.emptyMap(), false);
					return;
				}
				final SignalJunctions state = SignalJunctions.get(player.getServerWorld());
				final Map<Position, Integer> labels = state.getExits(junction);
				final Map<Position, Integer> exits = new HashMap<>();
				for (Position end : liveExits) exits.put(end, labels.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE));
				// Only apply the edit to a live outgoing edge with the label the player actually saw.
				if (operation == SET && exit != null && exits.containsKey(exit) && exits.get(exit) == expectedColor) {
					state.setExit(junction, exit, newColor);
					exits.put(exit, newColor);
				}
				final boolean copy = operation == COPY && exits.values().stream().anyMatch(color -> color != SignalProfiles.DEFAULT_ROUTE);
				if (copy) SignalJunctions.remember(current, world, junction);
				reply(player, exits, copy);
			});
		});
	}

	@Nullable
	private ItemStack editingBrush(ServerPlayerEntity player, World world) {
		if (player.getEntityWorld().data != world.data || !world.isRegionLoaded(junction, junction) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(junction.data)) > 12) return null;
		final PlayerEntity editor = new PlayerEntity(player.data);
		final Block block = world.getBlockState(junction).getBlock();
		return block.data instanceof BlockNode && ((BlockNode) block.data).transportMode == TransportMode.TRAIN && world.canPlayerModifyAt(editor, junction) ?
				SignalJunctions.heldBrush(editor) : null;
	}

	private void reply(ServerPlayerEntity player, Map<Position, Integer> exits, boolean copied) {
		Init.REGISTRY.sendPacketToClient(player, new PacketSignalJunctionResponse(requestId, exits, copied));
	}
}
