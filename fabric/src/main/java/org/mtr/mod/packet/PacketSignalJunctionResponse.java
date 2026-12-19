package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalPathNames;

import java.util.HashMap;
import java.util.Map;

public final class PacketSignalJunctionResponse extends PacketHandler {

	private final long requestId;
	private final SignalPaths paths;
	private final SignalPathNames names;
	private final boolean rejected;
	private final boolean copied;

	PacketSignalJunctionResponse(long requestId, SignalPaths paths, SignalPathNames names, boolean copied, boolean rejected) {
		this.requestId = requestId;
		this.paths = paths;
		this.names = names;
		this.rejected = rejected;
		this.copied = copied;
	}

	public PacketSignalJunctionResponse(PacketBufferReceiver buffer) {
		requestId = buffer.readLong();
		copied = buffer.readBoolean();
		rejected = buffer.readBoolean();
		names = SignalPathNames.read(buffer);
		final Map<Position, Integer> colors = new HashMap<>(), labels = new HashMap<>();
		final int shared = buffer.readInt();
		final int count = buffer.readInt();
		for (int i = 0; i < count; i++) {
			final Position end = Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong()));
			colors.put(end, buffer.readInt());
			labels.put(end, buffer.readInt());
		}
		paths = new SignalPaths(colors, labels, shared, 0, names.node == null);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(requestId);
		buffer.writeBoolean(copied);
		buffer.writeBoolean(rejected);
		names.write(buffer);
		buffer.writeInt(paths.shared);
		buffer.writeInt(paths.colors.size());
		paths.colors.forEach((end, color) -> {
			buffer.writeLong(Init.positionToBlockPos(end).asLong());
			buffer.writeInt(color);
			buffer.writeInt(paths.routes.get(end));
		});
	}

	@Override
	public void runClient() {
		ClientPacketHelper.updateSignalJunction(requestId, paths, names, copied, rejected);
	}
}
