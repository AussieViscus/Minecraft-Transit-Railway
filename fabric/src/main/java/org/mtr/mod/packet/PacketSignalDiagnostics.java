package org.mtr.mod.packet;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;
import org.mtr.mod.screen.SignalDiagnosticsScreen;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;

/** One reply from the next normal signal tick, scoped to the player and face that requested it. */
public final class PacketSignalDiagnostics extends PacketHandler {

	private final BlockPos pos;
	private final boolean back;
	private final String dimension;
	private final long token, request;

	public PacketSignalDiagnostics(BlockPos pos, boolean back, String dimension, long token, long request) {
		this.pos = pos;
		this.back = back;
		this.dimension = dimension;
		this.token = token;
		this.request = request;
	}

	public PacketSignalDiagnostics(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean(), buffer.readString(), buffer.readLong(), buffer.readLong());
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(back);
		buffer.writeString(dimension);
		buffer.writeLong(token);
		buffer.writeLong(request);
	}

	public boolean matches(BlockPos pos, boolean back, String dimension, long token, long pending) {
		return pending != 0 && request == pending && this.pos.equals(pos) && this.back == back && this.dimension.equals(dimension) && this.token == token;
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (!dimension.equals(Init.getWorldId(world))) return;
		final ConfigurableSignalEntity signal = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
		if (signal == null || signal.getEditToken() != token) return;
		final UUID editor = player.getUuid();
		final long expires = world.getTime() + 40;
		signal.inspectNextSample(back, editor, (node, trace) -> {
			final ServerPlayerEntity current = server.getPlayerManager().getPlayer(editor);
			if (current == null || world.getTime() > expires || PacketLinkSignalJunction.editingSignal(current, world, pos, back) != signal) return;
			final SignalRouteSource source = signal.getRouteSource(back);
			final BlockPos local = node == null ? null : Init.positionToBlockPos(node);
			final BlockPos junction = source.junction == null ? local : source.junction;
			final BlockPos split = trace.split() == null ? null : Init.positionToBlockPos(trace.split());
			final BlockPos start = split == null ? junction : split;
			final SignalJunctions names = SignalJunctions.get(current.getServerWorld());
			final int aspect = signal.getActualAspect(false, back);
			Init.REGISTRY.sendPacketToClient(current, new Response(this, local, source, SignalPaths.mask(signal.getSignalColors(back)),
					aspect - 1, signal.getOutputRedstone() ? signal.getRedstoneAspect(aspect, back) - 1 : -1, signal.getRouteColor(back), trace,
					junction == null ? "" : names.name(junction, null), split == null ? "" : names.name(split, null),
					start == null || trace.exit() == null ? "" : names.name(start, trace.exit())));
		});
	}

	public static final class Response extends PacketHandler {
		public final PacketSignalDiagnostics target;
		@Nullable public final BlockPos node, junction, approach, split, exit;
		public final boolean manual, passing;
		public final int filter, distance, redstone, route, connectors;
		public final String train, destination, junctionName, splitName, exitName;
		public final SignalNetwork.Reason reason;

		Response(PacketSignalDiagnostics target, @Nullable BlockPos node, SignalRouteSource source, int filter, int distance, int redstone, int route, SignalNetwork.Trace trace, String junctionName, String splitName, String exitName) {
			this.target = target;
			this.node = node;
			junction = source.junction;
			approach = source.approach;
			manual = source.manual;
			this.filter = filter;
			this.distance = distance;
			this.redstone = redstone;
			this.route = route;
			split = trace.split() == null ? null : Init.positionToBlockPos(trace.split());
			exit = trace.exit() == null ? null : Init.positionToBlockPos(trace.exit());
			passing = trace.passing();
			connectors = trace.connectors();
			train = trace.train();
			destination = trace.destination();
			reason = trace.reason();
			this.junctionName = junctionName;
			this.splitName = splitName;
			this.exitName = exitName;
		}

		public boolean current(SignalRouteSource source, IntAVLTreeSet colors, boolean outputRedstone) {
			return Objects.equals(junction, source.junction) && Objects.equals(approach, source.approach) && manual == source.manual &&
					filter == SignalPaths.mask(colors) && outputRedstone == (redstone >= 0);
		}

		public Response(PacketBufferReceiver buffer) {
			target = new PacketSignalDiagnostics(buffer);
			node = readPos(buffer);
			junction = readPos(buffer);
			approach = readPos(buffer);
			split = readPos(buffer);
			exit = readPos(buffer);
			manual = buffer.readBoolean();
			passing = buffer.readBoolean();
			filter = buffer.readInt();
			distance = buffer.readInt();
			redstone = buffer.readInt();
			route = buffer.readInt();
			connectors = buffer.readInt();
			train = buffer.readString();
			destination = buffer.readString();
			junctionName = buffer.readString();
			splitName = buffer.readString();
			exitName = buffer.readString();
			reason = SignalNetwork.Reason.values()[buffer.readInt()];
		}

		@Nullable
		private static BlockPos readPos(PacketBufferReceiver buffer) {
			return buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		}

		private static void writePos(PacketBufferSender buffer, @Nullable BlockPos pos) {
			buffer.writeBoolean(pos != null);
			if (pos != null) buffer.writeLong(pos.asLong());
		}

		@Override
		public void write(PacketBufferSender buffer) {
			target.write(buffer);
			writePos(buffer, node);
			writePos(buffer, junction);
			writePos(buffer, approach);
			writePos(buffer, split);
			writePos(buffer, exit);
			buffer.writeBoolean(manual);
			buffer.writeBoolean(passing);
			buffer.writeInt(filter);
			buffer.writeInt(distance);
			buffer.writeInt(redstone);
			buffer.writeInt(route);
			buffer.writeInt(connectors);
			buffer.writeString(train);
			buffer.writeString(destination);
			buffer.writeString(junctionName);
			buffer.writeString(splitName);
			buffer.writeString(exitName);
			buffer.writeInt(reason.ordinal());
		}

		@Override
		public void runClient() {
			SignalDiagnosticsScreen.receive(this);
		}
	}
}
