package org.mtr.mod.packet;

import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalBrush.Result;
import org.mtr.mod.screen.SignalBrushScreen;

public final class PacketSignalBrushResponse extends PacketHandler {

	private final long request;
	private final Result result;
	private final String current, copied;

	PacketSignalBrushResponse(long request, Result result, String current, String copied) {
		this.request = request;
		this.result = result;
		this.current = current;
		this.copied = copied;
	}

	public PacketSignalBrushResponse(PacketBufferReceiver buffer) {
		request = buffer.readLong();
		final int value = buffer.readInt();
		result = value >= 0 && value < Result.values().length ? Result.values()[value] : Result.INVALID;
		current = buffer.readString();
		copied = buffer.readString();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(request);
		buffer.writeInt(result.ordinal());
		buffer.writeString(current);
		buffer.writeString(copied);
	}

	@Override
	public void runClient() {
		SignalBrushScreen.receive(request, result, current, copied);
	}
}
