package org.mtr.mod.screen;

import org.mtr.core.data.Platform;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockMetroPid;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.IGui;
import org.mtr.mod.packet.PacketUpdateMetroPid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MetroPidScreen extends ScreenExtension implements IGui {
	private final BlockPos pos;
	private final List<Platform> choices = new ArrayList<>();
	private final long[] rows;
	private final ButtonWidgetExtension[] labels;
	private int top;

	public MetroPidScreen(BlockMetroPid.Entity entity) {
		pos = entity.getPos2();
		rows = entity.platforms();
		labels = new ButtonWidgetExtension[rows.length];
		final Station station = InitClient.findStation(pos);
		if (station != null) choices.addAll(station.savedRails);
		else MinecraftClientData.getInstance().platforms.stream().filter(p -> p.closeTo(org.mtr.mod.Init.blockPosToPosition(pos), 128)).forEach(choices::add);
		choices.removeIf(p -> p.getTransportMode() != TransportMode.TRAIN);
		Collections.sort(choices);
	}

	private static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.metro_pid_" + key, args);
	}

	@Override
	protected void init2() {
		super.init2();
		top = Math.max(8, (height - 82 - 26 * rows.length) / 2);
		final int left = width / 2 - 136;
		for (int i = 0; i < rows.length; i++) {
			final int row = i;
			final int y = top + 28 + 26 * i;
			addChild(new ClickableWidget(new ButtonWidgetExtension(left, y, 22, 20, TextHelper.literal("<"), button -> cycle(row, -1))));
			labels[row] = new ButtonWidgetExtension(left + 26, y, 220, 20, label(row), button -> cycle(row, 1));
			addChild(new ClickableWidget(labels[row]));
			addChild(new ClickableWidget(new ButtonWidgetExtension(left + 250, y, 22, 20, TextHelper.literal(">"), button -> cycle(row, 1))));
		}
		addChild(new ClickableWidget(new ButtonWidgetExtension(width / 2 - 80, top + 54 + 26 * rows.length, 160, 20, TextHelper.translatable("gui.done"), button -> onClose2())));
	}

	private MutableText label(int row) {
		final Platform platform = MinecraftClientData.getInstance().platformIdMap.get(rows[row]);
		final String value = rows[row] == 0 ? text("auto").getString() : platform == null ? text("missing").getString() :
				text("platform", platform.getName()).getString() + (platform.area == null ? "" : " · " + platform.area.getName().split("\\|", -1)[0]);
		final String label = rows.length == 1 ? value : text("row", row + 1, value).getString();
		return TextHelper.literal(IDrawing.fitName(label, 210));
	}

	private void cycle(int row, int direction) {
		int index = 0;
		for (int i = 0; i < choices.size(); i++) if (choices.get(i).getId() == rows[row]) index = i + 1;
		index = Math.floorMod(index + direction, choices.size() + 1);
		rows[row] = index == 0 ? 0 : choices.get(index - 1).getId();
		labels[row].setMessage2(new Text(label(row).data));
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		graphics.drawCenteredText(text(rows.length == 1 ? "title" : "station"), width / 2, top + 5, ARGB_WHITE);
		graphics.drawCenteredText(text(choices.isEmpty() ? "none" : rows.length == 1 ? "nearest" : "repeat"), width / 2, top + 32 + 26 * rows.length, 0xFFCCCCCC);
		super.render(graphics, mouseX, mouseY, delta);
	}

	@Override
	public void onClose2() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateMetroPid(pos, rows));
		super.onClose2();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}
}
