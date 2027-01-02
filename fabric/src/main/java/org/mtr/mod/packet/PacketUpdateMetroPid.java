package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockMetroPid;
import org.mtr.mod.data.MetroPid;
import org.mtr.mod.data.SignalJunctions;

public final class PacketUpdateMetroPid extends PacketHandler {
	private final BlockPos pos;
	private final long[] platforms;

	public PacketUpdateMetroPid(BlockPos pos, long[] platforms) {
		this.pos = pos;
		this.platforms = platforms.clone();
	}

	public PacketUpdateMetroPid(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		platforms = new long[buffer.readBoolean() ? MetroPid.ROWS : 1];
		for (int i = 0; i < platforms.length; i++) platforms[i] = buffer.readLong();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(platforms.length == MetroPid.ROWS);
		for (long id : platforms) buffer.writeLong(id);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final PlayerEntity editor = new PlayerEntity(player.data);
		if (player.isSpectator() || player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 ||
				!Init.isChunkLoaded(world, pos) || !world.canPlayerModifyAt(editor, pos) || SignalJunctions.heldBrush(editor) == null) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof BlockMetroPid.Entity) ((BlockMetroPid.Entity) entity.data).configure(platforms);
	}
}
