package org.mtr.mod.screen;

import org.mtr.core.data.Rail;
import org.mtr.core.data.Position;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketHornRequired;
import org.mtr.mod.packet.PacketSignalJunction;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.packet.PacketUpdateLastRailStyles;

import javax.annotation.Nullable;
import java.util.stream.Collectors;

public class RailModifierScreen extends MTRScreenBase implements IGui {

	private Rail.Shape shape;
	private double radius;

	private final Rail rail;
	private final double maxRadius;
	private final ButtonWidgetExtension buttonShape;
	private final ButtonWidgetExtension buttonStyle;
	private final ButtonWidgetExtension buttonStyleFlip;
	private final ButtonWidgetExtension buttonRouteMarker;
	@Nullable
	private final ButtonWidgetExtension buttonCbtc;
	@Nullable
	private ButtonWidgetExtension buttonApproachSpeeds;
	@Nullable
	private ButtonWidgetExtension buttonCopyJunction;
	@Nullable
	private ButtonWidgetExtension buttonSelectNode;
	@Nullable private ButtonWidgetExtension buttonHorn;
	private boolean hornRequired;
	@Nullable
	private ButtonWidgetExtension buttonManualLabels;
	private MutableText approachText;
	private MutableText copyHint;
	private long pendingCopy, pendingNames, pendingNode;
	private int copyTicks, nodeTicks;
	private String junctionTitle = "";
	@Nullable private BlockPos junction;
	@Nullable private String dimension;
	private final ButtonWidgetExtension buttonMinus2;
	private final ButtonWidgetExtension buttonMinus1;
	private final ButtonWidgetExtension buttonMinus0;
	private final ButtonWidgetExtension buttonPlus0;
	private final ButtonWidgetExtension buttonPlus1;
	private final ButtonWidgetExtension buttonPlus2;
	private final TextFieldWidgetExtension textFieldRadius;
	private final MutableText shapeText = TranslationProvider.GUI_MTR_RAIL_SHAPE.getMutableText();
	private final MutableText styleText = TranslationProvider.GUI_MTR_RAIL_STYLES.getMutableText();
	private final MutableText radiusText = TranslationProvider.GUI_MTR_RAIL_RADIUS.getMutableText();
	private final int xStart;
	// MAGIC's RailModifierScreenMixin shadows this field to align its tilt controls.
	private final int buttonsWidth;

	public RailModifierScreen(String railId) {
		super();
		rail = MinecraftClientData.getInstance().railIdMap.get(railId);
		shape = rail == null ? Rail.Shape.QUADRATIC : rail.railMath.getShape();
		radius = rail == null ? 0 : rail.railMath.getVerticalRadius();
		maxRadius = rail == null ? 0 : rail.railMath.getMaxVerticalRadius();

		buttonShape = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal(""), button -> {
			shape = shape == Rail.Shape.QUADRATIC ? Rail.Shape.TWO_RADII : Rail.Shape.QUADRATIC;
			update(radius, true);
		});
		buttonStyle = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("selectWorld.edit"), button -> {
			if (rail != null) {
				MinecraftClient.getInstance().openScreen(new Screen(RailStyleSelectorScreen.create(rail)));
			}
		});
		buttonStyleFlip = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TranslationProvider.GUI_MTR_FLIP_STYLES.getMutableText(), button -> {
			if (rail != null) {
				final ObjectArrayList<String> styles = rail.getStyles().stream().map(style -> {
					final boolean isForwards = style.endsWith("_1");
					final boolean isBackwards = style.endsWith("_2");
					if (isForwards || isBackwards) {
						return style.substring(0, style.length() - 1) + (isForwards ? "2" : "1");
					} else {
						return style;
					}
				}).collect(Collectors.toCollection(ObjectArrayList::new));
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addRail(Rail.copy(rail, styles))));
				final ClientPlayerEntity clientPlayerEntity = MinecraftClient.getInstance().getPlayerMapped();
				if (clientPlayerEntity != null) {
					InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateLastRailStyles(clientPlayerEntity.getUuid(), rail.getTransportMode(), styles));
				}
				MinecraftClient.getInstance().openScreen(null);
			}
		});
		buttonRouteMarker = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, (rail != null && rail.isRouteMarker() ? TranslationProvider.GUI_MTR_REMOVE_ROUTE_MARKER : TranslationProvider.GUI_MTR_MARK_FOR_ROUTES).getMutableText(), button -> {
			if (rail != null && rail.canBeRouteMarker()) {
				final UpdateDataRequest request = new UpdateDataRequest(MinecraftClientData.getInstance()).setRouteMarker(rail.getHexId(), !rail.isRouteMarker());
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(request));
				MinecraftClient.getInstance().openScreen(null);
			}
		});
		buttonCbtc = rail == null || rail.getTransportMode() != TransportMode.TRAIN ? null : new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE,
				TextHelper.translatable(rail.isCbtcEnabled() ? "gui.mtr.cbtc_on" : "gui.mtr.cbtc_off"), button -> {
			final UpdateDataRequest request = new UpdateDataRequest(MinecraftClientData.getInstance()).setCbtcEnabled(rail.getHexId(), !rail.isCbtcEnabled());
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(request));
			MinecraftClient.getInstance().openScreen(null);
		});
		buttonMinus2 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("-10"), button -> update(radius - 10, true));
		buttonMinus1 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("-1"), button -> update(radius - 1, true));
		buttonMinus0 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("-0.1"), button -> update(radius - 0.1, true));
		buttonPlus0 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("+0.1"), button -> update(radius + 0.1, true));
		buttonPlus1 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("+1"), button -> update(radius + 1, true));
		buttonPlus2 = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.literal("+10"), button -> update(radius + 10, true));
		textFieldRadius = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, 256, TextCase.DEFAULT, "[^\\d\\.]", "0");
		xStart = Math.max(GraphicsHolder.getTextWidth(shapeText), GraphicsHolder.getTextWidth(radiusText)) + TEXT_PADDING * 2;
		buttonsWidth = Math.min(MinecraftClient.getInstance().getWindow().getScaledWidth() - xStart - TEXT_PADDING,
				SQUARE_SIZE * 12 + GraphicsHolder.getTextWidth(styleText) + TEXT_PADDING * 2);
	}

	public RailModifierScreen(String railId, @Nullable BlockPos node) {
		// Run the original constructor so add-ons can initialise their rail-specific state.
		this(railId);
		final ClientWorld world = MinecraftClient.getInstance().getWorldMapped();
		junction = node;
		dimension = world == null ? null : Init.getWorldId(new World(world.data));
		if (node != null && rail != null && world != null) {
			final Position start = Init.blockPosToPosition(node);
			final Position end = start.equals(rail.getPosition1()) ? rail.getPosition2() : rail.getPosition1();
			final boolean inbound = rail.getSpeedLimitMetersPerMillisecond(end) > 0;
			approachText = TextHelper.translatable(inbound ? "gui.mtr.signal_brush_incoming" : "gui.mtr.signal_brush_outgoing", end.getX(), end.getY(), end.getZ());
			copyHint = TextHelper.translatable(inbound ? "gui.mtr.signal_brush_direction" : "gui.mtr.signal_brush_one_way");
			buttonSelectNode = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_node_select"), button -> {
				final PacketSignalJunction select = PacketSignalJunction.selectNode(dimension, node);
				pendingNode = select.requestId;
				nodeTicks = 0;
				buttonSelectNode.active = false;
				InitClient.REGISTRY_CLIENT.sendPacketToServer(select);
			});
			buttonCopyJunction = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_junction_remember"),
					button -> copyJunction(PacketSignalJunction.copy(dimension, node, end)));
			buttonCopyJunction.active = inbound;
			buttonManualLabels = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.signal_brush_manual"),
					button -> MinecraftClient.getInstance().openScreen(new Screen(new SignalJunctionScreen(this, dimension, node, end, inbound))));
			if (rail.canHaveApproachSpeeds()) {
				buttonApproachSpeeds = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("gui.mtr.approach_speed_edit"),
						button -> MinecraftClient.getInstance().openScreen(new Screen(new ApproachSpeedScreen(this, dimension, node, end))));
				buttonApproachSpeeds.active = inbound;
			}
		}
	}

	@Override
	protected void init2() {
		super.init2();

		final int rowWidth = Math.min(width - xStart - TEXT_PADDING, buttonsWidth);
		final int styleWidth = Math.min(60, (rowWidth - GraphicsHolder.getTextWidth(styleText) - 2 * TEXT_PADDING) / 4);
		IDrawing.setPositionAndWidth(buttonShape, xStart, 0, styleWidth * 2);
		IDrawing.setPositionAndWidth(buttonStyle, xStart + rowWidth - 2 * styleWidth, 0, styleWidth);
		IDrawing.setPositionAndWidth(buttonStyleFlip, xStart + rowWidth - styleWidth, 0, styleWidth);
		final int bottom = height - SQUARE_SIZE - TEXT_PADDING;
		final int column = junctionWidth() / 2;
		IDrawing.setPositionAndWidth(buttonRouteMarker, TEXT_PADDING, bottom, buttonApproachSpeeds == null ? SQUARE_SIZE * 8 : column - 1);
		final int stepWidth = Math.min(40, (rowWidth - 54) / 6);
		final ButtonWidgetExtension[] steps = {buttonMinus2, buttonMinus1, buttonMinus0, buttonPlus0, buttonPlus1, buttonPlus2};
		for (int i = 0; i < steps.length; i++) {
			final int offset = i < 3 ? i * stepWidth : rowWidth - (6 - i) * stepWidth;
			IDrawing.setPositionAndWidth(steps[i], xStart + offset, SQUARE_SIZE + TEXT_FIELD_PADDING / 2, stepWidth);
		}
		IDrawing.setPositionAndWidth(textFieldRadius, 0, SQUARE_SIZE + TEXT_FIELD_PADDING / 2, rowWidth - 6 * stepWidth - TEXT_FIELD_PADDING);

		addChild(new ClickableWidget(buttonShape));
		addChild(new ClickableWidget(buttonStyle));
		addChild(new ClickableWidget(buttonStyleFlip));
		if (rail != null && rail.canBeRouteMarker()) {
			addChild(new ClickableWidget(buttonRouteMarker));
		}
		if (buttonCbtc != null) {
			// Leave the tilt controls at the top and the directional controls together below.
			final int y = approachText == null ? junctionY() : junctionY() - 3 * LINE_HEIGHT - TEXT_PADDING - SQUARE_SIZE - 2;
			IDrawing.setPositionAndWidth(buttonCbtc, TEXT_PADDING, y, buttonSelectNode == null ? junctionWidth() : column - 1);
			addChild(new ClickableWidget(buttonCbtc));
			if (buttonSelectNode != null) {
				IDrawing.setPositionAndWidth(buttonSelectNode, TEXT_PADDING + column + 1, y, column - 1);
				addChild(new ClickableWidget(buttonSelectNode));
				buttonHorn = new ButtonWidgetExtension(TEXT_PADDING, y - SQUARE_SIZE - 2, column - 1, SQUARE_SIZE, TextHelper.literal(""),
						button -> InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketHornRequired(dimension, junction, !hornRequired)));
				addChild(new ClickableWidget(buttonHorn));
				updateHorn(true);
			}
		}
		if (buttonApproachSpeeds != null) {
			IDrawing.setPositionAndWidth(buttonApproachSpeeds, TEXT_PADDING + column + 1, bottom, column - 1);
			addChild(new ClickableWidget(buttonApproachSpeeds));
		}
		if (buttonCopyJunction != null && buttonManualLabels != null) {
			final PacketSignalJunction read = PacketSignalJunction.read(dimension, junction);
			pendingNames = read.requestId;
			InitClient.REGISTRY_CLIENT.sendPacketToServer(read);
			IDrawing.setPositionAndWidth(buttonCopyJunction, TEXT_PADDING, junctionY(), column - 1);
			IDrawing.setPositionAndWidth(buttonManualLabels, TEXT_PADDING + column + 1, junctionY(), column - 1);
			addChild(new ClickableWidget(buttonCopyJunction));
			addChild(new ClickableWidget(buttonManualLabels));
		}
		addChild(new ClickableWidget(buttonMinus2));
		addChild(new ClickableWidget(buttonMinus1));
		addChild(new ClickableWidget(buttonMinus0));
		addChild(new ClickableWidget(buttonPlus0));
		addChild(new ClickableWidget(buttonPlus1));
		addChild(new ClickableWidget(buttonPlus2));
		addChild(new ClickableWidget(textFieldRadius));

		textFieldRadius.setText2(String.valueOf(radius));
		textFieldRadius.setChangedListener2(text -> {
			try {
				final double editedRadius = Double.parseDouble(text);
				if (editedRadius != radius) update(editedRadius, true);
			} catch (Exception ignored) {
			}
		});
		update(radius, false);
	}

	private void updateHorn(boolean init) {
		if (buttonHorn == null || junction == null) return;
		final ClientWorld world = MinecraftClient.getInstance().getWorldMapped();
		if (world == null) return;
		final boolean required = BlockNode.hornRequired(world.getBlockState(junction));
		if (init || required != hornRequired) {
			hornRequired = required;
			buttonHorn.setMessage2(new Text(TextHelper.translatable(required ? "gui.mtr.horn_required_on" : "gui.mtr.horn_required_off").data));
		}
	}

	@Override
	public void tick2() {
		super.tick2();
		updateHorn(false);
		textFieldRadius.tick2();
		if (pendingCopy != 0 && ++copyTicks >= 160) junctionUpdated(pendingCopy, SignalPaths.MISSING, SignalPathNames.EMPTY, false);
		if (pendingNode != 0 && ++nodeTicks >= 160) junctionUpdated(pendingNode, SignalPaths.MISSING, SignalPathNames.EMPTY, false);
	}

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		final GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
		guiDrawing.beginDrawingRectangle();
		guiDrawing.drawRectangle(0, 0, width, shape == Rail.Shape.QUADRATIC ? SQUARE_SIZE : SQUARE_SIZE * 2 + TEXT_FIELD_PADDING, ARGB_BACKGROUND);
		if (approachText != null) {
			guiDrawing.drawRectangle(TEXT_PADDING, junctionY() - 3 * LINE_HEIGHT - TEXT_PADDING, TEXT_PADDING + junctionWidth(), junctionY(), ARGB_BACKGROUND);
		}
		guiDrawing.finishDrawingRectangle();
		super.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.drawText(shapeText, TEXT_PADDING, TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		graphicsHolder.drawText(styleText, xStart + buttonShape.getWidth2() + TEXT_PADDING, TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		if (shape != Rail.Shape.QUADRATIC) {
			graphicsHolder.drawText(radiusText, TEXT_PADDING, SQUARE_SIZE + TEXT_PADDING + TEXT_FIELD_PADDING / 2, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		}
		if (approachText != null) {
			final int centre = TEXT_PADDING + junctionWidth() / 2;
			SignalPathText.line(graphicsHolder, junctionTitle, centre, junctionY() - 3 * LINE_HEIGHT - 3, junctionWidth(), 0xFFFFCF69);
			SignalPathText.line(graphicsHolder, approachText.getString(), centre, junctionY() - 2 * LINE_HEIGHT - 3, junctionWidth(), ARGB_WHITE);
			SignalPathText.line(graphicsHolder, copyHint.getString(), centre, junctionY() - LINE_HEIGHT - 3, junctionWidth(), ARGB_LIGHT_GRAY);
		}
	}

	private int junctionWidth() {
		return Math.min(width - 2 * TEXT_PADDING, 16 * SQUARE_SIZE);
	}

	private int junctionY() {
		return height - 2 * SQUARE_SIZE - TEXT_PADDING - 2;
	}

	private void copyJunction(PacketSignalJunction packet) {
		if (buttonCopyJunction == null || buttonManualLabels == null) return;
		buttonCopyJunction.active = buttonManualLabels.active = false;
		if (buttonApproachSpeeds != null) buttonApproachSpeeds.active = false;
		copyTicks = 0;
		pendingCopy = packet.requestId;
		InitClient.REGISTRY_CLIENT.sendPacketToServer(packet);
	}

	public void junctionUpdated(long requestId, SignalPaths live, SignalPathNames names, boolean copied) {
		if (requestId == pendingNode && buttonSelectNode != null) {
			pendingNode = 0;
			buttonSelectNode.active = !copied;
			if (copied) buttonSelectNode.setMessage2(new Text(TextHelper.translatable("gui.mtr.signal_node_selected").data));
			copyHint = TextHelper.translatable(copied ? "gui.mtr.signal_node_next" : "gui.mtr.signal_node_unavailable");
			return;
		}
		if (requestId != pendingNames && requestId != pendingCopy) return;
		if (names.node != null && names.node.equals(junction)) {
			final String paths = names.exits.entrySet().stream().filter(entry -> copied || live.colors.containsKey(entry.getKey())).map(java.util.Map.Entry::getValue).sorted().collect(Collectors.joining(" / "));
			junctionTitle = SignalPathText.compact(SignalPathText.named(names.junction, paths.isEmpty() ?
					TextHelper.translatable("gui.mtr.signal_junction_title", junction.getX(), junction.getY(), junction.getZ()).getString() : paths), 55);
		}
		pendingNames = 0;
		if (pendingCopy != requestId || buttonCopyJunction == null || buttonManualLabels == null) return;
		pendingCopy = 0;
		buttonCopyJunction.active = !copied;
		buttonManualLabels.active = true;
		if (buttonApproachSpeeds != null) buttonApproachSpeeds.active = true;
		if (copied) buttonCopyJunction.setMessage2(new Text(TextHelper.translatable("gui.mtr.signal_junction_copied").data));
		copyHint = TextHelper.translatable(copied ? "gui.mtr.signal_brush_next" : "gui.mtr.signal_brush_copy_failed");
	}

	@Override
	public boolean isPauseScreen2() {
		return false;
	}

	private void update(double newRadius, boolean sendPacket) {
		buttonShape.setMessage2((shape == Rail.Shape.QUADRATIC ? TranslationProvider.GUI_MTR_RAIL_SHAPE_QUADRATIC : TranslationProvider.GUI_MTR_RAIL_SHAPE_TWO_RADII).getText());
		radius = Utilities.clamp(Utilities.round(newRadius, 2), 0, maxRadius);
		textFieldRadius.setX2((shape == Rail.Shape.QUADRATIC ? width : xStart + buttonMinus0.getWidth2() * 3) + TEXT_FIELD_PADDING / 2);
		buttonMinus2.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonMinus1.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonMinus0.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonPlus0.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonPlus1.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonPlus2.setVisibleMapped(shape != Rail.Shape.QUADRATIC);
		buttonMinus2.setActiveMapped(radius > 0);
		buttonMinus1.setActiveMapped(radius > 0);
		buttonMinus0.setActiveMapped(radius > 0);
		buttonPlus0.setActiveMapped(radius < maxRadius);
		buttonPlus1.setActiveMapped(radius < maxRadius);
		buttonPlus2.setActiveMapped(radius < maxRadius);

		try {
			if (Double.parseDouble(textFieldRadius.getText2()) != radius) {
				textFieldRadius.setText2(String.valueOf(radius));
			}
		} catch (Exception ignored) {
		}
		if (sendPacket) {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addRail(Rail.copy(rail, shape, radius))));
		}
	}
}
