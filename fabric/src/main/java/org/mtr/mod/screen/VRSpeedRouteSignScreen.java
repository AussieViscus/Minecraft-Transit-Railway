package org.mtr.mod.screen;

import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.TextFieldWidgetExtension;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.VRSpeedRouteSignText;
import org.mtr.mod.packet.PacketUpdateVRSpeedRouteSign;
import org.mtr.mod.render.RenderVRSpeedRouteSign;

public final class VRSpeedRouteSignScreen extends MTRScreenBase implements IGui {

	private static final int ROW = SQUARE_SIZE + TEXT_FIELD_PADDING;
	private final BlockPos pos;
	private final MutableText label = TextHelper.translatable("gui.mtr.vr_speed_route_sign_text");
	private final TextFieldWidgetExtension field = new TextFieldWidgetExtension(0, 0, 100, SQUARE_SIZE, label, VRSpeedRouteSignText.MAX_LENGTH, TextCase.UPPER, "[^A-Z0-9]", "");
	private ButtonWidgetExtension done;
	private int top, previewSize;

	public VRSpeedRouteSignScreen(BlockPos pos, String text) {
		this.pos = pos;
		field.setText2(text);
	}

	@Override
	protected void init2() {
		super.init2();
		previewSize = Math.max(48, Math.min(112, height - 5 * ROW));
		top = (height - previewSize - 4 * ROW) / 2;
		final int center = width / 2;
		final int fieldY = top + previewSize + 2 * ROW;
		IDrawing.setPositionAndWidth(field, center - 50, fieldY, 100);
		addChild(new ClickableWidget(field));
		done = new ButtonWidgetExtension(center - 102, fieldY + ROW, 100, SQUARE_SIZE, TextHelper.translatable("gui.done"), button -> save());
		addChild(new ClickableWidget(done));
		addChild(new ClickableWidget(new ButtonWidgetExtension(center + 2, fieldY + ROW, 100, SQUARE_SIZE, TextHelper.translatable("gui.cancel"), button -> onClose2())));
		field.setChangedListener2(text -> done.active = VRSpeedRouteSignText.isValid(text));
		done.active = VRSpeedRouteSignText.isValid(field.getText2());
	}

	private void save() {
		if (!done.active) return;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateVRSpeedRouteSign(pos, field.getText2()));
		onClose2();
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredText(TextHelper.translatable("block.mtr.vr_speed_route_sign"), width / 2, top + TEXT_PADDING, ARGB_WHITE);
		if (done.active) RenderVRSpeedRouteSign.drawPreview(graphics, field.getText2(), (width - previewSize) / 2, top + ROW, previewSize);
		graphics.drawCenteredText(label, width / 2, top + ROW + previewSize + TEXT_PADDING, done.active ? ARGB_WHITE : 0xFFFF7777);
	}

	@Override
	public void tick2() {
		field.tick2();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
