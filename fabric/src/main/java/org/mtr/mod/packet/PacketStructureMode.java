package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.item.ItemStructureTool;
import org.mtr.mod.structure.StructureSettings;

public final class PacketStructureMode extends PacketHandler {
	private final boolean offHand;
	private final int code;

	public PacketStructureMode(boolean offHand, StructureSettings settings) {
		this.offHand = offHand;
		code = settings.encode();
	}

	public PacketStructureMode(PacketBufferReceiver buffer) {
		offHand = buffer.readBoolean();
		code = buffer.readInt();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeBoolean(offHand);
		buffer.writeInt(code);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final StructureSettings settings = StructureSettings.decode(code);
		if (settings != null) ItemStructureTool.choose(new PlayerEntity(player.data), offHand ? player.getOffHandStack() : player.getMainHandStack(), settings);
	}
}
