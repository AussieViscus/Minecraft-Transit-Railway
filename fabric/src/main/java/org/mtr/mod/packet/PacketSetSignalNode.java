package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNodeConnection;

import javax.annotation.Nullable;
import java.util.Objects;

/** Apply the held brush's node to one face, or clear the override for automatic detection. */
public final class PacketSetSignalNode extends PacketHandler {

	private final BlockPos pos;
	private final boolean back;
	private final String dimension;
	private final long token;
	@Nullable private final BlockPos expected, requested;

	public PacketSetSignalNode(BlockPos pos, boolean back, String dimension, long token, @Nullable BlockPos expected, @Nullable BlockPos requested) {
		this.pos = pos;
		this.back = back;
		this.dimension = dimension;
		this.token = token;
		this.expected = expected;
		this.requested = requested;
	}

	public PacketSetSignalNode(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean(), buffer.readString(), buffer.readLong(),
				buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null, buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(back);
		buffer.writeString(dimension);
		buffer.writeLong(token);
		buffer.writeBoolean(expected != null);
		if (expected != null) buffer.writeLong(expected.asLong());
		buffer.writeBoolean(requested != null);
		if (requested != null) buffer.writeLong(requested.asLong());
	}

	boolean matches(String world, long currentToken, @Nullable BlockPos current, @Nullable CompoundTag brush) {
		return token != 0 && token == currentToken && dimension.equals(world) && Objects.equals(current, expected) &&
				(requested == null || requested.equals(SignalNodeConnection.selected(brush, world)) && SignalNodeConnection.inRange(pos, requested));
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final BlockSignalBase.BlockEntityBase signal = PacketLinkSignalJunction.editingPost(player, world, pos, back);
		final PlayerEntity editor = new PlayerEntity(player.data);
		final ItemStack brush = SignalJunctions.heldBrush(editor);
		if (signal == null || brush == null || !matches(Init.getWorldId(world), signal.getEditToken(), signal.getNodeOverride(back), brush.getTag())) {
			player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_brush_stale").data), true);
		} else if (requested != null && (!SignalNodeConnection.available(world, requested) || !world.canPlayerModifyAt(editor, requested))) {
			player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_node_unavailable").data), true);
		} else {
			signal.setNodeOverride(back, requested);
		}
	}
}
