package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;

/** Store the flag on the node itself. It applies to every connected route,
 * survives track edits and goes away when the node is removed. */
public final class PacketHornRequired extends PacketHandler {
	private final String dimension;
	private final BlockPos node;
	private final boolean required;

	public PacketHornRequired(String dimension, BlockPos node, boolean required) {
		this.dimension = dimension;
		this.node = node;
		this.required = required;
	}

	public PacketHornRequired(PacketBufferReceiver buffer) {
		this(buffer.readString(), BlockPos.fromLong(buffer.readLong()), buffer.readBoolean());
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeString(dimension);
		buffer.writeLong(node.asLong());
		buffer.writeBoolean(required);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (!dimension.equals(Init.getWorldId(world)) || PacketSignalJunction.editingBrush(player, world, node) == null) return;
		world.setBlockState(node, world.getBlockState(node).with(new Property<>(BlockNode.HORN_REQUIRED.data), required));
	}
}
