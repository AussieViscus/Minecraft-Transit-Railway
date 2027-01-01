package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalNodeConnection;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalProfiles;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class PacketSignalJunction extends PacketHandler {

	private static final int READ = 0, SET = 1, COPY = 2, RENAME_NODE = 3, RENAME_EXIT = 4, SELECT_NODE = 5;
	private static long nextRequestId;
	private final String dimension;
	private final String expectedName, newName;
	private final BlockPos junction;
	public final long requestId;
	private final int operation, expectedColor, newColor;
	// The other end of the selected rail: incoming for COPY, outgoing for SET.
	@Nullable
	private final Position endpoint;

	private PacketSignalJunction(String dimension, BlockPos junction, int operation, @Nullable Position endpoint, int expectedColor, int newColor) {
		this(dimension, junction, operation, endpoint, expectedColor, newColor, "", "");
	}

	private PacketSignalJunction(String dimension, BlockPos junction, int operation, @Nullable Position endpoint, int expectedColor, int newColor, String expectedName, String newName) {
		this.expectedName = expectedName;
		this.newName = newName;
		this.dimension = dimension;
		this.junction = junction;
		requestId = ++nextRequestId;
		this.operation = operation;
		this.endpoint = endpoint;
		this.expectedColor = expectedColor;
		this.newColor = newColor;
	}

	public static PacketSignalJunction read(String dimension, BlockPos junction) {
		return new PacketSignalJunction(dimension, junction, READ, null, -1, -1);
	}

	public static PacketSignalJunction copy(String dimension, BlockPos junction, Position approach) {
		return new PacketSignalJunction(dimension, junction, COPY, approach, -1, -1);
	}

	public static PacketSignalJunction selectNode(String dimension, BlockPos node) {
		return new PacketSignalJunction(dimension, node, SELECT_NODE, null, -1, -1);
	}

	public static PacketSignalJunction set(String dimension, BlockPos junction, Position exit, int expectedColor, int newColor) {
		return new PacketSignalJunction(dimension, junction, SET, exit, expectedColor, newColor);
	}

	public static PacketSignalJunction rename(String dimension, BlockPos junction, @Nullable Position exit, String expected, String value) {
		return new PacketSignalJunction(dimension, junction, exit == null ? RENAME_NODE : RENAME_EXIT, exit, -1, -1, expected, value);
	}

	public PacketSignalJunction(PacketBufferReceiver buffer) {
		dimension = buffer.readString();
		junction = BlockPos.fromLong(buffer.readLong());
		requestId = buffer.readLong();
		operation = buffer.readInt();
		endpoint = operation == SET || operation == COPY || operation == RENAME_EXIT ? Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong())) : null;
		expectedColor = operation == SET ? buffer.readInt() : -1;
		newColor = operation == SET ? buffer.readInt() : -1;
		expectedName = isRename() ? buffer.readString() : "";
		newName = isRename() ? buffer.readString() : "";
	}

	private boolean isRename() {
		return operation == RENAME_NODE || operation == RENAME_EXIT;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeString(dimension);
		buffer.writeLong(junction.asLong());
		buffer.writeLong(requestId);
		buffer.writeInt(operation);
		if (endpoint != null) buffer.writeLong(Init.positionToBlockPos(endpoint).asLong());
		if (operation == SET) {
			buffer.writeInt(expectedColor);
			buffer.writeInt(newColor);
		} else if (isRename()) {
			buffer.writeString(expectedName);
			buffer.writeString(newName);
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (operation < READ || operation > SELECT_NODE || !dimension.equals(Init.getWorldId(world)) ||
				!SignalProfiles.isRouteColor(expectedColor) || !SignalProfiles.isRouteColor(newColor)) return;
		final ItemStack brush = editingBrush(player, world, junction);
		if (operation == SELECT_NODE) {
			// A physical connection needs no incoming approach or junction exits.
			if (brush != null) SignalNodeConnection.select(brush.getOrCreateTag(), dimension, junction);
			reply(player, SignalPaths.MISSING, SignalPathNames.EMPTY, brush != null, brush == null);
			return;
		}
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (brush == null || network == null) {
			reply(player, SignalPaths.MISSING, SignalPathNames.EMPTY, false, true);
			return;
		}
		final Position node = Init.blockPosToPosition(junction);
		network.run(() -> {
			if (operation == COPY && endpoint != null) {
				final SignalPaths paths = network.getSignalPaths(null, 0, new IntAVLTreeSet(), node, endpoint, false, Collections.emptyMap());
				server.execute(() -> {
					final ItemStack current = editingBrush(player, world, junction);
					final boolean copy = current != null && current.data == brush.data && !paths.missing && !paths.colors.isEmpty();
					if (copy) SignalJunctions.remember(current, world, junction, Init.positionToBlockPos(endpoint));
					final SignalPathNames names = copy ? SignalPathNames.snapshot(SignalJunctions.get(player.getServerWorld()), junction, paths.colors.keySet(), null) : SignalPathNames.EMPTY;
					reply(player, SignalPaths.MISSING, names, copy, !copy);
				});
				return;
			}
			final SignalPaths live = network.getSignalPaths(null, 0, new IntAVLTreeSet(), node, null, false, Collections.emptyMap());
			server.execute(() -> {
				final ItemStack current = editingBrush(player, world, junction);
				if (current == null || current.data != brush.data) {
					reply(player, SignalPaths.MISSING, SignalPathNames.EMPTY, false, true);
					return;
				}
				final SignalJunctions state = SignalJunctions.get(player.getServerWorld());
				final Map<Position, Integer> labels = state.getExits(junction);
				final Map<Position, Integer> exits = new HashMap<>();
				for (Position end : live.colors.keySet()) exits.put(end, labels.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE));
				// Only apply the edit to a live outgoing edge with the label the player actually saw.
				boolean accepted = true;
				if (operation == SET) {
					accepted = endpoint != null && exits.containsKey(endpoint) && exits.get(endpoint) == expectedColor;
					if (accepted) {
						state.setExit(junction, endpoint, newColor);
						exits.put(endpoint, newColor);
					}
				} else if (isRename()) {
					accepted = state.rename(junction, endpoint, expectedName, newName, endpoint == null || exits.containsKey(endpoint));
				}
				reply(player, new SignalPaths(live.colors, exits, live.shared, 0, live.missing),
						SignalPathNames.snapshot(state, junction, null, null), false, !accepted);
			});
		});
	}

	@Nullable
	static ItemStack editingBrush(ServerPlayerEntity player, World world, BlockPos junction) {
		if (player.isSpectator() || player.getEntityWorld().data != world.data ||
				player.getBlockPos().getManhattanDistance(new Vector3i(junction.data)) > 12) return null;
		final PlayerEntity editor = new PlayerEntity(player.data);
		return SignalNodeConnection.available(world, junction) && world.canPlayerModifyAt(editor, junction) ?
				SignalJunctions.heldBrush(editor) : null;
	}

	private void reply(ServerPlayerEntity player, SignalPaths paths, SignalPathNames names, boolean copied, boolean rejected) {
		Init.REGISTRY.sendPacketToClient(player, new PacketSignalJunctionResponse(requestId, paths, names, copied, rejected));
	}
}
