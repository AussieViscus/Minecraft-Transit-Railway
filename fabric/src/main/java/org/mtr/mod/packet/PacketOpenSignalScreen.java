package org.mtr.mod.packet;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;

public final class PacketOpenSignalScreen extends PacketHandler {

	private final BlockPos pos;
	private final boolean back;

	public PacketOpenSignalScreen(BlockPos pos, boolean back) {
		this.pos = pos;
		this.back = back;
	}

	public PacketOpenSignalScreen(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean());
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(back);
	}

	@Override
	public void runClient() {
		ClientPacketHelper.openSignalScreen(pos, back);
	}
}
