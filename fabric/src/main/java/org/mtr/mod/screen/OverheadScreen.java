package org.mtr.mod.screen;

import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mapping.mapper.TextHelper;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.overhead.OverheadSupport.GantryTracks;
import org.mtr.mod.overhead.OverheadSupport.Mode;
import org.mtr.mod.packet.PacketOverheadMode;

import static org.mtr.mod.item.ItemOverheadConnector.text;

/** The side on a multi-track layout is the outer rail the player clicks. */
public final class OverheadScreen extends MTRScreenBase implements IGui {

	private final boolean offHand, right;
	private final Mode current;
	private GantryTracks tracks;
	private int left, top, span, buttonWidth;
	private static final int ROW = 25, HEIGHT = 224;
	private static final int STEEL = 0xFFD1DBE4;
	private static final int AQUA = 0xFF6DE0FF;
	private static final int AMBER = 0xFFFFC354;

	public static void open(boolean offHand, Mode current, boolean right, GantryTracks tracks) {
		MinecraftClient.getInstance().openScreen(new Screen(new OverheadScreen(offHand, current, right, tracks)));
	}

	private OverheadScreen(boolean offHand, Mode current, boolean right, GantryTracks tracks) {
		this.offHand = offHand;
		this.current = current;
		this.right = right;
		this.tracks = tracks;
	}

	@Override
	protected void init2() {
		super.init2();
		span = Math.min(width - 20, 370);
		left = (width - span) / 2;
		top = (height - HEIGHT) / 2;
		buttonWidth = Math.min(80, span / 5);
		for (Mode mode : Mode.values()) {
			if (mode == Mode.GANTRY) {
				for (GantryTracks choice : GantryTracks.values()) {
					final int x = countX(choice.ordinal());
					addChild(new ClickableWidget(new ButtonWidgetExtension(x, y(mode) - ROW, countX(choice.ordinal() + 1) - x - 3, SQUARE_SIZE,
							choice == GantryTracks.AUTO ? text("detect") : TextHelper.literal(Integer.toString(choice.count)), b -> tracks = choice)));
				}
			}
			button(mode, false);
			button(mode, true);
		}
	}

	private int x(boolean onRight) {
		return left + span - (onRight ? buttonWidth : 2 * buttonWidth + 4) - 8;
	}

	private int y(Mode mode) {
		return top + 41 + (mode.ordinal() + (mode == Mode.GANTRY ? 1 : 0)) * ROW;
	}

	private int countX(int index) {
		// Give the Auto button more room than the three digits.
		return x(false) + (index == 0 ? 0 : 20 + (2 * buttonWidth - 13) * index / 4);
	}

	private void button(Mode mode, boolean onRight) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(x(onRight), y(mode), buttonWidth, SQUARE_SIZE, text(onRight ? "right" : "left"), b -> {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketOverheadMode(offHand, mode, onRight, tracks));
			onClose2();
		});
		addChild(new ClickableWidget(button));
	}

	@Override
	public void render(GraphicsHolder g, int mouseX, int mouseY, float delta) {
		renderBackground(g);
		final GuiDrawing draw = new GuiDrawing(g);
		draw.beginDrawingRectangle();
		draw.drawRectangle(left, top, left + span, top + HEIGHT, 0xED111D29);
		draw.drawRectangle(left, top, left + span, top + 2, AQUA);
		draw.drawRectangle(left + 8, top + 167, left + span - 8, top + 168, 0xFF485E71);
		final int countY = y(Mode.GANTRY) - ROW;
		draw.drawRectangle(countX(tracks.ordinal()), countY + 20, countX(tracks.ordinal() + 1) - 3, countY + 22, AMBER);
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
		final int w = x(false) - left - 63;
		SignalPathText.line(g, text("tracks").getString(), left + 54 + w / 2, countY + 6, w, STEEL);
		for (Mode mode : Mode.values()) {
			SignalPathText.line(g, text(mode.id).getString(), left + 54 + w / 2, y(mode) + 6, w, mode == current ? AMBER : ARGB_WHITE);
		}
		line(g, "side", 175, AQUA);
		line(g, "auto", 189, STEEL);
		line(g, "manual", 203, STEEL);
	}

	private void line(GraphicsHolder g, String key, int y, int color) {
		SignalPathText.line(g, text(key).getString(), width / 2, top + y, span - 14, color);
	}

	private void preview(GuiDrawing d, Mode mode, int x, int y, boolean right, boolean selected) {
		final int color = selected ? AMBER : STEEL;
		final int direction = right ? 1 : -1;
		final int count = mode == Mode.SINGLE ? 1 : mode == Mode.GANTRY ? Math.max(2, tracks.count) : 2;
		final int gap = count == 2 ? 18 : count == 3 ? 12 : 8;
		for (int i = 0; i < count; i++) {
			final int centre = x + ((count - 1) * gap / 2 - i * gap) * direction;
			rail(d, centre, y, count == 4 ? 3 : 5, i == 0 ? AQUA : 0xFF92A3B1);
			if (mode == Mode.GANTRY) {
				d.drawRectangle(centre - 1, y + 4, centre, y + 9, color);
				d.drawRectangle(centre - 2, y + 9, centre + 2, y + 10, color);
			}
		}
		if (mode == Mode.SINGLE) {
			post(d, x + 10 * direction, y, -direction, color);
		} else if (mode == Mode.CENTRE) {
			post(d, x, y, -1, color);
			post(d, x, y, 1, color);
		} else if (mode == Mode.GANTRY) {
			d.drawRectangle(x - 19, y + 1, x + 19, y + 4, color);
			d.drawRectangle(x - 19, y + 4, x - 17, y + 20, color);
			d.drawRectangle(x + 17, y + 4, x + 19, y + 20, color);
		} else {
			post(d, x - 18, y, 1, color);
			post(d, x + 18, y, -1, color);
		}
	}

	private static void post(GuiDrawing d, int x, int y, int dir, int color) {
		d.drawRectangle(x - 1, y + 3, x + 1, y + 20, color);
		d.drawRectangle(Math.min(x, x + 11 * dir), y + 5, Math.max(x, x + 11 * dir), y + 6, color);
		d.drawRectangle(Math.min(x, x + 9 * dir), y + 9, Math.max(x, x + 9 * dir), y + 10, color);
	}

	private static void rail(GuiDrawing d, int x, int y, int radius, int color) {
		final int inset = radius / 2;
		d.drawRectangle(x - radius, y + 18, x + radius, y + 19, color);
		d.drawRectangle(x - radius + 1, y + 16, x - inset, y + 18, color);
		d.drawRectangle(x + inset, y + 16, x + radius - 1, y + 18, color);
		d.drawRectangle(x - 1, y + 10, x + 1, y + 12, color);
	}
}
