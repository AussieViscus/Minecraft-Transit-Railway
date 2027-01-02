package org.mtr.mod.screen;

import org.mtr.core.data.Depot;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.tool.Utilities;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.*;
import org.mtr.mapping.tool.TextCase;
import org.mtr.mod.Icons;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.IDrawing;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.RailType;
import org.mtr.mod.generated.lang.TranslationProvider;
import org.mtr.mod.packet.PacketUpdateData;

import java.math.BigDecimal;
import java.math.MathContext;

public class SidingScreen extends SavedRailScreenBase<Siding, Depot> implements Icons {

	private final ButtonWidgetExtension buttonSelectTrain;
	private final ButtonWidgetExtension buttonTemplates;
	private final CheckboxWidgetExtension buttonUnlimitedTrains;
	private final TextFieldWidgetExtension textFieldMaxTrains;
	private final WidgetShorterSlider sliderAccelerationConstant;
	private final WidgetShorterSlider sliderDecelerationConstant;
	private final WidgetShorterSlider sliderDelayedVehicleSpeedIncreasePercentage;
	private final WidgetShorterSlider sliderDelayedVehicleReduceDwellTimePercentage;
	private final CheckboxWidgetExtension buttonEarlyVehicleIncreaseDwellTime;
	private final CheckboxWidgetExtension buttonIsManual;
	private final CheckboxWidgetExtension buttonCbtc;
	private final WidgetShorterSlider sliderMaxManualSpeed;
	private TrainSpeedSlider trainSpeedSlider;
	private boolean curved;

	private static final MutableText SELECTED_TRAIN_TEXT = TranslationProvider.GUI_MTR_SELECTED_VEHICLE.getMutableText();
	private static final MutableText MAX_TRAINS_TEXT = TranslationProvider.GUI_MTR_MAX_VEHICLES.getMutableText();
	private static final MutableText ACCELERATION_CONSTANT_TEXT = TranslationProvider.GUI_MTR_ACCELERATION.getMutableText();
	private static final MutableText DECELERATION_CONSTANT_TEXT = TranslationProvider.GUI_MTR_DECELERATION.getMutableText();
	private static final MutableText DELAYED_VEHICLE_SPEED_INCREASE_PERCENTAGE_TEXT = TranslationProvider.GUI_MTR_DELAYED_VEHICLE_SPEED_INCREASE_PERCENTAGE.getMutableText();
	private static final MutableText DELAYED_VEHICLE_REDUCE_DWELL_TIME_PERCENTAGE_TEXT = TranslationProvider.GUI_MTR_DELAYED_VEHICLE_REDUCE_DWELL_TIME_PERCENTAGE.getMutableText();
	private static final MutableText MANUAL_TO_AUTOMATIC_TIME = TranslationProvider.GUI_MTR_MANUAL_TO_AUTOMATIC_TIME.getMutableText();
	private static final MutableText MAX_MANUAL_SPEED = TranslationProvider.GUI_MTR_MAX_MANUAL_SPEED.getMutableText();
	private static final MutableText MAX_TRAIN_SPEED = TranslationProvider.GUI_MTR_MAX_TRAIN_SPEED.getMutableText();
	private static final boolean MAGIC_SPEED_SLIDER = hasMagicSpeedSlider();
	private static final int MAX_TRAINS_TEXT_LENGTH = 3;
	private static final int MAX_TRAINS_WIDTH = 80;
	private static final MathContext TRAIN_SPEED_DISPLAY_PRECISION = new MathContext(15);
	private static final int SLIDER_SCALE = 100_000_000; // 0.01 m/s², including values loaded from the curve editor
	private static final float ACCELERATION_UNIT_CONVERSION_1 = 1000 * 1000; // m/ms^2 to m/s^2
	private static final float ACCELERATION_UNIT_CONVERSION_2 = ACCELERATION_UNIT_CONVERSION_1 * 3.6F; // m/ms^2 to km/h/s

	public SidingScreen(Siding siding, TransportMode transportMode, ScreenExtension previousScreenExtension) {
		super(siding, transportMode, previousScreenExtension, SELECTED_TRAIN_TEXT, MAX_TRAINS_TEXT, ACCELERATION_CONSTANT_TEXT, DECELERATION_CONSTANT_TEXT, DELAYED_VEHICLE_SPEED_INCREASE_PERCENTAGE_TEXT, DELAYED_VEHICLE_REDUCE_DWELL_TIME_PERCENTAGE_TEXT, MANUAL_TO_AUTOMATIC_TIME, transportMode == TransportMode.TRAIN ? MAX_TRAIN_SPEED : MAX_MANUAL_SPEED);
		buttonSelectTrain = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, TextHelper.translatable("selectWorld.edit"), button -> openEditor(false));
		buttonTemplates = new ButtonWidgetExtension(0, 0, 0, SQUARE_SIZE, SidingTemplateScreen.text("button"), button -> openEditor(true));
		textFieldMaxTrains = new TextFieldWidgetExtension(0, 0, 0, SQUARE_SIZE, MAX_TRAINS_TEXT_LENGTH, TextCase.DEFAULT, "\\D", null);
		sliderAccelerationConstant = new WidgetShorterSlider(0, MAX_TRAINS_WIDTH * 2, (int) Math.round((Siding.MAX_ACCELERATION - Siding.MIN_ACCELERATION) * SLIDER_SCALE), SidingScreen::accelerationSliderFormatter, null);
		sliderDecelerationConstant = new WidgetShorterSlider(0, MAX_TRAINS_WIDTH * 2, (int) Math.round((Siding.MAX_ACCELERATION - Siding.MIN_ACCELERATION) * SLIDER_SCALE), SidingScreen::accelerationSliderFormatter, null);
		sliderDelayedVehicleSpeedIncreasePercentage = new WidgetShorterSlider(0, MAX_TRAINS_WIDTH * 2, 100, SidingScreen::percentageFormatter, null);
		sliderDelayedVehicleReduceDwellTimePercentage = new WidgetShorterSlider(0, MAX_TRAINS_WIDTH * 2, 100, SidingScreen::percentageFormatter, null);
		buttonEarlyVehicleIncreaseDwellTime = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> {
		});
		buttonEarlyVehicleIncreaseDwellTime.setMessage2(TranslationProvider.GUI_MTR_EARLY_VEHICLE_INCREASE_DWELL_TIME.getText());
		buttonIsManual = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> {
			if (checked && !textFieldMaxTrains.getText2().equals("1")) {
				textFieldMaxTrains.setText2("1");
			}
			setButtons();
		});
		buttonIsManual.setMessage2(TranslationProvider.GUI_MTR_IS_MANUAL.getText());
		buttonCbtc = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> {});
		buttonCbtc.setMessage2(new Text(TextHelper.translatable("gui.mtr.siding_cbtc").data));
		// MAGIC customises the fifth slider constructor and moves this same widget in init2.
		sliderMaxManualSpeed = new WidgetShorterSlider(0, MAX_TRAINS_WIDTH * 2, isTrainSiding() ? TrainSpeedSlider.MAX_VALUE : RailType.DIAMOND.ordinal(), isTrainSiding() ? this::trainSpeedSliderFormatter : SidingScreen::speedSliderFormatter, null);
		buttonUnlimitedTrains = new CheckboxWidgetExtension(0, 0, 0, SQUARE_SIZE, true, checked -> {
			if (checked) {
				buttonIsManual.setChecked(false);
				setButtons();
			}
			if (checked && !textFieldMaxTrains.getText2().isEmpty()) {
				textFieldMaxTrains.setText2("");
			} else if (!checked && textFieldMaxTrains.getText2().isEmpty()) {
				textFieldMaxTrains.setText2("1");
			}
		});
		buttonUnlimitedTrains.setMessage2(TranslationProvider.GUI_MTR_UNLIMITED_VEHICLES.getText());
		textFieldMaxTrains.setChangedListener2(text -> {
			buttonUnlimitedTrains.setChecked(text.isEmpty());
			if (!text.equals("1")) {
				buttonIsManual.setChecked(false);
				setButtons();
			}
		});
		loadSettings();
	}

	private void openEditor(boolean templates) {
		// The vehicle selector sends the whole siding, even on entry. Include the current edits.
		saveSettings();
		savedRailBase.setMaxManualSpeed(selectedSpeed());
		MinecraftClient.getInstance().openScreen(new Screen(templates ? new SidingTemplateScreen(this) : new VehicleSelectorScreen(savedRailBase, this, this::restoreMagicSpeed)));
	}

	// init2 also runs after visiting a child screen and on resize. Only load values on first open or template application.
	void loadSettings() {
		textFieldMaxTrains.setText2(savedRailBase.getIsUnlimited() ? "" : String.valueOf(savedRailBase.getMaxVehicles()));
		buttonIsManual.setChecked(savedRailBase.getIsManual());
		buttonCbtc.setChecked(savedRailBase.isCbtcEnabled());
		buttonUnlimitedTrains.setChecked(savedRailBase.getIsUnlimited());
		sliderAccelerationConstant.setValue((int) Math.round((savedRailBase.getAcceleration() - Siding.MIN_ACCELERATION) * SLIDER_SCALE));
		sliderDecelerationConstant.setValue((int) Math.round((savedRailBase.getDeceleration() - Siding.MIN_ACCELERATION) * SLIDER_SCALE));
		sliderDelayedVehicleSpeedIncreasePercentage.setValue(savedRailBase.getDelayedVehicleSpeedIncreasePercentage());
		sliderDelayedVehicleReduceDwellTimePercentage.setValue(savedRailBase.getDelayedVehicleReduceDwellTimePercentage());
		buttonEarlyVehicleIncreaseDwellTime.setChecked(savedRailBase.getEarlyVehicleIncreaseDwellTime());
		sliderDwellTimeMin.setValue(savedRailBase.getManualToAutomaticTime() / SECONDS_PER_MINUTE / Utilities.MILLIS_PER_SECOND);
		sliderDwellTimeSec.setValue((savedRailBase.getManualToAutomaticTime() * 2 / Utilities.MILLIS_PER_SECOND) % (SECONDS_PER_MINUTE * 2));
		if (MAGIC_SPEED_SLIDER) {
			restoreMagicSpeed();
		} else if (isTrainSiding()) {
			trainSpeedSlider = new TrainSpeedSlider(savedRailBase.getMaxManualSpeed());
			sliderMaxManualSpeed.setValue(trainSpeedSlider.getInitialValue());
		} else {
			for (final RailType railType : RailType.values()) {
				if (Math.abs(Utilities.kilometersPerHourToMetersPerMillisecond(railType.speedLimit) - savedRailBase.getMaxManualSpeed()) < 0.001) {
					sliderMaxManualSpeed.setValue(railType.ordinal());
					break;
				}
			}
		}
		setButtons();
	}

	@Override
	protected void init2() {
		super.init2();

		if (isTrainSiding()) {
			curved = savedRailBase.getSpeedCurve().length > 0;
			final MutableText label = SpeedCurveScreen.text(curved ? "on" : "off");
			final int curveWidth = GraphicsHolder.getTextWidth(label) + 18;
			final int x = width - SQUARE_SIZE - curveWidth;
			textFieldSavedRailNumber.setWidth2(Math.max(20, x - textFieldSavedRailNumber.getX2() - TEXT_FIELD_PADDING));
			addChild(new ClickableWidget(new ButtonWidgetExtension(x, SQUARE_SIZE, curveWidth, SQUARE_SIZE, label, button -> {
				saveSettings();
				savedRailBase.setMaxManualSpeed(selectedSpeed());
				MinecraftClient.getInstance().openScreen(new Screen(new SpeedCurveScreen(this)));
			})));
		}

		final int buttonWidth = (width - textWidth - SQUARE_SIZE * 2 - TEXT_FIELD_PADDING) / 2;
		IDrawing.setPositionAndWidth(buttonSelectTrain, SQUARE_SIZE + textWidth, SQUARE_SIZE * 2 + TEXT_FIELD_PADDING, buttonWidth);
		IDrawing.setPositionAndWidth(buttonTemplates, SQUARE_SIZE + textWidth + buttonWidth + TEXT_FIELD_PADDING, SQUARE_SIZE * 2 + TEXT_FIELD_PADDING, buttonWidth);
		IDrawing.setPositionAndWidth(buttonUnlimitedTrains, SQUARE_SIZE + textWidth + MAX_TRAINS_WIDTH / 2 + TEXT_FIELD_PADDING * 3 / 2, SQUARE_SIZE * 3 + TEXT_FIELD_PADDING * 3 / 2, width - textWidth - SQUARE_SIZE * 2);
		IDrawing.setPositionAndWidth(textFieldMaxTrains, SQUARE_SIZE + textWidth + TEXT_FIELD_PADDING / 2, SQUARE_SIZE * 3 + TEXT_FIELD_PADDING * 3 / 2, MAX_TRAINS_WIDTH / 2 - TEXT_FIELD_PADDING);
		addChild(new ClickableWidget(buttonSelectTrain));
		addChild(new ClickableWidget(buttonTemplates));

		sliderAccelerationConstant.setX2(SQUARE_SIZE + textWidth);
		sliderAccelerationConstant.setY2(SQUARE_SIZE * 4 + TEXT_FIELD_PADDING * 2);
		sliderAccelerationConstant.setHeight(SQUARE_SIZE);

		sliderDecelerationConstant.setX2(SQUARE_SIZE + textWidth);
		sliderDecelerationConstant.setY2(SQUARE_SIZE * 5 + TEXT_FIELD_PADDING * 2);
		sliderDecelerationConstant.setHeight(SQUARE_SIZE);

		sliderDelayedVehicleSpeedIncreasePercentage.setX2(SQUARE_SIZE + textWidth);
		sliderDelayedVehicleSpeedIncreasePercentage.setY2(SQUARE_SIZE * 6 + TEXT_FIELD_PADDING * 2);
		sliderDelayedVehicleSpeedIncreasePercentage.setHeight(SQUARE_SIZE);

		sliderDelayedVehicleReduceDwellTimePercentage.setX2(SQUARE_SIZE + textWidth);
		sliderDelayedVehicleReduceDwellTimePercentage.setY2(SQUARE_SIZE * 7 + TEXT_FIELD_PADDING * 2);
		sliderDelayedVehicleReduceDwellTimePercentage.setHeight(SQUARE_SIZE);

		IDrawing.setPositionAndWidth(buttonEarlyVehicleIncreaseDwellTime, SQUARE_SIZE, SQUARE_SIZE * 8 + TEXT_FIELD_PADDING * 2, width - textWidth - SQUARE_SIZE * 2);
		IDrawing.setPositionAndWidth(buttonIsManual, SQUARE_SIZE, SQUARE_SIZE * 9 + TEXT_FIELD_PADDING * 2, width - textWidth - SQUARE_SIZE * 2);
		if (isTrainSiding()) {
			final int x = SQUARE_SIZE + Math.max(textWidth, GraphicsHolder.getTextWidth(TranslationProvider.GUI_MTR_IS_MANUAL.getMutableText()) + 30);
			buttonIsManual.setWidth2(x - SQUARE_SIZE);
			IDrawing.setPositionAndWidth(buttonCbtc, x, SQUARE_SIZE * 9 + TEXT_FIELD_PADDING * 2, width - x - SQUARE_SIZE);
			addChild(new ClickableWidget(buttonCbtc));
		}

		sliderMaxManualSpeed.setX2(SQUARE_SIZE + textWidth);
		sliderMaxManualSpeed.setY2(SQUARE_SIZE * 10 + TEXT_FIELD_PADDING * 2);
		sliderMaxManualSpeed.setHeight(SQUARE_SIZE);

		sliderDwellTimeMin.setY2(SQUARE_SIZE * 11 + TEXT_FIELD_PADDING * 2);
		sliderDwellTimeSec.setY2(SQUARE_SIZE * 23 / 2 + TEXT_FIELD_PADDING * 2);

		if (showScheduleControls) {
			addChild(new ClickableWidget(buttonUnlimitedTrains));
			addChild(new ClickableWidget(textFieldMaxTrains));
			addChild(new ClickableWidget(sliderAccelerationConstant));
			addChild(new ClickableWidget(sliderDecelerationConstant));
			addChild(new ClickableWidget(sliderDelayedVehicleSpeedIncreasePercentage));
			addChild(new ClickableWidget(sliderDelayedVehicleReduceDwellTimePercentage));
			addChild(new ClickableWidget(buttonEarlyVehicleIncreaseDwellTime));
			addChild(new ClickableWidget(buttonIsManual));
			addChild(new ClickableWidget(sliderMaxManualSpeed));
		}
	}

	@Override
	public void tick2() {
		super.tick2();
		textFieldMaxTrains.tick2();
	}

	@Override
	public void render(GraphicsHolder graphicsHolder, int mouseX, int mouseY, float delta) {
		super.render(graphicsHolder, mouseX, mouseY, delta);
		graphicsHolder.drawText(SELECTED_TRAIN_TEXT, SQUARE_SIZE, SQUARE_SIZE * 2 + TEXT_FIELD_PADDING + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
		if (showScheduleControls) {
			graphicsHolder.drawText(MAX_TRAINS_TEXT, SQUARE_SIZE, SQUARE_SIZE * 3 + TEXT_FIELD_PADDING * 3 / 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			graphicsHolder.drawText(curved ? SpeedCurveScreen.text("initial_acceleration") : ACCELERATION_CONSTANT_TEXT, SQUARE_SIZE, SQUARE_SIZE * 4 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			graphicsHolder.drawText(curved ? SpeedCurveScreen.text("initial_braking") : DECELERATION_CONSTANT_TEXT, SQUARE_SIZE, SQUARE_SIZE * 5 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			graphicsHolder.drawText(DELAYED_VEHICLE_SPEED_INCREASE_PERCENTAGE_TEXT, SQUARE_SIZE, SQUARE_SIZE * 6 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			graphicsHolder.drawText(DELAYED_VEHICLE_REDUCE_DWELL_TIME_PERCENTAGE_TEXT, SQUARE_SIZE, SQUARE_SIZE * 7 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			// MAGIC supplies the automatic-mode label alongside its relocated slider.
			if (buttonIsManual.isChecked2() || isTrainSiding() && !MAGIC_SPEED_SLIDER) {
				graphicsHolder.drawText(isTrainSiding() ? MAX_TRAIN_SPEED : MAX_MANUAL_SPEED, SQUARE_SIZE, SQUARE_SIZE * 10 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			}
			if (buttonIsManual.isChecked2()) {
				graphicsHolder.drawText(MANUAL_TO_AUTOMATIC_TIME, SQUARE_SIZE, SQUARE_SIZE * 11 + TEXT_FIELD_PADDING * 2 + TEXT_PADDING, ARGB_WHITE, false, GraphicsHolder.getDefaultLight());
			}
		}
	}

	@Override
	public void onClose2() {
		saveSettings();
		// Keep this call in onClose2 for MAGIC's speed conversion mixin.
		savedRailBase.setMaxManualSpeed(selectedSpeed());
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getDashboardInstance()).addSiding(savedRailBase)));
		super.onClose2();
	}

	private void saveSettings() {
		int maxTrains;
		try {
			maxTrains = Math.max(0, Integer.parseInt(textFieldMaxTrains.getText2()));
		} catch (Exception ignored) {
			maxTrains = 0;
		}

		double accelerationConstant;
		try {
			accelerationConstant = Utilities.round(MathHelper.clamp((float) sliderAccelerationConstant.getIntValue() / SLIDER_SCALE + Siding.MIN_ACCELERATION, Siding.MIN_ACCELERATION, Siding.MAX_ACCELERATION), 8);
		} catch (Exception ignored) {
			accelerationConstant = Siding.ACCELERATION_DEFAULT;
		}

		double decelerationConstant;
		try {
			decelerationConstant = Utilities.round(MathHelper.clamp((float) sliderDecelerationConstant.getIntValue() / SLIDER_SCALE + Siding.MIN_ACCELERATION, Siding.MIN_ACCELERATION, Siding.MAX_ACCELERATION), 8);
		} catch (Exception ignored) {
			decelerationConstant = Siding.ACCELERATION_DEFAULT;
		}

		if (buttonIsManual.isChecked2()) {
			savedRailBase.setIsManual(true);
		} else if (buttonUnlimitedTrains.isChecked2()) {
			savedRailBase.setUnlimitedVehicles(true);
		} else {
			savedRailBase.setMaxVehicles(maxTrains);
		}
		savedRailBase.setAcceleration(accelerationConstant);
		savedRailBase.setDeceleration(decelerationConstant);
		savedRailBase.setDelayedVehicleSpeedIncreasePercentage(sliderDelayedVehicleSpeedIncreasePercentage.getIntValue());
		savedRailBase.setDelayedVehicleReduceDwellTimePercentage(sliderDelayedVehicleReduceDwellTimePercentage.getIntValue());
		savedRailBase.setEarlyVehicleIncreaseDwellTime(buttonEarlyVehicleIncreaseDwellTime.isChecked2());
		savedRailBase.setCbtcEnabled(buttonCbtc.isChecked2());
		savedRailBase.setManualToAutomaticTime(sliderDwellTimeMin.getIntValue() * SECONDS_PER_MINUTE * Utilities.MILLIS_PER_SECOND + sliderDwellTimeSec.getIntValue() * Utilities.MILLIS_PER_SECOND / 2);
	}

	private double selectedSpeed() {
		final int value = sliderMaxManualSpeed.getIntValue();
		if (MAGIC_SPEED_SLIDER) {
			// MAGIC uses the last tick for "No limit" and stores that as 1000 km/h.
			return Utilities.kilometersPerHourToMetersPerMillisecond(value >= sliderMaxManualSpeed.getMaxValue() ? 1000 : Math.max(1, value));
		}
		return isTrainSiding() ? trainSpeedSlider.getSpeed(value) : Utilities.kilometersPerHourToMetersPerMillisecond(convertMaxManualSpeed(value).speedLimit);
	}

	void restoreMagicSpeed() {
		// MAGIC restores its per-siding cache at the end of init2, before the child screen returns here.
		if (MAGIC_SPEED_SLIDER) {
			final int max = sliderMaxManualSpeed.getMaxValue();
			final double kmh = savedRailBase.getMaxManualSpeed() * 3600;
			sliderMaxManualSpeed.setValue(kmh <= 0 ? max : (int) Math.max(1, Math.min(max, Math.round(kmh))));
		}
	}

	@Override
	protected TranslationProvider.TranslationHolder getNumberStringKey() {
		return TranslationProvider.GUI_MTR_SIDING_NUMBER;
	}

	private void setButtons() {
		// Keep this first checkbox call: MAGIC redirects it to expose its speed slider.
		sliderMaxManualSpeed.visible = buttonIsManual.isChecked2() || isTrainSiding();
		sliderDwellTimeMin.visible = buttonIsManual.isChecked2();
		sliderDwellTimeSec.visible = buttonIsManual.isChecked2();
	}

	private static String accelerationSliderFormatter(int value) {
		final double valueMeterPerMillisecondSquared = ((double) value / SLIDER_SCALE + Siding.MIN_ACCELERATION);
		return String.format("%s m/s² (%s km/h/s)", Utilities.round(valueMeterPerMillisecondSquared * ACCELERATION_UNIT_CONVERSION_1, 2), Utilities.round(valueMeterPerMillisecondSquared * ACCELERATION_UNIT_CONVERSION_2, 1));
	}

	private static String percentageFormatter(int value) {
		return value + "%";
	}

	private static String speedSliderFormatter(int value) {
		final RailType railType = convertMaxManualSpeed(value);
		return String.format("%s km/h", railType.speedLimit);
	}

	public boolean isTrainSiding() {
		return savedRailBase.getTransportMode() == TransportMode.TRAIN;
	}

	private String trainSpeedSliderFormatter(int value) {
		final double speed = trainSpeedSlider.getSpeed(value);
		return speed == 0 ? TranslationProvider.GUI_MTR_TRAIN_SPEED_DEFAULT.getString() : formatTrainSpeed(speed) + " km/h";
	}

	private static boolean hasMagicSpeedSlider() {
		try {
			// Check the applied mixin, rather than assuming that an installed addon enabled it.
			SidingScreen.class.getDeclaredField("JME_MAX_MANUAL_SPEED_SLIDER_KMH");
			return true;
		} catch (NoSuchFieldException ignored) {
			return false;
		}
	}

	private static String formatTrainSpeed(double metersPerMillisecond) {
		final double kmh = metersPerMillisecond * 3600;
		return kmh > 0 && Double.isFinite(kmh) ? BigDecimal.valueOf(kmh).round(TRAIN_SPEED_DISPLAY_PRECISION).stripTrailingZeros().toPlainString() : "";
	}

	private static RailType convertMaxManualSpeed(int maxManualSpeed) {
		if (maxManualSpeed >= 0 && maxManualSpeed <= RailType.DIAMOND.ordinal()) {
			return RailType.values()[maxManualSpeed];
		} else {
			return RailType.DIAMOND;
		}
	}
}
