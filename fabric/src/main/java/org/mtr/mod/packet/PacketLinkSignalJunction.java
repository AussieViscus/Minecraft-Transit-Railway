package org.mtr.mod.packet;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockSignalBase;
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
	private final long token;
	private final int sourceHash;
	@Nullable private final BlockPos expectedApproach;

	public PacketLinkSignalJunction(BlockPos signalPos, boolean back, @Nullable BlockPos junction, @Nullable BlockPos expectedApproach, boolean changeMode, boolean manual, long token, SignalRouteSource expected) {
		this.token = token;
		this.sourceHash = expected.hashCode();
		this.expectedApproach = expectedApproach;
		this.signalPos = signalPos;
		this.back = back;
		this.junction = junction;
		this.changeMode = changeMode;
		this.manual = manual;
	}

	public PacketLinkSignalJunction(PacketBufferReceiver buffer) {
		signalPos = BlockPos.fromLong(buffer.readLong());
		back = buffer.readBoolean();
		junction = buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		changeMode = buffer.readBoolean();
		manual = buffer.readBoolean();
		token = buffer.readLong();
		sourceHash = buffer.readInt();
		expectedApproach = buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(signalPos.asLong());
		buffer.writeBoolean(back);
		buffer.writeBoolean(junction != null);
		if (junction != null) buffer.writeLong(junction.asLong());
		buffer.writeBoolean(changeMode);
		buffer.writeBoolean(manual);
		buffer.writeLong(token);
		buffer.writeInt(sourceHash);
		buffer.writeBoolean(expectedApproach != null);
		if (expectedApproach != null) buffer.writeLong(expectedApproach.asLong());
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final ConfigurableSignalEntity signal = editingSignal(player, world, signalPos, back);
		if (signal == null || signal.getEditToken() != token || signal.getRouteSource(back).hashCode() != sourceHash) return;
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
		if (junction != null && (!junction.equals(SignalJunctions.remembered(brush, world)) ||
				!Objects.equals(expectedApproach, SignalJunctions.rememberedApproach(brush, world)))) return;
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
				if (signal.getRouteSource(back) != source || !signal.isCurrentRouteJunctionEdit(back, generation) || editingSignal(player, world, signalPos, back) != signal) return;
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
		final BlockSignalBase.BlockEntityBase signal = editingPost(player, world, signalPos, back);
		return signal instanceof ConfigurableSignalEntity ? (ConfigurableSignalEntity) signal : null;
	}

	@Nullable
	static BlockSignalBase.BlockEntityBase editingPost(ServerPlayerEntity player, World world, BlockPos signalPos, boolean back) {
		final PlayerEntity editor = new PlayerEntity(player.data);
		if (player.isSpectator() || player.getEntityWorld().data != world.data || !world.isRegionLoaded(signalPos, signalPos) ||
				player.getBlockPos().getManhattanDistance(new Vector3i(signalPos.data)) > 12 || !world.canPlayerModifyAt(editor, signalPos) ||
				SignalJunctions.heldBrush(editor) == null) return null;
		final BlockEntity entity = world.getBlockEntity(signalPos);
		if (entity == null || !(entity.data instanceof BlockSignalBase.BlockEntityBase)) return null;
		final BlockSignalBase.BlockEntityBase signal = (BlockSignalBase.BlockEntityBase) entity.data;
		return signal.isRemoved2() || back && !signal.isDoubleSided ? null : signal;
	}

	private static void unavailable(ServerPlayerEntity player) {
		player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_junction_unavailable").data), false);
	}
}
