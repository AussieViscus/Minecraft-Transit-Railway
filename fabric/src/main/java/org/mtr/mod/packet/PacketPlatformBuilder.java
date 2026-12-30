package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.item.ItemPlatformBuilder;
import org.mtr.mod.structure.PlatformSettings;

/** The menu only chooses settings. Both corners come from block use. */
public final class PacketPlatformBuilder extends PacketHandler {
	private final boolean offHand;
	private final int code;

	public PacketPlatformBuilder(boolean offHand, PlatformSettings settings) {
		this.offHand = offHand;
		code = settings.encode();
	}

	public PacketPlatformBuilder(PacketBufferReceiver buffer) {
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
		final PlatformSettings settings = PlatformSettings.decode(code);
		if (settings != null) ItemPlatformBuilder.choose(new PlayerEntity(player.data), offHand ? player.getOffHandStack() : player.getMainHandStack(), settings);
	}
}
