package org.mtr.mod.render;

import org.mtr.core.data.TransportMode;
import org.mtr.core.data.Vehicle;
import org.mtr.core.data.VehicleExtraData;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleDoubleImmutablePair;
import org.mtr.libraries.it.unimi.dsi.fastutil.doubles.DoubleObjectImmutablePair;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.holder.Window;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.RailType;
import org.mtr.mod.data.VehicleExtension;

import javax.annotation.Nullable;

public final class DrivingGuiRenderer {

	@Nullable
	private static VehicleExtension vehicle;

	private static final int EDGE_PADDING = 16;
	private static final int PADDING = 4;
	private static final int TOOL_SIZE = 96;
	private static final int PLATFORM_BAR_SIZE = 6;
	private static final int SMALL_LINE_SPACING = 6;

	private static final int SPEEDOMETER_CIRCLE_INTERVAL = 3;
	private static final double SPEEDOMETER_CIRCLE_EDGE_LENGTH = Math.tan(Math.toRadians(SPEEDOMETER_CIRCLE_INTERVAL) / 2) * TOOL_SIZE;
	private static final int SPEEDOMETER_SPAN = 300;
	private static final int SPEEDOMETER_START_ANGLE = -60;
	private static final int SPEEDOMETER_TICK_INTERVAL = 5;

	private static final int ATS_SLICES = 64;
	private static final float ATS_INTERVAL = 360F / ATS_SLICES;
	private static final int ATS_RADIUS_1 = 9;
	private static final int ATS_RADIUS_2 = 8;
	private static final int ATS_RADIUS_3 = 5;
	private static final int ATS_RADIUS_4 = 1;
	private static final double ATS_CIRCLE_EDGE_HALF_LENGTH_1 = Math.tan(Math.toRadians(ATS_INTERVAL) / 2) * ATS_RADIUS_1;
	private static final double ATS_CIRCLE_EDGE_HALF_LENGTH_2 = Math.tan(Math.toRadians(ATS_INTERVAL) / 2) * ATS_RADIUS_2;
	private static final double ATS_CIRCLE_EDGE_HALF_LENGTH_3 = Math.tan(Math.toRadians(ATS_INTERVAL) / 2) * ATS_RADIUS_3;
	private static final double ATS_CIRCLE_EDGE_HALF_LENGTH_4 = Math.tan(Math.toRadians(ATS_INTERVAL) / 2) * ATS_RADIUS_4;

	private static final int BLUE_COLOR = 0xFFAACCFF;
	private static final int ORANGE_COLOR = 0xFFFF9900;

	public static void render(GraphicsHolder graphicsHolder) {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		if (vehicle != null && (minecraftClient.getCurrentScreenMapped() == null || minecraftClient.getCurrentScreenMapped().getTitle().data.toString().contains("chat_screen.title")) && VehicleRidingMovement.getValidHoldingKey(vehicle.vehicleExtraData.getDepotId()) != null) {
			final VehicleExtraData vehicleExtraData = vehicle.vehicleExtraData;
			final Window window = minecraftClient.getWindow();
			final int speedometerX = window.getScaledWidth() - TOOL_SIZE - EDGE_PADDING;
			final int speedometerY = window.getScaledHeight() - TOOL_SIZE - EDGE_PADDING;
			final int radius = TOOL_SIZE / 2;

			GuiDrawing guiDrawing = new GuiDrawing(graphicsHolder);
			graphicsHolder.push();
			graphicsHolder.translate(speedometerX + radius, speedometerY + radius, 0);

			// Render speedometer background
			graphicsHolder.push();
			for (int i = 0; i < 180; i += SPEEDOMETER_CIRCLE_INTERVAL) {
				guiDrawing.beginDrawingRectangle();
				guiDrawing.drawRectangle(
						-radius, -(float) SPEEDOMETER_CIRCLE_EDGE_LENGTH / 2,
						radius, (float) SPEEDOMETER_CIRCLE_EDGE_LENGTH / 2,
						0xFF666666
				);
				guiDrawing.drawRectangle(
						-radius + 1, -(float) SPEEDOMETER_CIRCLE_EDGE_LENGTH / 2,
						radius - 1, (float) SPEEDOMETER_CIRCLE_EDGE_LENGTH / 2,
						0xFF111111
				);
				guiDrawing.finishDrawingRectangle();
				graphicsHolder.rotateZDegrees(SPEEDOMETER_CIRCLE_INTERVAL);
			}
			graphicsHolder.pop();

			// Draw ATS background
			graphicsHolder.push();
			graphicsHolder.translate(0, radius - 2 - ATS_RADIUS_1, 0);
			graphicsHolder.rotateZDegrees(ATS_INTERVAL * 2.5F);
			for (float i = 0; i < ATS_SLICES; i++) {
				guiDrawing.beginDrawingRectangle();
				guiDrawing.drawRectangle(
						-ATS_RADIUS_1, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_1,
						ATS_RADIUS_1, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_1,
						0xFF1A1A1A
				);
				guiDrawing.finishDrawingRectangle();
				graphicsHolder.rotateZDegrees(ATS_INTERVAL);
			}

			// Draw ATS petals
			for (float i = 0; i < ATS_SLICES; i++) {
				guiDrawing.beginDrawingRectangle();
				if (i % 8 < 4) {
					if (vehicle.isVehiclePastSafeStoppingDistance()) {
						guiDrawing.drawRectangle(
								-ATS_RADIUS_2, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_2,
								-ATS_RADIUS_2, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_2,
								-ATS_RADIUS_3, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_3,
								-ATS_RADIUS_3, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_3,
								ORANGE_COLOR
						);
						guiDrawing.drawRectangle(
								-ATS_RADIUS_3, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_3,
								-ATS_RADIUS_3, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_3,
								-ATS_RADIUS_4, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_4,
								-ATS_RADIUS_4, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_4,
								IGui.ARGB_WHITE
						);
					} else {
						guiDrawing.drawRectangle(
								-ATS_RADIUS_2, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_2,
								-ATS_RADIUS_2, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_2,
								-ATS_RADIUS_4, (float) ATS_CIRCLE_EDGE_HALF_LENGTH_4,
								-ATS_RADIUS_4, -(float) ATS_CIRCLE_EDGE_HALF_LENGTH_4,
								0xFF222222
						);
					}
				}
				guiDrawing.finishDrawingRectangle();
				graphicsHolder.rotateZDegrees(ATS_INTERVAL);
			}
			graphicsHolder.pop();

			// Draw speedometer ticks
			graphicsHolder.push();
			final int postedLimit = vehicle.getSpeedLimitKilometersPerHour();
			final boolean isTrain = vehicle.getTransportMode() == TransportMode.TRAIN;
			final double maxSpeedKilometersPerHour = getSpeedometerMaximum(vehicleExtraData, isTrain);
			final int tickInterval = SPEEDOMETER_TICK_INTERVAL * Math.max(1, (int) Math.ceil(maxSpeedKilometersPerHour / RailType.DIAMOND.speedLimit));
			final double markerSpeed = Math.min(postedLimit, maxSpeedKilometersPerHour);
			final float degreesPerKmh = (float) (SPEEDOMETER_SPAN / maxSpeedKilometersPerHour);
			graphicsHolder.rotateZDegrees(SPEEDOMETER_START_ANGLE);
			for (long i = 0; i <= maxSpeedKilometersPerHour; i += tickInterval) {
				drawSpeedometerTick(guiDrawing, radius, i % (tickInterval * 4L) == 0 ? 10 : i % (tickInterval * 2L) == 0 ? 8 : 4, markerSpeed > 0 && i == markerSpeed ? 0xFF00FF00 : IGui.ARGB_WHITE);
				graphicsHolder.rotateZDegrees(tickInterval * degreesPerKmh);
			}
			graphicsHolder.pop();
			if (isTrain && maxSpeedKilometersPerHour % tickInterval != 0) {
				graphicsHolder.push();
				graphicsHolder.rotateZDegrees(SPEEDOMETER_START_ANGLE + SPEEDOMETER_SPAN);
				drawSpeedometerTick(guiDrawing, radius, 6, markerSpeed == maxSpeedKilometersPerHour ? 0xFF00FF00 : IGui.ARGB_WHITE);
				graphicsHolder.pop();
			}
			if (isTrain && markerSpeed > 0 && markerSpeed < maxSpeedKilometersPerHour && markerSpeed % tickInterval != 0) {
				graphicsHolder.push();
				graphicsHolder.rotateZDegrees(SPEEDOMETER_START_ANGLE + (float) markerSpeed * degreesPerKmh);
				drawSpeedometerTick(guiDrawing, radius, 6, 0xFF00FF00);
				graphicsHolder.pop();
			}

			// Draw speedometer labels
			graphicsHolder.push();
			graphicsHolder.rotateZDegrees(SPEEDOMETER_START_ANGLE);
			for (long i = 0; i <= maxSpeedKilometersPerHour; i += tickInterval * 4L) {
				graphicsHolder.push();
				graphicsHolder.translate(-radius + 10 + IGui.LINE_HEIGHT / 2F, 0, 0);
				graphicsHolder.rotateZDegrees(-SPEEDOMETER_START_ANGLE - i * degreesPerKmh);
				graphicsHolder.scale(0.5F, 0.5F, 1);
				drawCenteredText(graphicsHolder, String.valueOf(i), IGui.ARGB_WHITE);
				graphicsHolder.pop();
				graphicsHolder.rotateZDegrees(tickInterval * 4L * degreesPerKmh);
			}
			graphicsHolder.pop();

			// Draw power level
			graphicsHolder.push();
			graphicsHolder.translate(-radius * 0.3F, -TOOL_SIZE * 0.05F - SMALL_LINE_SPACING, 0);
			final int notch = vehicleExtraData.getPowerLevel();
			final int notchColor = notch < -Vehicle.MAX_POWER_LEVEL ? 0xFFFF0000 : notch < 0 ? ORANGE_COLOR : notch > 0 ? BLUE_COLOR : IGui.ARGB_WHITE;
			drawCenteredText(graphicsHolder, notch < -Vehicle.MAX_POWER_LEVEL ? "E" : notch < 0 ? "B" + -notch : notch > 0 ? "P" + notch : "N", notchColor);
			if (notch != 0 && notch >= -Vehicle.MAX_POWER_LEVEL) {
				graphicsHolder.translate(0, SMALL_LINE_SPACING, 0);
				graphicsHolder.scale(0.5F, 0.5F, 1);
				drawCenteredText(graphicsHolder, String.format("(%s%%)", Math.abs(notch) * 100 / Vehicle.POWER_LEVEL_RATIO), notchColor);
			}
			graphicsHolder.pop();

			// Draw ATO status
			graphicsHolder.push();
			graphicsHolder.translate(0, -TOOL_SIZE * 0.15F - SMALL_LINE_SPACING, 0);
			drawCenteredText(graphicsHolder, vehicleExtraData.isCbtcActive() ? "CBTC" : "ATO", vehicleExtraData.getIsCurrentlyManual() ? 0xFF222222 : 0xFF00FF00);
			graphicsHolder.pop();

			// Draw door status
			graphicsHolder.push();
			graphicsHolder.translate(radius * 0.3F, -TOOL_SIZE * 0.05F - SMALL_LINE_SPACING, 0);
			drawCenteredText(graphicsHolder, vehicleExtraData.getDoorMultiplier() > 0 ? "DO" : "DC", IGui.ARGB_WHITE);
			graphicsHolder.translate(0, SMALL_LINE_SPACING, 0);
			graphicsHolder.scale(0.5F, 0.5F, 1);
			drawCenteredText(graphicsHolder, String.format("(%s%%)", (int) Math.round(vehicle.persistentVehicleData.getDoorValue() * 100)), IGui.ARGB_WHITE);
			graphicsHolder.pop();

			// Draw digital speed
			graphicsHolder.push();
			graphicsHolder.translate(0, TOOL_SIZE * 0.1F, 0);
			final double speedKilometersPerHour = vehicle.getSpeed() * 3600;
			final int speedColor = postedLimit > 0 && speedKilometersPerHour > postedLimit ? ORANGE_COLOR : IGui.ARGB_WHITE;
			drawCenteredText(graphicsHolder, String.valueOf(Utilities.round(speedKilometersPerHour, 1)), speedColor);
			graphicsHolder.translate(0, SMALL_LINE_SPACING, 0);
			graphicsHolder.scale(0.5F, 0.5F, 1);
			drawCenteredText(graphicsHolder, "km/h", speedColor);
			graphicsHolder.pop();

			// Draw speedometer needle
			graphicsHolder.push();
			final double needleSpeed = isTrain ? Math.min(speedKilometersPerHour, maxSpeedKilometersPerHour) : speedKilometersPerHour;
			graphicsHolder.rotateZDegrees(SPEEDOMETER_START_ANGLE + (float) needleSpeed * degreesPerKmh);
			guiDrawing.beginDrawingRectangle();
			guiDrawing.drawRectangle(
					-radius + 4, -0.5F,
					0, 0.5F,
					0xFFFF0000
			);
			guiDrawing.finishDrawingRectangle();
			graphicsHolder.pop();

			graphicsHolder.pop();

			// Draw platform stopping indicator
			final DoubleObjectImmutablePair<DoubleDoubleImmutablePair> platformStoppingDetails = vehicle.getPlatformStoppingDetails();
			if (platformStoppingDetails != null) {
				final double platformLength = platformStoppingDetails.right().leftDouble();
				final double vehicleLength = platformStoppingDetails.right().rightDouble();
				final int platformIndicatorX = window.getScaledWidth() - EDGE_PADDING - PLATFORM_BAR_SIZE;
				final int platformIndicatorY = window.getScaledHeight() - TOOL_SIZE * 2 - EDGE_PADDING - PADDING;
				final double targetY = vehicleLength / (platformLength + vehicleLength) * (TOOL_SIZE - 1);
				final double positionY = (vehicleLength + platformStoppingDetails.leftDouble()) / (platformLength + vehicleLength) * (TOOL_SIZE - 1);

				guiDrawing.beginDrawingRectangle();
				guiDrawing.drawRectangle(platformIndicatorX, platformIndicatorY, platformIndicatorX + PLATFORM_BAR_SIZE, platformIndicatorY + TOOL_SIZE, BLUE_COLOR);
				guiDrawing.drawRectangle(platformIndicatorX, platformIndicatorY + (float) targetY, platformIndicatorX + PLATFORM_BAR_SIZE, platformIndicatorY + (float) targetY + 1, 0xFF001F4D);
				guiDrawing.drawRectangle(platformIndicatorX, platformIndicatorY + (float) positionY, platformIndicatorX + PLATFORM_BAR_SIZE, platformIndicatorY + (float) positionY + 1, 0xFFFF0000);
				guiDrawing.finishDrawingRectangle();

				final String text = Utilities.round(platformStoppingDetails.leftDouble(), 1) + " m";
				final int textWidth = GraphicsHolder.getTextWidth(text);
				graphicsHolder.push();
				graphicsHolder.translate(platformIndicatorX - PADDING / 2F, platformIndicatorY + positionY + 0.5, 0);
				graphicsHolder.scale(0.5F, 0.5F, 1);
				graphicsHolder.drawText(text, -textWidth, -IGui.TEXT_HEIGHT / 2, IGui.ARGB_WHITE, true, GraphicsHolder.getDefaultLight());
				graphicsHolder.pop();
			}
		}

		vehicle = null;
	}

	public static void setVehicle(VehicleExtension vehicle) {
		DrivingGuiRenderer.vehicle = vehicle;
	}

	static double getSpeedometerMaximum(VehicleExtraData vehicleExtraData, boolean isTrain) {
		if (!isTrain) {
			return vehicleExtraData.getIsManualAllowed() ? Math.min(Integer.MAX_VALUE, Math.round(vehicleExtraData.getMaxManualSpeed() * 3600)) : RailType.DIAMOND.speedLimit;
		}
		final double speedLimit = vehicleExtraData.getSidingSpeedLimit();
		if (!Double.isFinite(speedLimit)) {
			return RailType.DIAMOND.speedLimit;
		}
		final double kmh = Math.min(Integer.MAX_VALUE, speedLimit * 3600);
		final long wholeKmh = Math.round(kmh);
		// Restore an exact whole-number setting after conversion from metres per millisecond.
		return Utilities.kilometersPerHourToMetersPerMillisecond(wholeKmh) == speedLimit ? wholeKmh : kmh;
	}

	private static void drawSpeedometerTick(GuiDrawing guiDrawing, int radius, int length, int color) {
		guiDrawing.beginDrawingRectangle();
		guiDrawing.drawRectangle(-radius + 2, -0.5F, -radius + length, 0.5F, color);
		guiDrawing.finishDrawingRectangle();
	}

	private static void drawCenteredText(GraphicsHolder graphicsHolder, String text, int color) {
		graphicsHolder.drawText(text, -GraphicsHolder.getTextWidth(text) / 2, -IGui.TEXT_HEIGHT / 2, color, false, GraphicsHolder.getDefaultLight());
	}
}
