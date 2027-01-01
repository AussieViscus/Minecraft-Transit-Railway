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
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalProfiles;

public final class PacketUpdateSignalConfig extends PacketHandler {

	// Fixed-width dye mask and mutually exclusive redstone flags. Zero dyes means all.
	private static final int ACCEPT = 1 << 16, OUTPUT = 1 << 17, STOP_WITHOUT_PATH = 1 << 18;
	private final BlockPos blockPos;
	private final boolean back;
	private final String dimension;
	private final long token;
	private final int expected, updated;

	public PacketUpdateSignalConfig(PacketBufferReceiver buffer) {
		this(BlockPos.fromLong(buffer.readLong()), buffer.readBoolean(), buffer.readString(), buffer.readLong(), buffer.readInt(), buffer.readInt());
	}

	public PacketUpdateSignalConfig(BlockPos blockPos, boolean back, String dimension, long token, int expected, int updated) {
		this.blockPos = blockPos;
		this.back = back;
		this.dimension = dimension;
		this.token = token;
		this.expected = expected;
		this.updated = updated;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(blockPos.asLong());
		buffer.writeBoolean(back);
		buffer.writeString(dimension);
		buffer.writeLong(token);
		buffer.writeInt(expected);
		buffer.writeInt(updated);
	}

	public static int settings(boolean accept, boolean output, IntAVLTreeSet colors) {
		return settings(accept, output, colors, false);
	}

	public static int settings(boolean accept, boolean output, IntAVLTreeSet colors, boolean stopWithoutPath) {
		int result = (accept ? ACCEPT : 0) | (output ? OUTPUT : 0) | (stopWithoutPath ? STOP_WITHOUT_PATH : 0);
		for (int color : colors) {
			final int bit = SignalPaths.bit(color);
			if (bit == 0) return -1;
			result |= bit;
		}
		return result;
	}

	boolean matches(String currentDimension, long currentToken, int current) {
		return token != 0 && token == currentToken && dimension.equals(currentDimension) && expected == current &&
				current >= 0 && (updated & ~(SignalPaths.ALL | ACCEPT | OUTPUT | STOP_WITHOUT_PATH)) == 0 &&
				(updated & (ACCEPT | OUTPUT)) != (ACCEPT | OUTPUT);
	}

	IntAVLTreeSet colors() {
		final IntAVLTreeSet colors = new IntAVLTreeSet();
		for (int dye : SignalProfiles.DYE_COLORS) if ((updated & SignalPaths.bit(dye)) != 0) colors.add(dye);
		return colors;
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		final BlockSignalBase.BlockEntityBase signal = PacketLinkSignalJunction.editingPost(player, world, blockPos, back);
		if (signal == null) return;
		final ConfigurableSignalEntity light = signal instanceof ConfigurableSignalEntity ? (ConfigurableSignalEntity) signal : null;
		final int current = settings(signal.getAcceptRedstone(), signal.getOutputRedstone(), signal.getSignalColors(back), light != null && light.getStopWithoutPath(back));
		if (!matches(Init.getWorldId(world), signal.getEditToken(), current)) {
			player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_brush_stale").data), true);
		} else if (light != null) {
			light.setData((updated & ACCEPT) != 0, (updated & OUTPUT) != 0, colors(), back, (updated & STOP_WITHOUT_PATH) != 0);
		} else if ((updated & STOP_WITHOUT_PATH) == 0) {
			signal.setData((updated & ACCEPT) != 0, (updated & OUTPUT) != 0, colors(), back);
		}
	}
}
