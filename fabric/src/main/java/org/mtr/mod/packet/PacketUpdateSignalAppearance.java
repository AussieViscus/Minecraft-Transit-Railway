package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Items;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemBrush;

import javax.annotation.Nullable;

public class PacketUpdateSignalAppearance extends PacketHandler {

	// A legacy two-lamp palette starts with its first RGB value (or -1 for unlit).
	private static final int THREE_LAMP_DEFAULTS = -2;
	private static final int THREE_LAMP_COLORS = -3;
	private static final int FOUR_LAMP_DEFAULTS = -4;
	private static final int FOUR_LAMP_COLORS = -5;
	private static final int VR_CAUTION_DEFAULTS = -6;
	private static final int VR_CAUTION_COLORS = -7;
	private static final int FACE_PROFILE = -8;
	private static final int REMOVE = 0, DEFAULTS = 1, CUSTOM = 2;

	private final BlockPos pos;
	private final boolean scoped, back;
	protected final int routeColor;
	@Nullable
	private final Layout layout;
	@Nullable
	private final SignalAppearance appearance;
	private final boolean remove;

	public PacketUpdateSignalAppearance(BlockPos pos, SignalAppearance appearance) {
		this(pos, false, SignalProfiles.DEFAULT_ROUTE, appearance.layout, appearance, appearance.layout == Layout.VR_INDICATOR);
	}

	public PacketUpdateSignalAppearance(BlockPos pos, boolean back, int routeColor, SignalAppearance appearance) {
		this(pos, back, routeColor, appearance.layout, appearance, true);
	}

	private PacketUpdateSignalAppearance(BlockPos pos, boolean back, int routeColor, Layout layout, @Nullable SignalAppearance appearance, boolean scoped) {
		this.pos = pos;
		this.back = back;
		this.routeColor = routeColor;
		this.layout = layout;
		this.appearance = appearance;
		this.scoped = scoped;
		remove = appearance == null;
	}

	public static PacketUpdateSignalAppearance remove(BlockPos pos, boolean back, int routeColor, Layout layout) {
		return new PacketUpdateSignalAppearance(pos, back, routeColor, layout, null, true);
	}

	public PacketUpdateSignalAppearance(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		final boolean customized = buffer.readBoolean();
		final int marker = customized ? buffer.readInt() : 0;
		scoped = customized && marker == FACE_PROFILE;
		if (scoped) {
			back = buffer.readBoolean();
			routeColor = buffer.readInt();
			final int type = buffer.readInt();
			layout = type >= 0 && type < Layout.values().length ? Layout.values()[type] : null;
			final int operation = buffer.readInt();
			remove = operation == REMOVE;
			if (layout != null && operation == CUSTOM) {
				final int[] data = new int[layout.encodedSize()];
				for (int i = 0; i < data.length; i++) data[i] = buffer.readInt();
				appearance = layout.decode(data);
			} else {
				appearance = layout != null && operation == DEFAULTS ? layout.defaults : null;
			}
		} else {
			back = false;
			routeColor = SignalProfiles.DEFAULT_ROUTE;
			remove = false;
			appearance = customized ? readLegacyAppearance(buffer, marker) : Layout.TWO.defaults;
			layout = appearance == null ? null : appearance.layout;
		}
	}

	@Nullable
	private static SignalAppearance readLegacyAppearance(PacketBufferReceiver buffer, int firstValue) {
		final Layout layout;
		switch (firstValue) {
			case THREE_LAMP_DEFAULTS: return Layout.THREE.defaults;
			case FOUR_LAMP_DEFAULTS: return Layout.FOUR.defaults;
			case VR_CAUTION_DEFAULTS: return Layout.VR_CAUTION.defaults;
			case THREE_LAMP_COLORS: layout = Layout.THREE; break;
			case FOUR_LAMP_COLORS: layout = Layout.FOUR; break;
			case VR_CAUTION_COLORS: layout = Layout.VR_CAUTION; break;
			default:
				if (firstValue < SignalAppearance.UNLIT || firstValue > 0xFFFFFF) return null;
				layout = Layout.TWO;
		}
		final int[] colors = new int[layout.colorCount()];
		int index = 0;
		if (layout == Layout.TWO) colors[index++] = firstValue;
		while (index < colors.length) colors[index++] = buffer.readInt();
		return layout.decode(colors);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (layout == null || appearance == null && !remove) throw new IllegalStateException("Invalid signal appearance");
		buffer.writeLong(pos.asLong());
		if (scoped) {
			buffer.writeBoolean(true);
			buffer.writeInt(FACE_PROFILE);
			buffer.writeBoolean(back);
			buffer.writeInt(routeColor);
			buffer.writeInt(layout.ordinal());
			buffer.writeInt(remove ? REMOVE : appearance == layout.defaults ? DEFAULTS : CUSTOM);
			if (appearance != null && appearance != layout.defaults) {
				for (int value : appearance.encode()) buffer.writeInt(value);
			}
			return;
		}

		final boolean customized = appearance != layout.defaults;
		buffer.writeBoolean(customized || layout != Layout.TWO);
		if (layout == Layout.THREE) buffer.writeInt(customized ? THREE_LAMP_COLORS : THREE_LAMP_DEFAULTS);
		if (layout == Layout.FOUR) buffer.writeInt(customized ? FOUR_LAMP_COLORS : FOUR_LAMP_DEFAULTS);
		if (layout == Layout.VR_CAUTION) buffer.writeInt(customized ? VR_CAUTION_COLORS : VR_CAUTION_DEFAULTS);
		if (customized) {
			for (int color : appearance.toArray()) buffer.writeInt(color);
		}
	}

	@Override
	public final void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (layout == null || (remove ? routeColor == SignalProfiles.DEFAULT_ROUTE : appearance == null) || !SignalProfiles.isRouteColor(routeColor)) return;
		if (!world.isRegionLoaded(pos, pos) || !player.isHolding(Items.BRUSH.get()) || player.getBlockPos().getManhattanDistance(new Vector3i(pos.data)) > 12) return;
		final BlockEntity entity = world.getBlockEntity(pos);
		if (entity != null && entity.data instanceof ConfigurableSignalEntity) {
			final ConfigurableSignalEntity signal = (ConfigurableSignalEntity) entity.data;
			if ((!back || signal.isDoubleSided) && signal.getProfiles(back).get(SignalProfiles.DEFAULT_ROUTE).layout == layout) apply(player, signal, appearance);
		}
	}

	protected void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, @Nullable SignalAppearance appearance) {
		signal.setAppearance(back, routeColor, appearance);
	}

	public static final class CopyToBrush extends PacketUpdateSignalAppearance {

		public CopyToBrush(BlockPos pos, SignalAppearance appearance) {
			super(pos, appearance);
		}

		public CopyToBrush(BlockPos pos, boolean back, int routeColor, SignalAppearance appearance) {
			super(pos, back, routeColor, appearance);
		}

		public CopyToBrush(PacketBufferReceiver buffer) {
			super(buffer);
		}

		@Override
		protected void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, @Nullable SignalAppearance appearance) {
			if (appearance == null) return;
			final ItemStack mainHand = player.getMainHandStack();
			final ItemStack brush = mainHand.getItem().data instanceof ItemBrush ? mainHand : player.getOffHandStack();
			appearance.copyToBrush(brush.getOrCreateTag(), routeColor);
			player.sendMessage(TranslationProvider.GUI_MTR_COPIED_BRUSH_APPEARANCE.getText(), true);
		}
	}
}
