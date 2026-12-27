package org.mtr.mod.screen;

import org.mtr.core.data.Siding;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SidingTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class SidingTemplateScreen extends MTRScreenBase implements IGui {

	private static final int ROW_HEIGHT = SQUARE_SIZE + 2;
	private static final int DELETE_WIDTH = 60;
	private final SidingScreen parent;
	private final Siding siding;
	private final Path file = MinecraftClient.getInstance().getRunDirectoryMapped().toPath().resolve("config/mtr-siding-templates.json");
	private final TextFieldWidgetExtension name = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE - 2, SidingTemplate.NAME_LENGTH, TextCase.DEFAULT, null, null);
	private final List<SidingTemplate> choices = new ArrayList<>();
	private List<SidingTemplate> library;
	private ButtonWidgetExtension[] rows, deletes;
	private ButtonWidgetExtension save, previous, next;
	private int left, top, span, page;
	private SidingTemplate confirmDelete;
	private MutableText status;

	SidingTemplateScreen(SidingScreen parent) {
		super(parent);
		this.parent = parent;
		siding = parent.savedRailBase;
		try {
			library = SidingTemplate.read(file);
			updateChoices();
		} catch (IOException e) {
			Init.LOGGER.error("Could not load siding templates from {}", file, e);
			status = text("read_error");
			name.setEditable2(false);
		}
		name.setChangedListener2(value -> {
			status = null;
			save.active = !value.trim().isEmpty();
		});
	}

	static MutableText text(String key, Object... args) {
		return TextHelper.translatable("gui.mtr.siding_template_" + key, args);
	}

	private void updateChoices() {
		choices.clear();
		for (final SidingTemplate template : library) {
			if (template.transportMode == siding.getTransportMode()) choices.add(template);
		}
		choices.sort(Comparator.comparing(template -> template.name, String.CASE_INSENSITIVE_ORDER));
	}

	@Override
	protected void init2() {
		super.init2();
		final int count = Math.max(1, Math.min(8, (height - 136) / ROW_HEIGHT));
		span = Math.min(400, width - 2 * TEXT_PADDING);
		left = (width - span) / 2;
		top = Math.max(0, (height - 110 - count * ROW_HEIGHT) / 2);
		final int label = GraphicsHolder.getTextWidth(text("name")) + TEXT_PADDING;
		IDrawing.setPositionAndWidth(name, left + label, top + 31, span - label - 106);
		addChild(new ClickableWidget(name));
		save = button(span - 100, 30, 100, text("save"), this::save);
		save.active = library != null && !name.getText2().trim().isEmpty();
		rows = new ButtonWidgetExtension[count];
		deletes = new ButtonWidgetExtension[count];
		for (int i = 0; i < count; i++) {
			final int row = i;
			final int y = 74 + i * ROW_HEIGHT;
			rows[i] = button(0, y, span - DELETE_WIDTH - TEXT_FIELD_PADDING, TextHelper.literal(""), () -> apply(choice(row)));
			deletes[i] = button(span - DELETE_WIDTH, y, DELETE_WIDTH, text("delete"), () -> delete(row));
		}
		final int bottom = 88 + count * ROW_HEIGHT;
		previous = button(0, bottom, SQUARE_SIZE, TextHelper.literal("<"), () -> showPage(page - 1));
		next = button(span - SQUARE_SIZE, bottom, SQUARE_SIZE, TextHelper.literal(">"), () -> showPage(page + 1));
		button((span - PANEL_WIDTH) / 2, bottom, PANEL_WIDTH, TextHelper.translatable("gui.done"), this::onClose2);
		showPage(page);
	}

	private ButtonWidgetExtension button(int x, int y, int width, MutableText label, Runnable action) {
		final ButtonWidgetExtension button = new ButtonWidgetExtension(left + x, top + y, width, SQUARE_SIZE, label, ignored -> action.run());
		addChild(new ClickableWidget(button));
		return button;
	}

	private SidingTemplate choice(int row) {
		return choices.get(page * rows.length + row);
	}

	private SidingTemplate.Resolved resolve(SidingTemplate template) {
		return template.resolve(id -> CustomResourceLoader.createVehicleCar(siding.getTransportMode(), id));
	}

	private void showPage(int requested) {
		page = Math.max(0, Math.min(requested, (choices.size() - 1) / rows.length));
		previous.visible = next.visible = choices.size() > rows.length;
		previous.active = page > 0;
		next.active = (page + 1) * rows.length < choices.size();
		confirmDelete = null;
		for (int i = 0; i < rows.length; i++) {
			final ButtonWidgetExtension row = rows[i];
			row.visible = deletes[i].visible = page * rows.length + i < choices.size();
			if (!row.visible) continue;
			final SidingTemplate template = choice(i);
			final SidingTemplate.Resolved resolved = resolve(template);
			row.active = resolved.canApply(siding);
			final MutableText suffix = resolved.missingVehicle ? text("missing") : text("length", resolved.requiredBlocks());
			if (!row.active) suffix.formatted(TextFormatting.RED);
			final String label = fitName(template.name, span - DELETE_WIDTH - GraphicsHolder.getTextWidth(suffix) - 20);
			row.setMessage2(new Text(TextHelper.append(TextHelper.literal(label + " "), suffix).data));
			deletes[i].setMessage2(new Text(text("delete").data));
		}
	}

	private static String fitName(String name, int width) {
		if (GraphicsHolder.getTextWidth(name) <= width) return name;
		while (!name.isEmpty() && GraphicsHolder.getTextWidth(name + "…") > width) {
			name = name.substring(0, name.offsetByCodePoints(name.length(), -1));
		}
		return name + "…";
	}

	private void save() {
		final String typed = name.getText2().trim();
		if (library == null || typed.isEmpty()) return;
		if (choices.stream().anyMatch(template -> template.name.equalsIgnoreCase(typed))) {
			status = text("duplicate");
			return;
		}
		final SidingTemplate template = new SidingTemplate(typed, siding);
		final List<SidingTemplate> updated = new ArrayList<>(library);
		updated.add(template);
		if (write(updated)) {
			name.setText2("");
			status = text("saved");
			showPage(choices.indexOf(template) / rows.length);
		}
	}

	private void delete(int row) {
		final SidingTemplate template = choice(row);
		if (confirmDelete != template) {
			showPage(page);
			confirmDelete = template;
			deletes[row].setMessage2(new Text(text("confirm").formatted(TextFormatting.RED).data));
			return;
		}
		final List<SidingTemplate> updated = new ArrayList<>(library);
		updated.remove(template);
		if (write(updated)) {
			status = null;
			showPage(page);
		}
	}

	private boolean write(List<SidingTemplate> updated) {
		try {
			SidingTemplate.write(file, updated);
			library = updated;
			updateChoices();
			return true;
		} catch (IOException e) {
			Init.LOGGER.error("Could not save siding templates to {}", file, e);
			status = text("write_error");
			return false;
		}
	}

	private void apply(SidingTemplate template) {
		// Recheck the current resources in case a pack was reloaded while the picker was open.
		if (resolve(template).apply(siding)) {
			super.onClose2();
			parent.loadSettings();
		} else {
			showPage(page);
		}
	}

	@Override
	public void onClose2() {
		super.onClose2();
		parent.restoreMagicSpeed();
	}

	@Override
	public void tick2() {
		name.tick2();
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	@Override
	public void render(GraphicsHolder graphics, int mouseX, int mouseY, float delta) {
		renderBackground(graphics);
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredText(text("title"), width / 2, top, ARGB_WHITE);
		graphics.drawCenteredText(text("hint"), width / 2, top + 14, ARGB_LIGHT_GRAY);
		graphics.drawText(text("name"), left, top + 30 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		if (library != null) {
			graphics.drawCenteredText(text("apply", siding.getName(), (long) Math.ceil(siding.getRailLength())), width / 2, top + 60, ARGB_WHITE);
			if (choices.isEmpty()) graphics.drawCenteredText(text("empty"), width / 2, top + 84, ARGB_LIGHT_GRAY);
		}
		final int footer = top + 75 + rows.length * ROW_HEIGHT;
		if (status != null) graphics.drawCenteredText(status, width / 2, footer, 0xFFFFCF69);
		if (next.visible) graphics.drawCenteredText((page + 1) + " / " + (1 + (choices.size() - 1) / rows.length), left + 48, footer + 19, ARGB_WHITE);
	}
}
