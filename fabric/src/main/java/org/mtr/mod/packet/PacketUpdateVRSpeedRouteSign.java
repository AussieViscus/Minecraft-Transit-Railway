package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Items;
import org.mtr.mod.block.BlockVRSpeedRouteSign;
import org.mtr.mod.data.VRSpeedRouteSignText;

public final class PacketUpdateVRSpeedRouteSign extends PacketHandler {

	private final BlockPos pos;
	private final String text;

	public PacketUpdateVRSpeedRouteSign(BlockPos pos, String text) {
		this.pos = pos;
		this.text = text;
	}

	public PacketUpdateVRSpeedRouteSign(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		// Bound the length before allocating the string, even for malformed brush edits.
		final int length = buffer.readInt();
		if (length < 1 || length > VRSpeedRouteSignText.MAX_LENGTH) {
			text = "";
			return;
		}
		final char[] characters = new char[length];
		for (int i = 0; i < length; i++) characters[i] = buffer.readChar();
		text = new String(characters);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (!VRSpeedRouteSignText.isValid(text)) throw new IllegalStateException("Invalid VR speed and route sign text");
		buffer.writeLong(pos.asLong());
		buffer.writeString(text);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (!VRSpeedRouteSignText.isValid(text) || player.isSpectator() || !player.isHolding(Items.BRUSH.get()) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 ||
				!world.isRegionLoaded(pos, pos) || !world.canPlayerModifyAt(new PlayerEntity(player.data), pos)) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof BlockVRSpeedRouteSign.BlockEntity) {
			((BlockVRSpeedRouteSign.BlockEntity) entity.data).setText(text);
		}
	}
}
