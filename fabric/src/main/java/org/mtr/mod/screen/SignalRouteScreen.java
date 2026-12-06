package org.mtr.mod.screen;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.item.ItemSignalModifier;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import javax.annotation.Nullable;

final class SignalRouteScreen extends MTRScreenBase implements IGui {

	// Same dye order as the rail connector items.
	private static final String[] DYE_NAMES = {
			"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
			"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"
	};
	private static final int ROW = SQUARE_SIZE + 2;
	private final BlockPos pos;
	private final boolean back;
	private final SignalProfiles profiles;
	private final MutableText faceLabel;

	SignalRouteScreen(SignalColorScreen parent, BlockPos pos, boolean back, SignalProfiles profiles, MutableText faceLabel) {
		super(parent);
		this.pos = pos;
		this.back = back;
		this.profiles = profiles;
		this.faceLabel = faceLabel;
	}

	@Override
	protected void init2() {
		super.init2();
		final int column = Math.min(105, (width - TEXT_PADDING * 2) / 4);
		final int left = (width - 4 * column) / 2;
		final int y = top() + SQUARE_SIZE;
		final MutableText defaultLabel = TextHelper.translatable("gui.mtr.signal_face_default");
		addButton(left, y, 4 * column - 2, defaultLabel, () -> openProfile(SignalProfiles.DEFAULT_ROUTE, defaultLabel));
		for (int index = 0; index < DYE_NAMES.length; index++) {
			final int color = ItemSignalModifier.COLORS[index];
			final MutableText name = TextHelper.translatable("color.minecraft." + DYE_NAMES[index]);
			final MutableText label = profiles.hasOverride(color) ? TextHelper.literal(name.getString() + " *") : name;
			addButton(left + column * (index % 4), y + ROW * (1 + index / 4), column - 2, label, () -> openProfile(color, name));
		}
		addButton(left, y + ROW * 5 + SQUARE_SIZE, 4 * column - 2, TextHelper.translatable("gui.done"), this::onClose2);
	}

	private void addButton(int x, int y, int width, MutableText label, Runnable action) {
		addChild(new ClickableWidget(new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, button -> action.run())));
	}

	private void openProfile(int color, MutableText label) {
		final SignalAppearance appearance = profiles.get(color);
		final MutableText title = TextHelper.translatable("gui.mtr.signal_profile_title", faceLabel.getString(), label.getString());
		MinecraftClient.getInstance().openScreen(new Screen(new SignalAppearanceScreen(this, pos, back, color, title, appearance, saved -> save(color, saved))));
	}

	private void save(int color, @Nullable SignalAppearance appearance) {
		if (appearance == null && !profiles.hasOverride(color)) return;
		if (appearance == profiles.get(color) && (color == SignalProfiles.DEFAULT_ROUTE || profiles.hasOverride(color))) return;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(appearance == null
				? PacketUpdateSignalAppearance.remove(pos, back, color, profiles.get(color).layout)
				: new PacketUpdateSignalAppearance(pos, back, color, appearance));
		profiles.set(color, appearance);
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_choose_path", faceLabel.getString()), width / 2, top() + TEXT_PADDING, ARGB_WHITE);
		graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_path_legend"), width / 2, top() + SQUARE_SIZE + ROW * 5 + TEXT_PADDING, ARGB_WHITE);
	}

	private int top() {
		return Math.max(0, (height - ROW * 5 - SQUARE_SIZE * 3) / 2);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
