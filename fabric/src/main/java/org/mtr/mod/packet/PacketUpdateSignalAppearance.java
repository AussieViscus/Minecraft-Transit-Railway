package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalBrush;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.generated.lang.TranslationProvider;

import javax.annotation.Nullable;
import java.util.Arrays;

public class PacketUpdateSignalAppearance extends PacketHandler {

	// A legacy two-lamp palette starts with its first RGB value (or -1 for unlit).
	private static final int THREE_LAMP_DEFAULTS = -2;
	private static final int THREE_LAMP_COLORS = -3;
	private static final int FOUR_LAMP_DEFAULTS = -4;
	private static final int FOUR_LAMP_COLORS = -5;
	private static final int VR_CAUTION_DEFAULTS = -6;
	private static final int VR_CAUTION_COLORS = -7;
	private static final int FACE_PROFILE = -8;
	private static final int CHECKED_PROFILE = -9;
	private static final int REMOVE = 0, DEFAULTS = 1, CUSTOM = 2;

	private final BlockPos pos;
	private final boolean scoped, back;
	protected final int routeColor;
	@Nullable
	private final Layout layout;
	@Nullable
	private final SignalAppearance appearance;
	private final boolean remove;
	private final long token;
	private final boolean expectedOverride;
	@Nullable private final SignalAppearance expected;

	public PacketUpdateSignalAppearance(BlockPos pos, SignalAppearance appearance) {
		this(pos, false, SignalProfiles.DEFAULT_ROUTE, appearance.layout, appearance, appearance.layout == Layout.VR_INDICATOR || appearance.layout == Layout.VR_SMALL_LOWER);
	}

	public PacketUpdateSignalAppearance(BlockPos pos, boolean back, int routeColor, SignalAppearance appearance) {
		this(pos, back, routeColor, appearance.layout, appearance, true);
	}

	private PacketUpdateSignalAppearance(BlockPos pos, boolean back, int routeColor, Layout layout, @Nullable SignalAppearance appearance, boolean scoped) {
		this(pos, back, routeColor, layout, appearance, scoped, 0, false, null);
	}

	private PacketUpdateSignalAppearance(BlockPos pos, boolean back, int routeColor, Layout layout, @Nullable SignalAppearance appearance, boolean scoped,
										 long token, boolean expectedOverride, @Nullable SignalAppearance expected) {
		this.pos = pos;
		this.back = back;
		this.routeColor = routeColor;
		this.layout = layout;
		this.appearance = appearance;
		this.scoped = scoped;
		this.token = token;
		this.expectedOverride = expectedOverride;
		this.expected = expected;
		remove = appearance == null;
	}

	public static PacketUpdateSignalAppearance edit(BlockPos pos, boolean back, int routeColor, SignalProfiles original, @Nullable SignalAppearance edited, long token) {
		final SignalAppearance before = original.get(routeColor);
		if (edited != null && edited.layout != before.layout) throw new IllegalArgumentException("Incompatible layout");
		return new PacketUpdateSignalAppearance(pos, back, routeColor, before.layout, edited, true, token, original.hasOverride(routeColor), before);
	}

	public static PacketUpdateSignalAppearance remove(BlockPos pos, boolean back, int routeColor, Layout layout) {
		return new PacketUpdateSignalAppearance(pos, back, routeColor, layout, null, true);
	}

	public PacketUpdateSignalAppearance(PacketBufferReceiver buffer) {
		pos = BlockPos.fromLong(buffer.readLong());
		final boolean customized = buffer.readBoolean();
		final int marker = customized ? buffer.readInt() : 0;
		scoped = marker == FACE_PROFILE || marker == CHECKED_PROFILE;
		token = marker == CHECKED_PROFILE ? buffer.readLong() : 0;
		expectedOverride = marker == CHECKED_PROFILE && buffer.readBoolean();
		if (scoped) {
			back = buffer.readBoolean();
			routeColor = buffer.readInt();
			final int type = buffer.readInt();
			layout = type >= 0 && type < Layout.values().length ? Layout.values()[type] : null;
			if (marker == CHECKED_PROFILE && layout != null && buffer.readBoolean()) {
				final int[] previous = new int[buffer.readBoolean() ? layout.encodedSize() : 0];
				for (int i = 0; i < previous.length; i++) previous[i] = buffer.readInt();
				expected = layout.decode(previous);
			} else expected = null;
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
			expected = null;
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
			buffer.writeInt(token == 0 ? FACE_PROFILE : CHECKED_PROFILE);
			if (token != 0) {
				buffer.writeLong(token);
				buffer.writeBoolean(expectedOverride);
			}
			buffer.writeBoolean(back);
			buffer.writeInt(routeColor);
			buffer.writeInt(layout.ordinal());
			if (token != 0) {
				buffer.writeBoolean(expected != null);
				if (expected != null) {
					final int[] data = expected.encode();
					buffer.writeBoolean(data.length > 0);
					for (int value : data) buffer.writeInt(value);
				}
			}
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
		if (player.isSpectator()) return;
		final ConfigurableSignalEntity signal = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
		if (signal == null) return;
		if (current(signal.getEditToken(), signal.getProfiles(back))) apply(player, signal, appearance);
		else {
			player.sendMessage(new Text(TextHelper.translatable("gui.mtr.signal_brush_stale").data), true);
			signal.markDirty2(); // Undo optimistic edits on the client when another builder got there first.
		}
	}

	boolean current(long identity, SignalProfiles profiles) {
		// Older wire formats can still be decoded, but cannot bypass the editor's target checks.
		return token != 0 && token == identity && profiles.get(routeColor).layout == layout &&
				(this instanceof CopyToBrush || expected != null && profiles.hasOverride(routeColor) == expectedOverride &&
						Arrays.equals(expected.encode(), profiles.get(routeColor).encode()));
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

		public CopyToBrush(BlockPos pos, boolean back, int routeColor, SignalAppearance appearance, long token) {
			super(pos, back, routeColor, appearance.layout, appearance, true, token, false, null);
		}

		public CopyToBrush(PacketBufferReceiver buffer) {
			super(buffer);
		}

		@Override
		protected void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, @Nullable SignalAppearance appearance) {
			if (appearance == null) return;
			final ItemStack brush = SignalJunctions.heldBrush(new PlayerEntity(player.data));
			if (brush == null) return;
			SignalBrush.copyPath(brush.getOrCreateTag(), routeColor, appearance);
			player.sendMessage(TranslationProvider.GUI_MTR_COPIED_BRUSH_APPEARANCE.getText(), true);
		}
	}
}
