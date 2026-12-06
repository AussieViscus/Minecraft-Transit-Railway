package org.mtr.mod.screen;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.item.ItemSignalModifier;
import org.mtr.mod.packet.PacketLinkSignalJunction;
import org.mtr.mod.packet.PacketUpdateSignalAppearance;

import javax.annotation.Nullable;
import java.util.Objects;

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
	private ButtonWidgetExtension linkButton, localButton;
	@Nullable
	private BlockPos linkedJunction, brushJunction;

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
		final int formWidth = 4 * column - 2;
		final int buttonY = top() + SQUARE_SIZE * 2;
		linkButton = addButton(left, buttonY, formWidth - column, linkLabel(), () -> {
			if (brushJunction != null) setSource(brushJunction);
		});
		localButton = addButton(left + formWidth - column + 2, buttonY, column - 2, TextHelper.translatable("gui.mtr.signal_use_local_track"), () -> setSource(null));
		refreshSource();
		final int y = buttonY + ROW;
		final MutableText defaultLabel = TextHelper.translatable("gui.mtr.signal_face_default");
		addButton(left, y, 4 * column - 2, defaultLabel, () -> openProfile(SignalProfiles.DEFAULT_ROUTE, defaultLabel));
		for (int index = 0; index < DYE_NAMES.length; index++) {
			final int color = ItemSignalModifier.COLORS[index];
			final MutableText name = dyeName(index);
			final MutableText label = profiles.hasOverride(color) ? TextHelper.literal(name.getString() + " *") : name;
			addButton(left + column * (index % 4), y + ROW * (1 + index / 4), column - 2, label, () -> openProfile(color, name));
		}
		addButton(left, y + ROW * 5 + SQUARE_SIZE, 4 * column - 2, TextHelper.translatable("gui.done"), this::onClose2);
	}

	static MutableText dyeName(int index) {
		return TextHelper.translatable("color.minecraft." + DYE_NAMES[index]);
	}

	private ButtonWidgetExtension addButton(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x, y, width, SQUARE_SIZE, label, value -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private void setSource(@Nullable BlockPos junction) {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketLinkSignalJunction(pos, back, junction));
	}

	private MutableText linkLabel() {
		return brushJunction == null ? TextHelper.translatable("gui.mtr.signal_no_brush_junction") :
				TextHelper.translatable("gui.mtr.signal_link_brush_junction", brushJunction.getX(), brushJunction.getY(), brushJunction.getZ());
	}

	private void refreshSource() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld world = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		final BlockEntity entity = world == null ? null : world.getBlockEntity(pos);
		final ConfigurableSignalEntity signal = entity != null && entity.data instanceof ConfigurableSignalEntity ? (ConfigurableSignalEntity) entity.data : null;
		final boolean hasFace = signal != null && (!back || signal.isDoubleSided);
		linkedJunction = hasFace ? signal.getRouteJunction(back) : null;
		final ItemStack brush = player == null ? null : SignalJunctions.heldBrush(new PlayerEntity(player.data));
		final BlockPos remembered = brush == null || world == null ? null : SignalJunctions.remembered(brush, new World(world.data));
		if (!Objects.equals(remembered, brushJunction)) {
			brushJunction = remembered;
			linkButton.setMessage2(new Text(linkLabel().data));
		}
		linkButton.active = hasFace && remembered != null && !remembered.equals(linkedJunction);
		localButton.active = brush != null && linkedJunction != null;
	}

	@Override
	public void tick2() {
		refreshSource();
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
		graphics.drawCenteredText(TextHelper.translatable(linkedJunction == null ? "gui.mtr.signal_choose_path" : "gui.mtr.signal_choose_exit", faceLabel.getString()), width / 2, top() + TEXT_PADDING, ARGB_WHITE);
		final MutableText source = linkedJunction == null ? TextHelper.translatable("gui.mtr.signal_source_local") :
				TextHelper.translatable("gui.mtr.signal_source_junction", linkedJunction.getX(), linkedJunction.getY(), linkedJunction.getZ());
		graphics.drawCenteredText(source, width / 2, top() + SQUARE_SIZE + TEXT_PADDING, ARGB_WHITE);
		graphics.drawCenteredText(TextHelper.translatable("gui.mtr.signal_path_legend"), width / 2, top() + SQUARE_SIZE * 2 + ROW * 6 + TEXT_PADDING, ARGB_WHITE);
	}

	private int top() {
		return Math.max(0, (height - ROW * 6 - SQUARE_SIZE * 4) / 2);
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
