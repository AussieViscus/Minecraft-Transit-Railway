package org.mtr.mod.screen;

import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.overhead.OverheadSupport.Mode;
import org.mtr.mod.packet.PacketOverheadMode;

import static org.mtr.mod.item.ItemOverheadConnector.text;

/** Rows choose the support arrangement. For pairs, the side chooses
 * which track alongside the selected node is the second track. */
public final class OverheadScreen extends MTRScreenBase implements IGui {

	private final boolean offHand, right;
	private final Mode current;
	private int left, top, span, buttonWidth;
	private static final int ROW = 26;
	private static final int STEEL = 0xFFD1DBE4;
	private static final int AQUA = 0xFF6DE0FF;
	private static final int AMBER = 0xFFFFC354;

	public static void open(boolean offHand, Mode current, boolean right) {
		MinecraftClient.getInstance().openScreen(new Screen(new OverheadScreen(offHand, current, right)));
	}

	private OverheadScreen(boolean offHand, Mode current, boolean right) {
		this.offHand = offHand;
		this.current = current;
		this.right = right;
	}

	@Override
	protected void init2() {
		super.init2();
		span = Math.min(width - 20, 370);
		left = (width - span) / 2;
		top = (height - 208) / 2;
		buttonWidth = Math.min(80, span / 5);
		for (Mode mode : Mode.values()) {
			button(mode, false);
			button(mode, true);
		}
	}

	private int x(boolean onRight) {
		return left + span - (onRight ? buttonWidth : 2 * buttonWidth + 4) - 8;
	}

	private int y(Mode mode) {
		return top + 45 + mode.ordinal() * ROW;
	}

	private void button(Mode mode, boolean onRight) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x(onRight), y(mode), buttonWidth, SQUARE_SIZE, text(onRight ? "right" : "left"), b -> {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketOverheadMode(offHand, mode, onRight));
			onClose2();
		});
		addChild(new ClickableWidget(button));
	}

	@Override
	public void render(GraphicsHolder g, int mouseX, int mouseY, float delta) {
		renderBackground(g);
		final GuiDrawing draw = new GuiDrawing(g);
		draw.beginDrawingRectangle();
		draw.drawRectangle(left, top, left + span, top + 208, 0xED111D29);
		draw.drawRectangle(left, top, left + span, top + 2, AQUA);
		draw.drawRectangle(left + 8, top + 151, left + span - 8, top + 152, 0xFF485E71);
		draw.drawRectangle(x(right), y(current) + 20, x(right) + buttonWidth, y(current) + 22, AMBER);
		for (Mode mode : Mode.values()) {
			final int y = y(mode);
			final boolean selected = mode == current;
			final boolean hovering = mouseY >= y && mouseY < y + 20;
			final boolean preview = hovering && mouseX >= x(false) && mouseX < x(true) + buttonWidth;
			final boolean previewRight = preview ? mouseX >= x(true) : right;
			preview(draw, mode, left + 30, y, previewRight, selected || preview);
		}
		draw.finishDrawingRectangle();
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredText(text("title"), width / 2, top + 10, ARGB_WHITE);
		line(g, "facing", 26, STEEL);
		for (Mode mode : Mode.values()) {
			final int w = x(false) - left - 63;
			SignalPathText.line(g, text(mode.id).getString(), left + 54 + w / 2, y(mode) + 6, w, mode == current ? AMBER : ARGB_WHITE);
		}
		line(g, "side", 159, AQUA);
		line(g, "auto", 173, STEEL);
		line(g, "manual", 187, STEEL);
	}

	private void line(GraphicsHolder g, String key, int y, int color) {
		SignalPathText.line(g, text(key).getString(), width / 2, top + y, span - 14, color);
	}

	private static void preview(GuiDrawing d, Mode mode, int x, int y, boolean right, boolean selected) {
		final int color = selected ? AMBER : STEEL;
		final int direction = right ? 1 : -1;
		final int first = mode == Mode.SINGLE ? x : x - 9 * direction;
		rail(d, first, y, AQUA);
		if (mode != Mode.SINGLE) rail(d, x + 9 * direction, y, 0xFF92A3B1);
		if (mode == Mode.SINGLE) {
			post(d, x + 10 * direction, y, -direction, color);
		} else if (mode == Mode.CENTRE) {
			post(d, x, y, -1, color);
			post(d, x, y, 1, color);
		} else {
			post(d, x - 18, y, 1, color);
			post(d, x + 18, y, -1, color);
			if (mode == Mode.GANTRY) d.drawRectangle(x - 19, y + 1, x + 19, y + 4, color);
		}
	}

	private static void post(GuiDrawing d, int x, int y, int dir, int color) {
		d.drawRectangle(x - 1, y + 3, x + 1, y + 20, color);
		d.drawRectangle(Math.min(x, x + 11 * dir), y + 5, Math.max(x, x + 11 * dir), y + 6, color);
		d.drawRectangle(Math.min(x, x + 9 * dir), y + 9, Math.max(x, x + 9 * dir), y + 10, color);
	}

	private static void rail(GuiDrawing d, int x, int y, int color) {
		d.drawRectangle(x - 5, y + 18, x + 5, y + 19, color);
		d.drawRectangle(x - 4, y + 16, x - 2, y + 18, color);
		d.drawRectangle(x + 2, y + 16, x + 4, y + 18, color);
		d.drawRectangle(x - 1, y + 10, x + 1, y + 12, color);
	}
}
