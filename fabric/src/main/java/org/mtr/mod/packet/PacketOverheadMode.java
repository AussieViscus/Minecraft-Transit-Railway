package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.item.ItemOverheadConnector;
import org.mtr.mod.overhead.OverheadSupport.GantryTracks;
import org.mtr.mod.overhead.OverheadSupport.Mode;

/** Only the player's choice is sent by the UI. Both click positions and
 * the rail graph used for construction come from the server. */
public final class PacketOverheadMode extends PacketHandler {

	private final boolean offHand, right;
	private final int mode, tracks;

	public PacketOverheadMode(boolean offHand, Mode mode, boolean right, GantryTracks tracks) {
		this.offHand = offHand;
		this.mode = mode.ordinal();
		this.right = right;
		this.tracks = tracks.count;
	}

	public PacketOverheadMode(PacketBufferReceiver buffer) {
		offHand = buffer.readBoolean();
		mode = buffer.readInt();
		right = buffer.readBoolean();
		tracks = buffer.readInt();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeBoolean(offHand);
		buffer.writeInt(mode);
		buffer.writeBoolean(right);
		buffer.writeInt(tracks);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final GantryTracks choice = GantryTracks.fromCount(tracks);
		if (mode >= 0 && mode < Mode.values().length && choice.count == tracks) {
			ItemOverheadConnector.choose(new PlayerEntity(player.data), offHand ? player.getOffHandStack() : player.getMainHandStack(), Mode.values()[mode], right, choice);
		}
	}
}
