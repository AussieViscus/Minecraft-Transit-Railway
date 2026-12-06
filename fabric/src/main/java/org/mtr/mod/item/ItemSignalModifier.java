package org.mtr.mod.item;

import org.mtr.core.data.SignalModification;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.packet.PacketUpdateData;

import javax.annotation.Nullable;

public class ItemSignalModifier extends ItemNodeModifierBase {

	private final int color;

	public static final int[] COLORS = SignalProfiles.DYE_COLORS;

	public ItemSignalModifier(boolean isConnector, int color, ItemSettings itemSettings) {
		super(true, false, true, isConnector, itemSettings);
		this.color = color;
	}

	@Override
	protected void onConnect(World world, ItemStack stack, TransportMode transportMode, BlockState stateStart, BlockState stateEnd, BlockPos posStart, BlockPos posEnd, Angle facingStart, Angle facingEnd, @Nullable ServerPlayerEntity serverPlayerEntity) {
		final SignalModification signalModification = new SignalModification(Init.blockPosToPosition(posStart), Init.blockPosToPosition(posEnd), false);
		signalModification.putColorToAdd(color);
		getRail(world, posStart, posEnd, serverPlayerEntity, rail -> PacketUpdateData.sendDirectlyToServerSignalModification(ServerWorld.cast(world), signalModification));
	}

	@Override
	protected void onRemove(World world, BlockPos posStart, BlockPos posEnd, @Nullable ServerPlayerEntity player) {
		final SignalModification signalModification = new SignalModification(Init.blockPosToPosition(posStart), Init.blockPosToPosition(posEnd), false);
		signalModification.putColorToRemove(color);
		PacketUpdateData.sendDirectlyToServerSignalModification(ServerWorld.cast(world), signalModification);
	}
}
