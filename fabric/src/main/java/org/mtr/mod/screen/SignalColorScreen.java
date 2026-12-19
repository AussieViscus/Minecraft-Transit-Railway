package org.mtr.mod.screen;

import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalProfiles;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.item.ItemSignalModifier;
import org.mtr.mod.packet.PacketUpdateSignalConfig;
import org.mtr.mod.render.RenderSignalBase;

public class SignalColorScreen extends MTRScreenBase implements IGui {

	private final CheckboxWidgetExtension checkBoxAcceptRedstone;
	private final CheckboxWidgetExtension checkBoxOutputRedstone;
	private final CheckboxWidgetExtension checkBoxSelectAll;
	private final CheckboxWidgetExtension[] checkBoxes = new CheckboxWidgetExtension[ItemSignalModifier.COLORS.length];
	private final BlockPos blockPos;
	private final IntAVLTreeSet signalColors;
	private final IntAVLTreeSet detectedColors = new IntAVLTreeSet();
	private final boolean isBackSide;
	private final ButtonWidgetExtension editLamps;
	private final ButtonWidgetExtension detection;
	private boolean showFilter;
	private final IntAVLTreeSet originalColors;
	private boolean originalAcceptRedstone;
	private boolean originalOutputRedstone;
	private final MutableText faceLabel;

	public SignalColorScreen(BlockPos blockPos, BlockSignalBase.BlockEntityBase blockEntity, boolean back) {
		super();
		this.blockPos = blockPos;
		isBackSide = blockEntity.isDoubleSided && back;
		faceLabel = TextHelper.translatable(isBackSide ? "gui.mtr.signal_back_face" : "gui.mtr.signal_front_face");
		signalColors = new IntAVLTreeSet(blockEntity.getSignalColors(isBackSide));

		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final ClientWorld clientWorld = minecraftClient.getWorldMapped();
		if (clientWorld != null) {
			final float angle = BlockSignalBase.getAngle(clientWorld.getBlockState(blockPos));
			final RenderSignalBase.AspectState aspectState = RenderSignalBase.getAspectState(blockPos, angle + (isBackSide ? 180 : 0) + 90);
			if (aspectState != null) detectedColors.addAll(aspectState.detectedColors);
		}

		originalColors = new IntAVLTreeSet(signalColors);
		originalAcceptRedstone = blockEntity.getAcceptRedstone();
		originalOutputRedstone = blockEntity.getOutputRedstone();
		if (blockEntity instanceof ConfigurableSignalEntity) {
			final SignalProfiles profiles = ((ConfigurableSignalEntity) blockEntity).getProfiles(isBackSide).copy();
			editLamps = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_EDIT_SIGNAL_LAMPS.getMutableText(), button -> {
				// The server resolves local paths with this face's filter, including edits made just now.
				applyFilter();
				minecraftClient.openScreen(new Screen(new SignalRouteScreen(this, blockPos, isBackSide, profiles, faceLabel)));
			});
			detection = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, "", button -> {
				showFilter = !showFilter;
				setButtons();
			});
		} else {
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

		final int redstoneY = editLamps == null ? SQUARE_SIZE : SQUARE_SIZE * 2 + 4;
		if (editLamps != null) {
			final int buttonWidth = Math.min(width - SQUARE_SIZE * 2, SQUARE_SIZE * 12);
			IDrawing.setPositionAndWidth(editLamps, SQUARE_SIZE, SQUARE_SIZE, buttonWidth);
			IDrawing.setPositionAndWidth(detection, SQUARE_SIZE, SQUARE_SIZE * 4 + 8, buttonWidth);
			addChild(new ClickableWidget(editLamps));
			addChild(new ClickableWidget(detection));
		}
		IDrawing.setPositionAndWidth(checkBoxAcceptRedstone, SQUARE_SIZE, redstoneY, width - SQUARE_SIZE * 2);
		IDrawing.setPositionAndWidth(checkBoxOutputRedstone, SQUARE_SIZE, redstoneY + SQUARE_SIZE, width - SQUARE_SIZE * 2);
		IDrawing.setPositionAndWidth(checkBoxSelectAll, SQUARE_SIZE, gridTop() - SQUARE_SIZE, width - SQUARE_SIZE * 2);
		iterateGrid((x, y, index) -> {
			IDrawing.setPositionAndWidth(checkBoxes[index], SQUARE_SIZE + x * SQUARE_SIZE * 2, gridTop() + y * SQUARE_SIZE, SQUARE_SIZE * 2);
			addChild(new ClickableWidget(checkBoxes[index]));
		});

		addChild(new ClickableWidget(checkBoxAcceptRedstone));
		addChild(new ClickableWidget(checkBoxOutputRedstone));
		addChild(new ClickableWidget(checkBoxSelectAll));
		setButtons();
	}

	private int gridTop() {
		return editLamps == null ? SQUARE_SIZE * 5 : SQUARE_SIZE * 7 + 8;
	}

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		renderBackground(graphicsHolder);
		super.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.drawText(faceLabel, SQUARE_SIZE, TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		graphicsHolder.drawText(TextHelper.translatable(editLamps == null ? "gui.mtr.signal_local_colours" : "gui.mtr.signal_paths_filter"), SQUARE_SIZE, gridTop() - 2 * SQUARE_SIZE + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		if (!showFilter) return;

		final GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
		guiDrawing.beginDrawingRectangle();
		iterateGrid((x, y, index) -> {
			final int color = ItemSignalModifier.COLORS[index];
			final int left = SQUARE_SIZE * 2 + x * SQUARE_SIZE * 2;
			final int top = gridTop() + y * SQUARE_SIZE;
			guiDrawing.drawRectangle(left, top, left + SQUARE_SIZE / (detectedColors.contains(color) ? 1 : 8F), top + SQUARE_SIZE, color | ARGB_BLACK);
		});
		guiDrawing.finishDrawingRectangle();
	}

	@Override
	public void onClose2() {
		applyFilter();
		super.onClose2();
	}

	private void applyFilter() {
		if (originalAcceptRedstone == checkBoxAcceptRedstone.isChecked2() && originalOutputRedstone == checkBoxOutputRedstone.isChecked2() && originalColors.equals(signalColors)) return;
		originalAcceptRedstone = checkBoxAcceptRedstone.isChecked2();
		originalOutputRedstone = checkBoxOutputRedstone.isChecked2();
		originalColors.clear();
		originalColors.addAll(signalColors);
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateSignalConfig(blockPos, originalAcceptRedstone, originalOutputRedstone, new IntAVLTreeSet(signalColors), isBackSide));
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
