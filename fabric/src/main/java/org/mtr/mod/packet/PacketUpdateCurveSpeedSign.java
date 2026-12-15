package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Items;
import org.mtr.mod.block.BlockCurveSpeedSign;
import org.mtr.mod.data.CurveSpeedSignConfig;

import javax.annotation.Nullable;

public final class PacketUpdateCurveSpeedSign extends PacketHandler {

	private final BlockPos pos;
	@Nullable
	private final CurveSpeedSignConfig config;

	public PacketUpdateCurveSpeedSign(BlockPos pos, CurveSpeedSignConfig config) {
		this.pos = pos;
		this.config = config;
	}

	public PacketUpdateCurveSpeedSign(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		config = CurveSpeedSignConfig.decode(buffer.readString(), buffer.readString(), buffer.readString(), buffer.readString(), buffer.readString());
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (config == null) throw new IllegalStateException("Invalid curve speed sign");
		buffer.writeLong(pos.asLong());
		buffer.writeString(config.speed);
		buffer.writeString(config.arrow.name());
		buffer.writeString(config.color.name());
		buffer.writeString(config.letter.name());
		buffer.writeString(config.style.name());
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (config == null || player.isSpectator() || !player.isHolding(Items.BRUSH.get()) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12 ||
				!world.isRegionLoaded(pos, pos) || !world.canPlayerModifyAt(new PlayerEntity(player.data), pos)) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof BlockCurveSpeedSign.BlockEntity) {
			((BlockCurveSpeedSign.BlockEntity) entity.data).setConfig(config);
		}
	}
}
