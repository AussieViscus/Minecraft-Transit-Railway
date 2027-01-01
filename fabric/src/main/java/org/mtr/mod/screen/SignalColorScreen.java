package org.mtr.mod.screen;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalNodeConnection;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemSignalModifier;
import org.mtr.mod.packet.PacketSetSignalNode;
import org.mtr.mod.packet.PacketUpdateSignalConfig;
import org.mtr.mod.render.RenderSignalBase;

import javax.annotation.Nullable;
import java.util.Objects;

public class SignalColorScreen extends MTRScreenBase implements IGui {

	private final CheckboxWidgetExtension checkBoxAcceptRedstone;
	private final CheckboxWidgetExtension checkBoxOutputRedstone;
	@Nullable private final CheckboxWidgetExtension checkBoxStopWithoutPath;
	private final CheckboxWidgetExtension checkBoxSelectAll;
	private final CheckboxWidgetExtension[] checkBoxes = new CheckboxWidgetExtension[ItemSignalModifier.COLORS.length];
	private final BlockPos blockPos;
	private final IntAVLTreeSet signalColors;
	private final IntAVLTreeSet detectedColors = new IntAVLTreeSet();
	private final boolean isBackSide;
	private final ButtonWidgetExtension editLamps;
	private final ButtonWidgetExtension detection;
	private final ButtonWidgetExtension connect, automatic;
	@Nullable private BlockPos override, connected, selected;
	private boolean inRange, available;
	private int left, top, formWidth, gridTop, ticks;
	private boolean showFilter;
	private final String dimension;
	private final BlockSignalBase.BlockEntityBase signal;
	private int original;
	private final MutableText faceLabel;

	public SignalColorScreen(BlockPos blockPos, BlockSignalBase.BlockEntityBase blockEntity, boolean back) {
		super();
		this.blockPos = blockPos;
		signal = blockEntity;
		isBackSide = blockEntity.isDoubleSided && back;
		faceLabel = TextHelper.translatable(isBackSide ? "gui.mtr.signal_back_face" : "gui.mtr.signal_front_face");
		signalColors = new IntAVLTreeSet(blockEntity.getSignalColors(isBackSide));

		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		dimension = clientWorld == null ? "" : Init.getWorldId(new World(clientWorld.data));
		connect = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_node_connect"), button -> {
			if (selected != null) setNode(selected);
		});
		automatic = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_node_reset"), button -> setNode(null));

		if (blockEntity instanceof ConfigurableSignalEntity) {
			final ConfigurableSignalEntity light = (ConfigurableSignalEntity) blockEntity;
			checkBoxStopWithoutPath = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_stop_without_path"), true, checked -> {});
			checkBoxStopWithoutPath.setChecked(light.getStopWithoutPath(isBackSide));
			editLamps = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_EDIT_SIGNAL_LAMPS.getMutableText(), button -> {
				// The server resolves local paths with this face's filter, including edits made just now.
				applyFilter();
				minecraftClient.openScreen(new Screen(new SignalRouteScreen(this, blockPos, isBackSide, light.getProfiles(isBackSide).copy(), faceLabel)));
			});
			detection = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, "", button -> {
				showFilter = !showFilter;
				setButtons();
			});
		} else {
			checkBoxStopWithoutPath = null;
			editLamps = null;
			detection = null;
			showFilter = true;
		}

		checkBoxAcceptRedstone = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> toggleRedstoneCheckboxes1());
		checkBoxAcceptRedstone.setMessage2(new Text(TextHelper.literal(TranslationProvider.GUI_MTR_ACCEPT_REDSTONE.getString() + " (BETA)").data));
		checkBoxAcceptRedstone.setChecked(blockEntity.getAcceptRedstone());

		checkBoxOutputRedstone = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> toggleRedstoneCheckboxes2());
		checkBoxOutputRedstone.setMessage2(new Text(TextHelper.literal(TranslationProvider.GUI_MTR_OUTPUT_REDSTONE.getString() + " (BETA)").data));
		checkBoxOutputRedstone.setChecked(blockEntity.getOutputRedstone());
		original = settings();

		checkBoxSelectAll = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> {
			if (checked) {
				signalColors.clear();
			} else if (signalColors.isEmpty()) {
				signalColors.add(ItemSignalModifier.COLORS[0]);
			}
			setButtons();
		});
		checkBoxSelectAll.setMessage2(TranslationProvider.GUI_MTR_SELECT_ALL.getText());

		for (int i = 0; i < ItemSignalModifier.COLORS.length; i++) {
			final int color = ItemSignalModifier.COLORS[i];
			checkBoxes[i] = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, false, checked -> {
				if (checked) {
					signalColors.add(color);
				} else {
					signalColors.remove(color);
				}
				setButtons();
			});
		}
	}

	@Override
	protected void init2() {
		super.init2();

		formWidth = Math.min(360, width - 2 * TEXT_PADDING);
		left = (width - formWidth) / 2;
		top = Math.max(0, (height - 240) / 2);
		final int half = formWidth / 2;
		IDrawing.setPositionAndWidth(connect, left, top + 43, half - 1);
		IDrawing.setPositionAndWidth(automatic, left + half + 1, top + 43, half - 1);
		addChild(new ClickableWidget(connect));
		addChild(new ClickableWidget(automatic));

		final int redstoneY = top + (editLamps == null ? 67 : 110);
		gridTop = redstoneY + 46;
		if (editLamps != null) {
			IDrawing.setPositionAndWidth(editLamps, left, top + 67, formWidth);
			IDrawing.setPositionAndWidth(detection, left, gridTop - 24, formWidth);
			addChild(new ClickableWidget(editLamps));
			addChild(new ClickableWidget(detection));
			IDrawing.setPositionAndWidth(checkBoxStopWithoutPath, left, top + 89, formWidth);
			addChild(new ClickableWidget(checkBoxStopWithoutPath));
		}
		IDrawing.setPositionAndWidth(checkBoxAcceptRedstone, left, redstoneY, half - 1);
		IDrawing.setPositionAndWidth(checkBoxOutputRedstone, left + half + 1, redstoneY, half - 1);
		IDrawing.setPositionAndWidth(checkBoxSelectAll, left, gridTop, formWidth - 8 * SQUARE_SIZE);
		iterateGrid((x, y, index) -> {
			IDrawing.setPositionAndWidth(checkBoxes[index], gridLeft() + x * SQUARE_SIZE * 2, gridTop + y * SQUARE_SIZE, SQUARE_SIZE * 2);
			addChild(new ClickableWidget(checkBoxes[index]));
		});

		addChild(new ClickableWidget(checkBoxAcceptRedstone));
		addChild(new ClickableWidget(checkBoxOutputRedstone));
		addChild(new ClickableWidget(checkBoxSelectAll));
		setButtons();
		refreshConnection();
	}

	private int gridLeft() {
		return left + formWidth - 8 * SQUARE_SIZE;
	}

	private void setNode(@Nullable BlockPos node) {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketSetSignalNode(blockPos, isBackSide, dimension, signal.getEditToken(), override, node));
	}

	@Override
	public void tick2() {
		refreshConnection();
	}

	private void refreshConnection() {
		final MinecraftClient client = MinecraftClient.getInstance();
		final ClientWorld current = client.getWorldMapped();
		final ClientPlayerEntity player = client.getPlayerMapped();
		final ItemStack brush = player == null ? null : SignalJunctions.heldBrush(new PlayerEntity(player.data));
		if (current == null || brush == null || signal.isRemoved2() || player.getBlockPos().getManhattanDistance(new Vector3i(blockPos.data)) > 12 ||
				!dimension.equals(Init.getWorldId(new World(current.data)))) {
			client.openScreen(null);
			return;
		}
		final World world = new World(current.data);
		override = signal.getNodeOverride(isBackSide);
		selected = SignalNodeConnection.selected(brush.getTag(), dimension);
		inRange = selected != null && SignalNodeConnection.inRange(blockPos, selected);
		available = inRange && SignalNodeConnection.available(world, selected);
		connect.active = signal.getEditToken() != 0 && available && !selected.equals(override);
		automatic.active = signal.getEditToken() != 0 && override != null;

		final float angle = signal.angle(world);
		final BlockPos node = signal.getRenderNodes(world, angle)[isBackSide ? 1 : 0];
		if (!Objects.equals(connected, node) || ticks++ % 10 == 0) {
			connected = node;
			detectedColors.clear();
			if (node != null) detectedColors.addAll(RenderSignalBase.getAspectAtNode(node, angle + (isBackSide ? 270 : 90)).detectedColors);
		}
	}

	private static String nodeLabel(String key, BlockPos node) {
		return TextHelper.translatable("gui.mtr.signal_node_" + key, node.getX(), node.getY(), node.getZ()).getString();
	}

	private void drawConnection(GraphicsHolder graphics) {
		final String current = override != null ? nodeLabel(connected == null ? "missing" : "fixed", override) :
				connected == null ? TextHelper.translatable("gui.mtr.signal_node_none").getString() : nodeLabel("auto", connected);
		final String brush = selected == null ? TextHelper.translatable("gui.mtr.signal_node_hint").getString() :
				!inRange ? TextHelper.translatable("gui.mtr.signal_node_range", SignalNodeConnection.LIMIT, SignalNodeConnection.LIMIT).getString() :
						nodeLabel(available ? "brush" : "missing_brush", selected);
		SignalPathText.line(graphics, current, width / 2, top + 17, formWidth, connected == null ? 0xFFFFCF69 : ARGB_WHITE);
		SignalPathText.line(graphics, brush, width / 2, top + 30, formWidth, selected == null ? ARGB_LIGHT_GRAY : available ? 0xFF96D9FF : 0xFFFFCF69);
	}

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		renderBackground(graphicsHolder);
		super.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.drawCenteredText(faceLabel, width / 2, top + 4, ARGB_WHITE);
		drawConnection(graphicsHolder);
		if (editLamps == null || !showFilter) {
			SignalPathText.line(graphicsHolder, TextHelper.translatable(editLamps == null ? "gui.mtr.signal_local_colours" : "gui.mtr.signal_paths_filter").getString(),
					width / 2, gridTop + (editLamps == null ? -16 : 2), formWidth, ARGB_LIGHT_GRAY);
		}
		if (!showFilter) return;

		final GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
		guiDrawing.beginDrawingRectangle();
		iterateGrid((x, y, index) -> {
			final int color = ItemSignalModifier.COLORS[index];
			final int left = gridLeft() + SQUARE_SIZE + x * SQUARE_SIZE * 2;
			final int top = gridTop + y * SQUARE_SIZE;
			guiDrawing.drawRectangle(left, top, left + SQUARE_SIZE / (detectedColors.contains(color) ? 1 : 8F), top + SQUARE_SIZE, color | ARGB_BLACK);
		});
		guiDrawing.finishDrawingRectangle();
	}

	@Override
	public void onClose2() {
		applyFilter();
		super.onClose2();
	}

	private int settings() {
		return PacketUpdateSignalConfig.settings(checkBoxAcceptRedstone.isChecked2(), checkBoxOutputRedstone.isChecked2(), signalColors,
				checkBoxStopWithoutPath != null && checkBoxStopWithoutPath.isChecked2());
	}

	private void applyFilter() {
		final int updated = settings();
		if (updated == original) return;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateSignalConfig(blockPos, isBackSide, dimension, signal.getEditToken(), original, updated));
		original = updated;
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	private void setButtons() {
		if (detection != null) {
			final MutableText label = signalColors.isEmpty() ? TextHelper.translatable("gui.mtr.signal_paths_filter_all") :
					TextHelper.translatable("gui.mtr.signal_paths_filter_count", signalColors.size());
			detection.setMessage2(new Text(TextHelper.literal((showFilter ? "− " : "+ ") + label.getString()).data));
		}
		checkBoxSelectAll.visible = showFilter;
		for (int i = 0; i < ItemSignalModifier.COLORS.length; i++) {
			checkBoxes[i].visible = showFilter;
			setChecked(checkBoxes[i], signalColors.contains(ItemSignalModifier.COLORS[i]));
		}
		setChecked(checkBoxSelectAll, signalColors.isEmpty());
	}

	private void toggleRedstoneCheckboxes1() {
		if (checkBoxAcceptRedstone.isChecked2()) {
			setChecked(checkBoxOutputRedstone, false);
		}
	}

	private void toggleRedstoneCheckboxes2() {
		if (checkBoxOutputRedstone.isChecked2()) {
			setChecked(checkBoxAcceptRedstone, false);
		}
	}

	private static void setChecked(CheckboxWidgetExtension checkboxWidgetExtension, boolean checked) {
		if (checkboxWidgetExtension.isChecked2() != checked) {
			checkboxWidgetExtension.setChecked(checked);
		}
	}

	private static void iterateGrid(GridConsumer gridConsumer) {
		for (int i = 0; i < ItemSignalModifier.COLORS.length; i++) {
			gridConsumer.accept(i % 4, i / 4, i);
		}
	}

	@FunctionalInterface
	private interface GridConsumer {
		void accept(int x, int y, int index);
	}
}
