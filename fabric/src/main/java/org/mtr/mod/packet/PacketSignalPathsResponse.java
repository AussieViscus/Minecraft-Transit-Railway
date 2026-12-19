package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.data.SignalRouteSource;

import java.util.HashMap;
import java.util.Map;

/** Only the outgoing rails at the selected source are exposed, even when the junction is outside view distance. */
public final class PacketSignalPathsResponse extends PacketHandler {

	private final long requestId;
	private final SignalPathNames names;
	private final SignalPaths paths;
	private final SignalRouteSource source;

	PacketSignalPathsResponse(long requestId, SignalPaths paths, SignalRouteSource source) {
		this(requestId, paths, source, SignalPathNames.EMPTY);
	}

	PacketSignalPathsResponse(long requestId, SignalPaths paths, SignalRouteSource source, SignalPathNames names) {
		this.names = names;
		this.requestId = requestId;
		this.paths = paths;
		this.source = source;
	}

	public PacketSignalPathsResponse(PacketBufferReceiver buffer) {
		requestId = buffer.readLong();
		names = SignalPathNames.read(buffer);
		final BlockPos junction = buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		final BlockPos approach = buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		final boolean manual = buffer.readBoolean();
		final boolean missing = buffer.readBoolean();
		final boolean localUnavailable = buffer.readBoolean();
		final int shared = buffer.readInt();
		final int available = buffer.readInt();
		final int count = buffer.readInt();
		final Map<Position, Integer> colors = new HashMap<>(), routes = new HashMap<>(), choices = new HashMap<>();
		for (int i = 0; i < count; i++) {
			final Position end = Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong()));
			colors.put(end, buffer.readInt());
			routes.put(end, buffer.readInt());
			final int choice = buffer.readInt();
			if (choice != SignalProfiles.DEFAULT_ROUTE) choices.put(end, choice);
		}
		source = new SignalRouteSource(junction, approach, manual, choices);
		paths = new SignalPaths(colors, routes, shared, available, missing, localUnavailable);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(requestId);
		names.write(buffer);
		buffer.writeBoolean(source.junction != null);
		if (source.junction != null) buffer.writeLong(source.junction.asLong());
		buffer.writeBoolean(source.approach != null);
		if (source.approach != null) buffer.writeLong(source.approach.asLong());
		buffer.writeBoolean(source.manual);
		buffer.writeBoolean(paths.missing);
		buffer.writeBoolean(paths.localUnavailable);
		buffer.writeInt(paths.shared);
		buffer.writeInt(paths.available);
		buffer.writeInt(paths.colors.size());
		paths.colors.forEach((end, mask) -> {
			buffer.writeLong(Init.positionToBlockPos(end).asLong());
			buffer.writeInt(mask);
			buffer.writeInt(paths.routes.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE));
			buffer.writeInt(source.choices.getOrDefault(end, SignalProfiles.DEFAULT_ROUTE));
		});
	}

	@Override
	public void runClient() {
		ClientPacketHelper.updateSignalPaths(requestId, paths, source, names);
	}
}
