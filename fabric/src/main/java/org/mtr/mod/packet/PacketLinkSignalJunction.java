package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNetwork;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.List;

public final class PacketLinkSignalJunction extends PacketHandler {

	private final BlockPos signalPos;
	private final boolean back;
	@Nullable
	private final BlockPos junction;

	public PacketLinkSignalJunction(BlockPos signalPos, boolean back, @Nullable BlockPos junction) {
		this.signalPos = signalPos;
		this.back = back;
		this.junction = junction;
	}

	public PacketLinkSignalJunction(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean(), buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(signalPos.asLong());
		buffer.writeBoolean(back);
		buffer.writeBoolean(junction != null);
		if (junction != null) buffer.writeLong(junction.asLong());
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final ItemStack brush = editingBrush(player, world);
		if (brush == null) return;
		final BlockEntity entity = world.getBlockEntity(signalPos);
		if (entity == null || !(entity.data instanceof ConfigurableSignalEntity)) return;
		final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
		if (back && !signal.isDoubleSided) return;
		if (junction != null && !junction.equals(SignalJunctions.remembered(brush, world))) return;
		final long generation = signal.beginRouteJunctionEdit(back);
		if (junction == null) {
			signal.setRouteJunction(back, null);
			return;
		}
		final SignalJunctions labels = SignalJunctions.get(player.getServerWorld());
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (network == null || labels.getExits(junction).isEmpty()) {
			unavailable(player);
			return;
		}
		network.run(() -> {
			final List<Position> exits = network.getOutgoingTrainExits(Init.blockPosToPosition(junction));
			server.execute(() -> {
				if (!signal.isCurrentRouteJunctionEdit(back, generation) || signal.isRemoved2()) return;
				final ItemStack current = editingBrush(player, world);
				if (current == null || current.data != brush.data || !junction.equals(SignalJunctions.remembered(current, world))) return;
				final BlockEntity currentEntity = world.getBlockEntity(signalPos);
				if (currentEntity == null || currentEntity.data != signal) return;
				if (Collections.disjoint(exits, labels.getExits(junction).keySet())) unavailable(player);
				else signal.setRouteJunction(back, junction);
			});
		});
	}

	@Nullable
	private ItemStack editingBrush(ServerPlayerEntity player, World world) {
		final PlayerEntity editor = new PlayerEntity(player.data);
		if (player.getEntityWorld().data != world.data || !world.isRegionLoaded(signalPos, signalPos) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(signalPos.data)) > 12 || !world.canPlayerModifyAt(editor, signalPos)) return null;
		return SignalJunctions.heldBrush(editor);
	}

	private static void unavailable(ServerPlayerEntity player) {
		player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_junction_unavailable").data), false);
	}
}
