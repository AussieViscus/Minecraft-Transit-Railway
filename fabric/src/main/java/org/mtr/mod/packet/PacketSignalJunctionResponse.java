package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;

import java.util.HashMap;
import java.util.Map;

public final class PacketSignalJunctionResponse extends PacketHandler {

	private final long requestId;
	private final Map<Position, Integer> exits;
	private final boolean copied;

	PacketSignalJunctionResponse(long requestId, Map<Position, Integer> exits, boolean copied) {
		this.requestId = requestId;
		this.exits = exits;
		this.copied = copied;
	}

	public PacketSignalJunctionResponse(PacketBufferReceiver buffer) {
		requestId = buffer.readLong();
		copied = buffer.readBoolean();
		exits = new HashMap<>();
		final int count = buffer.readInt();
		for (int i = 0; i < count; i++) {
			exits.put(Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong())), buffer.readInt());
		}
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(requestId);
		buffer.writeBoolean(copied);
		buffer.writeInt(exits.size());
		exits.forEach((end, color) -> {
			buffer.writeLong(Init.positionToBlockPos(end).asLong());
			buffer.writeInt(color);
		});
	}

	@Override
	public void runClient() {
		ClientPacketHelper.updateSignalJunction(requestId, exits, copied);
	}
}
