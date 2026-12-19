package org.mtr.mod.packet;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNetwork;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalRouteSource;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Objects;

public final class PacketLinkSignalJunction extends PacketHandler {

	private final BlockPos signalPos;
	private final boolean back;
	@Nullable
	private final BlockPos junction;
	private final boolean changeMode;
	private final boolean manual;

	public PacketLinkSignalJunction(BlockPos signalPos, boolean back, @Nullable BlockPos junction) {
		this(signalPos, back, junction, false, false);
	}

	public static PacketLinkSignalJunction mode(BlockPos signalPos, boolean back, BlockPos junction, boolean manual) {
		return new PacketLinkSignalJunction(signalPos, back, junction, true, manual);
	}

	private PacketLinkSignalJunction(BlockPos signalPos, boolean back, @Nullable BlockPos junction, boolean changeMode, boolean manual) {
		this.signalPos = signalPos;
		this.back = back;
		this.junction = junction;
		this.changeMode = changeMode;
		this.manual = manual;
	}

	public PacketLinkSignalJunction(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean(), buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null, buffer.readBoolean(), buffer.readBoolean());
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(signalPos.asLong());
		buffer.writeBoolean(back);
		buffer.writeBoolean(junction != null);
		if (junction != null) buffer.writeLong(junction.asLong());
		buffer.writeBoolean(changeMode);
		buffer.writeBoolean(manual);
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final ConfigurableSignalEntity signal = editingSignal(player, world, signalPos, back);
		if (signal == null) return;
		final SignalRouteSource source = signal.getRouteSource(back);
		if (changeMode) {
			// Conversion is explicit and affects this face only. Never rewrite the shared labels.
			if (junction == null || !junction.equals(source.junction)) return;
			signal.beginRouteJunctionEdit(back);
			signal.setRouteSource(back, source.withMode(manual));
			return;
		}
		final ItemStack brush = SignalJunctions.heldBrush(new PlayerEntity(player.data));
		if (brush == null) return;
		if (junction != null && !junction.equals(SignalJunctions.remembered(brush, world))) return;
		final long generation = signal.beginRouteJunctionEdit(back);
		if (junction == null) {
			if (source.junction != null) signal.setRouteSource(back, SignalRouteSource.LOCAL);
			return;
		}
		final BlockPos approach = SignalJunctions.rememberedApproach(brush, world);
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (network == null) {
			unavailable(player);
			return;
		}
		network.run(() -> {
			final SignalPaths paths = network.getSignalPaths(null, 0, new IntAVLTreeSet(), Init.blockPosToPosition(junction),
					approach == null ? null : Init.blockPosToPosition(approach), false, Collections.emptyMap());
			server.execute(() -> {
				if (!signal.isCurrentRouteJunctionEdit(back, generation) || editingSignal(player, world, signalPos, back) != signal) return;
				final ItemStack current = SignalJunctions.heldBrush(new PlayerEntity(player.data));
				if (current == null || current.data != brush.data || !junction.equals(SignalJunctions.remembered(current, world)) ||
						!Objects.equals(approach, SignalJunctions.rememberedApproach(current, world))) return;
				if (paths.missing || paths.colors.isEmpty()) unavailable(player);
				else if (junction.equals(source.junction) && Objects.equals(approach, source.approach)) signal.setRouteSource(back, source.withMode(false));
				else signal.setRouteSource(back, new SignalRouteSource(junction, approach, false, Collections.emptyMap()));
			});
		});
	}

	@Nullable
	static ConfigurableSignalEntity editingSignal(ServerPlayerEntity player, World world, BlockPos signalPos, boolean back) {
		final PlayerEntity editor = new PlayerEntity(player.data);
		if (player.getEntityWorld().data != world.data || !world.isRegionLoaded(signalPos, signalPos) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(signalPos.data)) > 12 || !world.canPlayerModifyAt(editor, signalPos) ||
				SignalJunctions.heldBrush(editor) == null) return null;
		final BlockEntity entity = world.getBlockEntity(signalPos);
		if (entity == null || !(entity.data instanceof ConfigurableSignalEntity)) return null;
		final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
		return signal.isRemoved2() || back && !signal.isDoubleSided ? null : signal;
	}

	private static void unavailable(ServerPlayerEntity player) {
		player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_junction_unavailable").data), false);
	}
}
