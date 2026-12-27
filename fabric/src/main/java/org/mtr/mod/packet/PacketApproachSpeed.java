package org.mtr.mod.packet;

import org.mtr.core.data.ApproachSpeeds;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.*;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Edit one incoming rail at the brushed node. Only exit speeds require a junction. */
public final class PacketApproachSpeed extends PacketHandler {

	private static final int READ = 0, SET_EXIT = 1, SET_MEDIUM = 2;
	private static long nextRequestId;
	public final long requestId;
	private final String dimension;
	private final BlockPos node;
	private final Position from;
	@Nullable private final Position junction, approach, exit;
	private final int operation, base, expected, speed;

	private PacketApproachSpeed(String dimension, BlockPos node, Position from, int operation, ApproachSpeedOptions options, @Nullable Position exit, int speed) {
		requestId = ++nextRequestId;
		this.dimension = dimension;
		this.node = node;
		this.from = from;
		this.operation = operation;
		junction = exit == null || options.names.node == null ? null : Init.blockPosToPosition(options.names.node);
		approach = exit == null ? null : options.approach;
		this.exit = exit;
		base = options.base;
		expected = exit == null ? options.mediumSpeed : options.limits.getOrDefault(exit, 0);
		this.speed = speed;
	}

	public static PacketApproachSpeed read(String dimension, BlockPos node, Position from) {
		return new PacketApproachSpeed(dimension, node, from, READ, ApproachSpeedOptions.MISSING, null, 0);
	}

	public static PacketApproachSpeed set(String dimension, BlockPos node, Position from, ApproachSpeedOptions options, Position exit, int speed) {
		if (options.names.node == null || options.approach == null) throw new IllegalArgumentException("Missing junction approach");
		return new PacketApproachSpeed(dimension, node, from, SET_EXIT, options, exit, speed);
	}

	public static PacketApproachSpeed setMedium(String dimension, BlockPos node, Position from, ApproachSpeedOptions options, int speed) {
		return new PacketApproachSpeed(dimension, node, from, SET_MEDIUM, options, null, speed);
	}

	public PacketApproachSpeed(PacketBufferReceiver buffer) {
		requestId = buffer.readLong();
		dimension = buffer.readString();
		node = BlockPos.fromLong(buffer.readLong());
		from = readPosition(buffer);
		operation = buffer.readInt();
		junction = operation == SET_EXIT ? readPosition(buffer) : null;
		approach = operation == SET_EXIT ? readPosition(buffer) : null;
		exit = operation == SET_EXIT ? readPosition(buffer) : null;
		final boolean edit = operation == SET_EXIT || operation == SET_MEDIUM;
		base = edit ? buffer.readInt() : 0;
		expected = edit ? buffer.readInt() : 0;
		speed = edit ? buffer.readInt() : 0;
	}

	private static Position readPosition(PacketBufferReceiver buffer) {
		return Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong()));
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(requestId);
		buffer.writeString(dimension);
		buffer.writeLong(node.asLong());
		buffer.writeLong(Init.positionToBlockPos(from).asLong());
		buffer.writeInt(operation);
		if (operation == SET_EXIT) {
			buffer.writeLong(Init.positionToBlockPos(junction).asLong());
			buffer.writeLong(Init.positionToBlockPos(approach).asLong());
			buffer.writeLong(Init.positionToBlockPos(exit).asLong());
		}
		if (operation != READ) {
			buffer.writeInt(base);
			buffer.writeInt(expected);
			buffer.writeInt(speed);
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final ItemStack brush = PacketSignalJunction.editingBrush(player, world, node);
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (brush == null || network == null || !dimension.equals(Init.getWorldId(world))) {
			reply(player, ApproachSpeedOptions.MISSING, true);
			return;
		}
		final BlockPos copiedNode = SignalJunctions.remembered(brush, world);
		final BlockPos copiedFrom = SignalJunctions.rememberedApproach(brush, world);
		final ApproachSpeeds copied = copiedNode == null || copiedFrom == null ? null :
				new ApproachSpeeds(Init.blockPosToPosition(copiedFrom), Init.blockPosToPosition(copiedNode), Collections.emptyMap());
		final Position to = Init.blockPosToPosition(node);
		network.run(() -> {
			final Rail rail = network.approachRail(from, to);
			if (rail == null) {
				server.execute(() -> reply(player, ApproachSpeedOptions.MISSING, true));
				return;
			}
			final int railSpeed = (int) rail.getSpeedLimitKilometersPerHour(from.compareTo(to) > 0);
			final ApproachSpeeds source = source(rail, copied);
			final SignalPaths paths = paths(network, source);
			final boolean accepted = operation == READ || apply(rail, railSpeed, source, paths);
			if (accepted && operation == SET_EXIT) network.refreshApproachSpeeds();

			// Clearing the last limit releases the link. The brush may now point somewhere else.
			final int mediumSpeed = rail.getMediumSpeed(from);
			final ApproachSpeeds result = source(rail, copied);
			final SignalPaths live = accepted && operation == SET_EXIT && speed == 0 && rail.getApproachSpeeds(from) == null ? paths(network, result) : paths;
			server.execute(() -> {
				final ItemStack current = PacketSignalJunction.editingBrush(player, world, node);
				if (current == null || current.data != brush.data) {
					reply(player, ApproachSpeedOptions.MISSING, true);
				} else if (result == null) {
					reply(player, new ApproachSpeedOptions(railSpeed, mediumSpeed, null, SignalPathNames.EMPTY, SignalPaths.MISSING, Collections.emptyMap()), !accepted);
				} else {
					final Set<Position> visible = new HashSet<>(live.colors.keySet());
					visible.addAll(result.limits.keySet());
					final SignalPathNames names = SignalPathNames.snapshot(SignalJunctions.get(player.getServerWorld()), Init.positionToBlockPos(result.junction), visible, null);
					reply(player, new ApproachSpeedOptions(railSpeed, mediumSpeed, result.approach, names, live, result.limits), !accepted);
				}
			});
		});
	}

	@Nullable
	private ApproachSpeeds source(Rail rail, @Nullable ApproachSpeeds copied) {
		final ApproachSpeeds saved = rail.getApproachSpeeds(from);
		return saved == null ? copied : saved;
	}

	private static SignalPaths paths(SignalNetwork network, @Nullable ApproachSpeeds source) {
		return source == null ? SignalPaths.MISSING : network.getSignalPaths(null, 0, new IntAVLTreeSet(),
				source.junction, source.approach, false, Collections.emptyMap());
	}

	/** Compare the rail limit and the previous value of just the setting being changed. */
	boolean apply(Rail rail, int railSpeed, @Nullable ApproachSpeeds source, SignalPaths paths) {
		if (base != railSpeed || speed == expected || speed < 0 || speed > base) return false;
		if (operation == SET_MEDIUM) {
			if (rail.getMediumSpeed(from) != expected) return false;
			rail.setMediumSpeed(from, speed);
			return true;
		}
		if (operation != SET_EXIT || source == null || exit == null || !source.junction.equals(junction) || !source.approach.equals(approach) ||
				source.limits.getOrDefault(exit, 0) != expected || speed > 0 && !paths.colors.containsKey(exit)) return false;
		final Map<Position, Integer> updated = new HashMap<>(source.limits);
		if (speed == 0) updated.remove(exit);
		else updated.put(exit, speed);
		rail.setApproachSpeeds(from, updated.isEmpty() ? null : new ApproachSpeeds(approach, junction, updated));
		return true;
	}

	private void reply(ServerPlayerEntity player, ApproachSpeedOptions options, boolean rejected) {
		Init.REGISTRY.sendPacketToClient(player, new Response(requestId, options, rejected));
	}

	public static final class Response extends PacketHandler {

		private final long requestId;
		private final boolean rejected;
		final ApproachSpeedOptions options;

		Response(long requestId, ApproachSpeedOptions options, boolean rejected) {
			this.requestId = requestId;
			this.options = options;
			this.rejected = rejected;
		}

		public Response(PacketBufferReceiver buffer) {
			requestId = buffer.readLong();
			rejected = buffer.readBoolean();
			final int base = buffer.readInt();
			final int mediumSpeed = buffer.readInt();
			final SignalPathNames names = SignalPathNames.read(buffer);
			final Position approach = names.node == null ? null : readPosition(buffer);
			final boolean missing = buffer.readBoolean();
			final SignalPaths paths = new SignalPaths(readMap(buffer), Collections.emptyMap(), 0, 0, missing);
			options = new ApproachSpeedOptions(base, mediumSpeed, approach, names, paths, readMap(buffer));
		}

		@Override
		public void write(PacketBufferSender buffer) {
			buffer.writeLong(requestId);
			buffer.writeBoolean(rejected);
			buffer.writeInt(options.base);
			buffer.writeInt(options.mediumSpeed);
			options.names.write(buffer);
			if (options.names.node != null) buffer.writeLong(Init.positionToBlockPos(options.approach).asLong());
			buffer.writeBoolean(options.paths.missing);
			writeMap(buffer, options.paths.colors);
			writeMap(buffer, options.limits);
		}

		private static Map<Position, Integer> readMap(PacketBufferReceiver buffer) {
			final Map<Position, Integer> values = new HashMap<>();
			final int size = buffer.readInt();
			for (int i = 0; i < size; i++) values.put(readPosition(buffer), buffer.readInt());
			return values;
		}

		private static void writeMap(PacketBufferSender buffer, Map<Position, Integer> values) {
			buffer.writeInt(values.size());
			values.forEach((end, value) -> {
				buffer.writeLong(Init.positionToBlockPos(end).asLong());
				buffer.writeInt(value);
			});
		}

		@Override
		public void runClient() {
			ClientPacketHelper.updateApproachSpeed(requestId, options, rejected);
		}
	}
}
