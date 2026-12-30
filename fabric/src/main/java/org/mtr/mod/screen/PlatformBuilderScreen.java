package org.mtr.mod.screen;

import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.packet.PacketPlatformBuilder;
import org.mtr.mod.structure.PlatformSettings;
import org.mtr.mod.structure.PlatformSettings.Finish;
import org.mtr.mod.structure.PlatformSettings.Screens;

import static org.mtr.mod.item.ItemPlatformBuilder.label;
import static org.mtr.mod.item.ItemPlatformBuilder.text;

public final class PlatformBuilderScreen extends MTRScreenBase implements IGui {
	private static final int AQUA = 0xFF70E4E8, GOLD = 0xFFFFBD47, LABEL = 0xFFD1DFE8, INK = 0xFF0C1722;
	private final boolean offHand;
	private boolean single;
	private Finish finish;
	private Screens screens;
	private int left, top, right, split;

	public static void open(boolean offHand, PlatformSettings settings) {
		MinecraftClient.getInstance().openScreen(new Screen(new PlatformBuilderScreen(offHand, settings)));
	}

	private PlatformBuilderScreen(boolean offHand, PlatformSettings settings) {
		this.offHand = offHand;
		single = settings.singleSided;
		finish = settings.finish;
		screens = settings.screens;
	}

	@Override
	protected void init2() {
		super.init2();
		left = Math.max(4, (width - 352) / 2);
		top = (height - 202) / 2;
		right = width - left;
		split = left + (right - left) * 43 / 100;
		final int w = split - left - 20;
		addChild(new ClickableWidget(new ButtonWidgetExtension(left + 10, top + 41, w, 20, text(single ? "single" : "island"), button -> {
			single = !single;
			button.setMessage(new Text(text(single ? "single" : "island").data));
		})));
		final ButtonWidgetExtension screenButton = new ButtonWidgetExtension(left + 10, top + 121, w, 20, label(screens), button -> {
			screens = Screens.values()[(screens.ordinal() + 1) % Screens.values().length];
			button.setMessage(new Text(label(screens).data));
		});
		addChild(new ClickableWidget(new ButtonWidgetExtension(left + 10, top + 81, w, 20, label(finish), button -> {
			finish = Finish.values()[(finish.ordinal() + 1) % Finish.values().length];
			screens = finish == Finish.METRO_TUNNEL ? Screens.RIGHT : Screens.NONE;
			button.setMessage(new Text(label(finish).data));
			screenButton.setMessage2(new Text(label(screens).data));
		})));
		addChild(new ClickableWidget(screenButton));
		addChild(new ClickableWidget(new ButtonWidgetExtension(left + 10, top + 172, right - left - 20, 20, text("apply"), button -> {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketPlatformBuilder(offHand, new PlatformSettings(single, finish, screens)));
			onClose2();
		})));
	}

	@Override
	public void render(GraphicsHolder g, int mouseX, int mouseY, float delta) {
		renderBackground(g);
		final GuiDrawing draw = new GuiDrawing(g);
		draw.beginDrawingRectangle();
		draw.drawRectangle(left, top, right, top + 202, 0xF511202E);
		draw.drawRectangle(left, top, right, top + 2, AQUA);
		draw.drawRectangle(split, top + 27, right - 10, top + 118, INK);
		final int x1 = split + 15, x2 = right - 25;
		draw.drawRectangle(x1, top + 51, x2, top + 94, finish == Finish.METRO_TUNNEL ? 0xFFC7C4BC : 0xFF515560);
		row(draw, x1, x2, top + 51, 1);
		if (!single) row(draw, x1, x2, top + 94, -1);
		draw.drawRectangle(x1, top + 51, x1 + 13, top + 64, AQUA);
		draw.drawRectangle(x2 - 13, top + 81, x2, top + 94, GOLD);
		draw.finishDrawingRectangle();
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredText(text("title"), width / 2, top + 10, ARGB_WHITE);
		g.drawCenteredText("1", x1 + 6, top + 54, INK);
		g.drawCenteredText("2", x2 - 7, top + 84, INK);
		final String[] keys = {"type", "finish", "screens"};
		for (int i = 0; i < keys.length; i++) {
			SignalPathText.line(g, text(keys[i]).getString(), (left + split) / 2, top + 29 + 40 * i, split - left - 16, LABEL);
		}
		SignalPathText.line(g, text(single ? "single_hint" : "island_hint").getString(), (x1 + x2) / 2, top + 124, x2 - x1 + 26, AQUA);
		SignalPathText.line(g, text("height").getString(), (x1 + x2) / 2, top + 137, x2 - x1 + 26, LABEL);
		SignalPathText.line(g, text(screens == Screens.NONE ? "offset" : "direction").getString(), width / 2, top + 154, right - left - 18, GOLD);
	}

	private void row(GuiDrawing draw, int x1, int x2, int y, int sign) {
		final int track = y - sign * 13;
		for (int x = x1 - 4; x <= x2 + 5; x += 8) draw.drawRectangle(x, track - 7, x + 3, track + 7, 0xFF526171);
		for (int z : new int[]{track - 4, track + 4}) draw.drawRectangle(x1 - 9, z - 1, x2 + 9, z + 1, 0xFFB2C2CE);
		final int edge = sign == 1 ? y : y - 8;
		draw.drawRectangle(x1, edge, x2, edge + 8, 0xFFDFE2DB);
		if (screens == Screens.NONE) {
			final int band = edge + (sign == 1 ? 3 : 0);
			draw.drawRectangle(x1, band, x2, band + 5, finish == Finish.METRO_TUNNEL ? 0xFF6E7477 : 0xFFE36734);
			final int stripe = finish == Finish.REGIONAL ? band + (sign == 1 ? 0 : 4) : band + 2;
			draw.drawRectangle(x1, stripe, x2, stripe + 1, GOLD);
		} else {
			draw.drawRectangle(x1, edge + 2, x2, edge + 6, 0xFF303D4B);
			for (int x = x1 + 20; x < x2 - 12; x += 30) draw.drawRectangle(x, edge + 3, x + 11, edge + 5, AQUA);
			final int direction = screens == Screens.RIGHT ? sign : -sign;
			final int tip = (x1 + x2) / 2 + direction * 10;
			final int tail = tip - direction * 19;
			draw.drawRectangle(Math.min(tip, tail), track - 1, Math.max(tip, tail), track + 1, GOLD);
			for (int i = 0; i < 5; i++) draw.drawRectangle(tip - i * direction, track - i, tip - i * direction + 1, track + i + 1, GOLD);
		}
	}
}
