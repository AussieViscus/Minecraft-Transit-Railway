package org.mtr.mod.screen;

import org.mtr.mapping.holder.ClickableWidget;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.MutableText;
import org.mtr.mapping.holder.Screen;
import org.mtr.mapping.holder.Text;
import org.mtr.mapping.mapper.ButtonWidgetExtension;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.packet.PacketStructureMode;
import org.mtr.mod.structure.StructureSettings;
import org.mtr.mod.structure.StructureSettings.*;

import static org.mtr.mod.item.ItemStructureTool.text;
import static org.mtr.mod.item.ItemStructureTool.title;

/** The section diagram always looks towards the second node. The amber
 * rail is the one to click when selecting a pair. */
public final class StructureScreen extends MTRScreenBase implements IGui {
	private static final int AQUA = 0xFF70E4E8, INK = 0xFF101D2A, LABEL = 0xFFCCDAE5, GOLD = 0xFFFFBD47;
	private static final int[] INTERVALS = {8, 12, 16, 20, 24, 28, 32, 40, 48, 64};
	private final ButtonWidgetExtension[] buttons = new ButtonWidgetExtension[7];
	private final boolean offHand;
	private Kind kind;
	private Tracks tracks;
	private Bed bed;
	private Open open;
	private Pier pier;
	private int interval;
	private End start, end;
	private Clearance clearance;
	private BridgeStart bridgeStart;
	private int left, top, split, right, control;

	public static void open(boolean offHand, StructureSettings settings) {
		MinecraftClient.getInstance().openScreen(new Screen(new StructureScreen(offHand, settings)));
	}

	private StructureScreen(boolean offHand, StructureSettings settings) {
		this.offHand = offHand;
		kind = settings.kind;
		tracks = settings.tracks;
		bed = settings.bed;
		open = settings.open;
		pier = settings.pier;
		interval = settings.interval;
		start = settings.start;
		end = settings.end;
		clearance = settings.clearance;
		bridgeStart = settings.bridgeStart;
	}

	private StructureSettings value() {
		return new StructureSettings(kind, tracks, bed, open, pier, interval, start, end, clearance, bridgeStart);
	}

	@Override
	protected void init2() {
		super.init2();
		left = Math.max(4, (width - 396) / 2);
		right = width - left;
		top = (height - 222) / 2;
		split = left + (right - left) * 59 / 100;
		control = split - Math.min(130, (split - left) - 76);
		for (int i = 0; i < buttons.length; i++) {
			final int row = i;
			buttons[i] = new ButtonWidgetExtension(control, top + 29 + i * 23, split - control - 6, 20, label(i), b -> cycle(row));
			addChild(new ClickableWidget(buttons[i]));
		}
		addChild(new ClickableWidget(new ButtonWidgetExtension(split + 8, top + 191, right - split - 16, 20, text("apply"), b -> {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketStructureMode(offHand, value()));
			onClose2();
		})));
		update();
	}

	private void update() {
		final boolean tunnel = value().tunnel();
		for (int i = 0; i < buttons.length; i++) {
			buttons[i].setMessage2(new Text(label(i).data));
			buttons[i].setActiveMapped(tunnel || i != 5 || pier != Pier.NONE);
		}
	}

	private MutableText label(int row) {
		switch (row) {
			case 0: return title(kind);
			case 1: return title(tracks);
			case 2: return title(bed);
			case 3: return title(open);
			case 4: return value().tunnel() ? title(start) : title(pier);
			case 5: return value().tunnel() ? title(end) : text("metres", interval);
			default: return value().tunnel() ? title(clearance) : title(bridgeStart);
		}
	}

	private static <E extends Enum<E>> E next(E value) {
		final E[] values = value.getDeclaringClass().getEnumConstants();
		return values[(value.ordinal() + 1) % values.length];
	}

	private void cycle(int row) {
		switch (row) {
			case 0:
				kind = next(kind);
				if (value().tunnel()) bed = Bed.SLAB;
				else pier = kind == Kind.CONCRETE ? Pier.CONCRETE : Pier.STEEL;
				break;
			case 1: tracks = next(tracks); break;
			case 2: bed = next(bed); break;
			case 3: open = next(open); break;
			case 4:
				if (value().tunnel()) start = next(start);
				else pier = next(pier);
				break;
			case 5:
				if (value().tunnel()) end = next(end);
				else {
					int i = 0;
					while (i < INTERVALS.length && INTERVALS[i] <= interval) i++;
					interval = INTERVALS[i % INTERVALS.length];
				}
				break;
			case 6:
				if (value().tunnel()) clearance = next(clearance);
				else bridgeStart = next(bridgeStart);
				break;
		}
		update();
	}

	@Override
	public void render(GraphicsHolder g, int mouseX, int mouseY, float delta) {
		renderBackground(g);
		final StructureSettings v = value();
		final int middle = (split + right) / 2;
		final GuiDrawing d = new GuiDrawing(g);
		d.beginDrawingRectangle();
		d.drawRectangle(left, top, right, top + 222, 0xF011202E);
		d.drawRectangle(left, top, right, top + 2, AQUA);
		d.drawRectangle(split, top + 28, right - 7, top + 144, INK);
		d.drawRectangle(left + 8, top + 187, split - 6, top + 188, 0xFF425968);
		section(d, middle - 3, top + (v.tunnel() ? 106 : 78), v);
		d.finishDrawingRectangle();
		super.render(g, mouseX, mouseY, delta);
		g.drawCenteredText(text("title"), width / 2, top + 10, ARGB_WHITE);
		final String[] labels = {"type", "tracks", "surface", "platform", v.tunnel() ? "start" : "pier", v.tunnel() ? "end" : "interval", v.tunnel() ? "clearance" : "bridge_start"};
		for (int i = 0; i < labels.length; i++) {
			SignalPathText.line(g, text(labels[i]).getString(), (left + control) / 2, top + 35 + 23 * i, control - left - 9, LABEL);
		}
		line(g, "selected", middle - 3, 128, GOLD);
		line(g, v.pair() ? "spacing" : "single_hint", middle - 3, 152, ARGB_WHITE);
		line(g, v.tunnel() ? clearance == Clearance.BORE ? "compact_hint" : clearance == Clearance.MASTS ? "mast_hint" : "gantry_hint" :
				bridgeStart == BridgeStart.GROUND ? "ground_hint" : "bridge_hint", middle - 3, 166, AQUA);
		SignalPathText.line(g, text("direction").getString(), (left + split) / 2, top + 198, split - left - 14, LABEL);
	}

	private void line(GraphicsHolder g, String key, int x, int y, int color) {
		SignalPathText.line(g, text(key).getString(), x, top + y, right - split - 15, color);
	}

	private static void section(GuiDrawing d, int x, int y, StructureSettings v) {
		final int half = v.pair() ? 19 : 0, w = half + 27;
		final int concrete = 0xFFBDBCB0, steel = 0xFF78909C;
		final int main = v.kind == Kind.STEEL || v.kind == Kind.CITY_LOOP ? steel : concrete;
		d.drawRectangle(x-w, y, x+w, y+5, main);
		for (int i = 0; i < (v.pair() ? 2 : 1); i++) {
			final int cx = x + (i == 0 ? -half : half);
			final int hue = v.pair() && (v.tracks == Tracks.SECOND_LEFT) == (i == 0) ? AQUA : GOLD;
			d.drawRectangle(cx-11, y-2, cx+11, y, v.bed == Bed.SLAB ? concrete : 0xFF576573);
			for (int s : new int[]{-1, 1}) d.drawRectangle(cx+5*s-1, y-5, cx+5*s+2, y-2, hue);
			d.drawRectangle(cx-8, y-27, cx+9, y-7, hue);
			d.drawRectangle(cx-6, y-24, cx+7, y-16, INK);
			d.drawRectangle(cx-1, y-24, cx+2, y-16, hue);
			if (v.fittedBore()) {
				d.drawRectangle(cx-1, y-32, cx+1, y-29, steel);
				d.drawRectangle(cx-3, y-30, cx+3, y-29, GOLD);
			}
			if (!v.tunnel()) {
				for (int s : new int[]{-1, 1}) d.drawRectangle(cx+7*s-2, y+5, cx+7*s+2, y+12, main);
				if (v.pier != Pier.NONE) {
					d.drawRectangle(cx-14, y+12, cx+14, y+16, v.pier == Pier.STEEL ? steel : concrete);
					if (v.pier == Pier.CONCRETE) d.drawRectangle(cx-6, y+16, cx+6, y+34, concrete);
					else for (int s : new int[]{-1, 1}) {
						d.drawRectangle(cx+9*s-1, y+16, cx+9*s+1, y+34, steel);
						for (int j = 0; j < 17; j++) d.drawRectangle(cx+s*(j-8)-1, y+16+j, cx+s*(j-8)+1, y+17+j, steel);
					}
				}
			}
		}
		for (int s : new int[]{-1, 1}) {
			final int edge = x + s*w;
			if (v.open(s)) {
				d.drawRectangle(x+s*(w-7)-8, y-8, x+s*(w-7)+8, y, steel);
				d.drawRectangle(x+s*(w-7)-8, y-9, x+s*(w-7)+8, y-7, GOLD);
			}
			if (v.tunnel()) {
				final int h = v.clearance == Clearance.BORE ? 36 : v.clearance == Clearance.MASTS ? 52 : 64;
				final int arch = v.open(s) ? 0 : v.clearance == Clearance.BORE ? 15 : 11;
				for (int j = 0; j <= 27; j++) {
					final int rise = (int) Math.round(arch * (1 - Math.sqrt(1 - Math.pow(j/27.0, 2))));
					final int px = x + s*(half+j);
					d.drawRectangle(px-1, y-h+rise, px+2, y-h+rise+5, main);
				}
				d.drawRectangle(x-half-1, y-h, x+half+1, y-h+5, main);
				if (!v.open(s)) d.drawRectangle(edge-2, y-h+arch-2, edge+2, y, main);
			} else if (!v.open(s)) d.drawRectangle(edge-1, y-10, edge+1, y, main);
		}
	}
}
