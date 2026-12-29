package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.item.ItemOverheadConnector;
import org.mtr.mod.overhead.OverheadSupport.Mode;

/** Only the player's choice is sent by the UI. Both click positions and
 * the rail graph used for construction come from the server. */
public final class PacketOverheadMode extends PacketHandler {

	private final boolean offHand, right;
	private final int mode;

	public PacketOverheadMode(boolean offHand, Mode mode, boolean right) {
		this.offHand = offHand;
		this.mode = mode.ordinal();
		this.right = right;
	}

	public PacketOverheadMode(PacketBufferReceiver buffer) {
		offHand = buffer.readBoolean();
		mode = buffer.readInt();
		right = buffer.readBoolean();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeBoolean(offHand);
		buffer.writeInt(mode);
		buffer.writeBoolean(right);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		if (mode >= 0 && mode < Mode.values().length) {
			ItemOverheadConnector.choose(new PlayerEntity(player.data), offHand ? player.getOffHandStack() : player.getMainHandStack(), Mode.values()[mode], right);
		}
	}
}
