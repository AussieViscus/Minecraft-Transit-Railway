package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Items;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemBrush;

import javax.annotation.Nullable;

public class PacketUpdateSignalAppearance extends PacketHandler {

	// After the legacy "customized" flag, a two-lamp palette starts with its first RGB value (or -1 for unlit).
	private static final int THREE_LAMP_DEFAULTS = -2;
	private static final int THREE_LAMP_COLORS = -3;

	private final BlockPos pos;
	@Nullable
	private final SignalAppearance appearance;

	public PacketUpdateSignalAppearance(BlockPos pos, SignalAppearance appearance) {
		this.pos = pos;
		this.appearance = appearance;
	}

	public PacketUpdateSignalAppearance(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		appearance = readAppearance(buffer);
	}

	@Nullable
	private static SignalAppearance readAppearance(PacketBufferReceiver buffer) {
		if (!buffer.readBoolean()) return SignalAppearance.Layout.TWO.defaults;
		final int firstValue = buffer.readInt();
		if (firstValue == THREE_LAMP_DEFAULTS) return SignalAppearance.Layout.THREE.defaults;
		final boolean threeLamps = firstValue == THREE_LAMP_COLORS;
		if (!threeLamps && (firstValue < SignalAppearance.UNLIT || firstValue > 0xFFFFFF)) return null;
		final SignalAppearance.Layout layout = threeLamps ? SignalAppearance.Layout.THREE : SignalAppearance.Layout.TWO;
		final int[] colors = new int[layout.colorCount()];
		if (!threeLamps) colors[0] = firstValue;
		for (int i = threeLamps ? 0 : 1; i < colors.length; i++) colors[i] = buffer.readInt();
		final SignalAppearance palette = layout.fromArray(colors);
		return palette == layout.defaults ? null : palette;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (appearance == null) throw new IllegalStateException("Invalid signal appearance");
		buffer.writeLong(pos.asLong());
		final boolean customized = appearance != appearance.layout.defaults;
		final boolean threeLamps = appearance.layout == SignalAppearance.Layout.THREE;
		buffer.writeBoolean(customized || threeLamps);
		if (threeLamps) buffer.writeInt(customized ? THREE_LAMP_COLORS : THREE_LAMP_DEFAULTS);
		if (customized) {
			for (int color : appearance.toArray()) buffer.writeInt(color);
		}
	}

	@Override
	public final void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (appearance == null || !world.isRegionLoaded(pos, pos) || !player.isHolding(Items.BRUSH.get()) || player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof ConfigurableSignalEntity) {
			final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
			if (signal.getAppearance().layout == appearance.layout) apply(player, signal, appearance);
		}
	}

	protected void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, SignalAppearance appearance) {
		signal.setAppearance(appearance);
	}

	public static final class CopyToBrush extends PacketUpdateSignalAppearance {

		public CopyToBrush(BlockPos pos, SignalAppearance appearance) {
			super(pos, appearance);
		}

		public CopyToBrush(PacketBufferReceiver buffer) {
			super(buffer);
		}

		@Override
		protected void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, SignalAppearance appearance) {
			final ItemStack mainHand = player.getMainHandStack();
			final ItemStack brush = mainHand.getItem().data instanceof ItemBrush ? mainHand : player.getOffHandStack();
			appearance.copyToBrush(brush.getOrCreateTag());
			player.sendMessage(TranslationProvider.GUI_MTR_COPIED_BRUSH_APPEARANCE.getText(), true);
		}
	}
}
