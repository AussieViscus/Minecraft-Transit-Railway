package org.mtr.mod.render;

import org.mtr.core.data.SimplifiedRoute;
import org.mtr.core.data.SimplifiedRoutePlatform;
import org.mtr.core.data.Station;
import org.mtr.core.operation.ArrivalResponse;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongCollection;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.mapper.BlockEntityRenderer;
import org.mtr.mapping.mapper.DirectionHelper;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.*;
import org.mtr.mod.client.MetroPidCache;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.ArrivalsCacheClient;
import org.mtr.mod.data.IGui;
import org.mtr.mod.data.MetroPid;
import org.mtr.mod.generated.lang.TranslationProvider;

public class RenderPIDS<T extends BlockPIDSBase.BlockEntityBase> extends BlockEntityRenderer<T> implements IGui, Utilities {

	private final float startX;
	private final float startY;
	private final float startZ;
	private final float maxHeight;
	private final float maxWidth;
	private final boolean rotate90;
	private final float textPadding;

	public static final int SWITCH_LANGUAGE_TICKS = 60;
	private static final int STATIONS_PER_PAGE = 10;
	private static final int SWITCH_PAGE_TICKS = 120;
	private static final String[] PASS_LINES = {MetroPid.PASS_TITLE, MetroPid.PASS_LINE_1, MetroPid.PASS_LINE_2};

	public RenderPIDS(Argument dispatcher, float startX, float startY, float startZ, float maxHeight, int maxWidth, boolean rotate90, float textPadding) {
		super(dispatcher);
		this.startX = startX;
		this.startY = startY;
		this.startZ = startZ;
		this.maxHeight = maxHeight;
		this.maxWidth = maxWidth;
		this.rotate90 = rotate90;
		this.textPadding = textPadding;
	}

	@Override
	public int getRenderDistance2() {
		return 2 * super.getRenderDistance2();
	}

	@Override
	public final void render(T entity, float tickDelta, GraphicsHolder graphicsHolder, int light, int overlay) {
		final World world = entity.getWorld2();
		if (world == null) {
			return;
		}

		final BlockPos blockPos = entity.getPos2();
		if (!entity.canStoreData.test(world, blockPos)) {
			return;
		}

		final Direction facing = IBlock.getStatePropertySafe(world, blockPos, DirectionHelper.FACING);

		if (entity.getPlatformIds().isEmpty()) {
			final LongArrayList platformIds = new LongArrayList();
			if (entity instanceof BlockArrivalProjectorBase.BlockEntityArrivalProjectorBase) {
				final Station station = InitClient.findStation(blockPos);
				if (station != null) {
					station.savedRails.forEach(platform -> platformIds.add(platform.getId()));
				}
			} else {
				InitClient.findClosePlatform(entity.getPos2().down(4), 5, platform -> platformIds.add(platform.getId()));
			}
			getArrivalsAndRender(entity, blockPos, facing, platformIds);
		} else {
			getArrivalsAndRender(entity, blockPos, facing, entity.getPlatformIds());
		}
	}

	public void renderText(GraphicsHolder graphicsHolder, String text, int x, int y, int color) {
		graphicsHolder.drawText(text, x, y, color, false, GraphicsHolder.getDefaultLight());
	}

	public String getArrivalString(long arrival, boolean isRealtime, boolean isCjk) {
		if (arrival >= 60) {
			return (isRealtime ? "" : "*") + (isCjk ? TranslationProvider.GUI_MTR_ARRIVAL_MIN_CJK : TranslationProvider.GUI_MTR_ARRIVAL_MIN).getString(arrival / 60);
		} else if (arrival > 0) {
			return (isRealtime ? "" : "*") + (isCjk ? TranslationProvider.GUI_MTR_ARRIVAL_SEC_CJK : TranslationProvider.GUI_MTR_ARRIVAL_SEC).getString(arrival);
		} else {
			return "";
		}
	}

	private void getArrivalsAndRender(T entity, BlockPos blockPos, Direction facing, LongCollection platformIds) {
		final ObjectArrayList<ArrivalResponse> arrivalResponseList = ArrivalsCacheClient.INSTANCE.requestArrivals(platformIds);
		final boolean passing = platformIds.size() == 1 && showsPlatformArrivals(entity) && MetroPidCache.passing(platformIds.iterator().nextLong());
		MainRenderer.scheduleRender(QueuedRenderLayer.TEXT, (graphicsHolder, offset) -> {
			render(entity, blockPos, facing, arrivalResponseList, graphicsHolder, offset, passing);
			if (entity instanceof BlockPIDSHorizontalBase.BlockEntityHorizontalBase) {
				render(entity, blockPos.offset(facing), facing.getOpposite(), arrivalResponseList, graphicsHolder, offset, passing);
			}
		});
	}

	// Leave projectors, continuation pages and custom-message-only signs intact.
	private static boolean showsPlatformArrivals(BlockPIDSBase.BlockEntityBase entity) {
		if (entity instanceof BlockArrivalProjectorBase.BlockEntityArrivalProjectorBase || entity.getDisplayPage() != 0) return false;
		for (int i = 0; i < entity.maxArrivals; i++) if (!entity.getHideArrival(i)) return true;
		return false;
	}

	private void render(T entity, BlockPos blockPos, Direction facing, ObjectArrayList<ArrivalResponse> arrivalResponseList, GraphicsHolder graphicsHolder, Vector3d offset, boolean passing) {
		if (passing) {
			String[] lines = PASS_LINES;
			if (maxHeight > maxWidth) {
				final float wrapWidth = 120 * maxWidth / maxHeight;
				final ObjectArrayList<String> wrapped = new ObjectArrayList<>();
				wrapped.add(MetroPid.PASS_TITLE);
				for (int i = 1; i < PASS_LINES.length; i++) {
					wrapped.add("");
					wrapped.addAll(wrapLines(PASS_LINES[i], wrapWidth));
				}
				lines = wrapped.toArray(new String[0]);
			}
			final float scale = 160 * lines.length / maxHeight;
			final float width = maxWidth * scale / 16;
			position(graphicsHolder, blockPos, facing, offset, 0, scale);
			for (int i = 0; i < lines.length; i++) {
				if (i != 0) graphicsHolder.translate(0, 10, 0);
				if (!lines[i].isEmpty()) renderText(graphicsHolder, lines[i].trim(), i == 0 ? MetroPid.WARNING_YELLOW : entity.textColor(), width, HorizontalAlignment.CENTER);
			}
			graphicsHolder.pop();
			return;
		}
		final float scale = 160 * entity.maxArrivals / maxHeight * textPadding;
		final boolean hasDifferentCarLengths = hasDifferentCarLengths(arrivalResponseList);
		final boolean isSingleArrival = entity instanceof BlockPIDSVerticalSingleArrival1.BlockEntity;
		final int arrivalsPerPage = isSingleArrival ? 1 : entity.alternateLines() ? entity.maxArrivals / 2 : entity.maxArrivals;
		int arrivalIndex = entity.getDisplayPage() * arrivalsPerPage;

		for (int i = 0; i < entity.maxArrivals; i++) {
			final int languageTicks = (int) Math.floor(InitClient.getGameTick()) / SWITCH_LANGUAGE_TICKS;
			final ArrivalResponse arrivalResponse;
			final String customMessage = entity.getMessage(i);
			final String[] destinationSplit;
			final String[] customMessageSplit = customMessage.split("\\|");
			final boolean renderCustomMessage;
			final int languageIndex;

			if (entity.getHideArrival(i)) {
				if (customMessage.isEmpty()) {
					continue;
				}
				arrivalResponse = null;
				destinationSplit = new String[0];
				renderCustomMessage = true;
				languageIndex = languageTicks % customMessageSplit.length;
			} else {
				arrivalResponse = Utilities.getElement(arrivalResponseList, arrivalIndex);
				if (arrivalResponse == null) {
					if (customMessage.isEmpty() || customMessageSplit.length == 0) {
						continue;
					}
					destinationSplit = new String[0];
					renderCustomMessage = true;
					languageIndex = languageTicks % customMessageSplit.length;
				} else {
					final String[] tempDestinationSplit = arrivalResponse.getDestination().split("\\|");
					if (arrivalResponse.getRouteNumber().isEmpty()) {
						destinationSplit = tempDestinationSplit;
					} else {
						final String[] tempNumberSplit = arrivalResponse.getRouteNumber().split("\\|");
						int destinationIndex = 0;
						int numberIndex = 0;
						final ObjectArrayList<String> newDestinations = new ObjectArrayList<>();
						while (true) {
							final String newDestination = String.format("%s %s", tempNumberSplit[numberIndex % tempNumberSplit.length], tempDestinationSplit[destinationIndex % tempDestinationSplit.length]);
							if (newDestinations.contains(newDestination)) {
								break;
							} else {
								newDestinations.add(newDestination);
							}
							destinationIndex++;
							numberIndex++;
						}
						destinationSplit = newDestinations.toArray(new String[0]);
					}
					final int messageCount = destinationSplit.length + (customMessage.isEmpty() ? 0 : customMessageSplit.length);
					renderCustomMessage = languageTicks % messageCount >= destinationSplit.length;
					languageIndex = (languageTicks % messageCount) - (renderCustomMessage ? destinationSplit.length : 0);
					if (!isSingleArrival && (!entity.alternateLines() || i % 2 == 1)) {
						arrivalIndex++;
					}
				}
			}

			position(graphicsHolder, blockPos, facing, offset, i * maxHeight / entity.maxArrivals, scale);

			if (arrivalResponse != null && arrivalResponse.isPidDropOffOnly()) {
				final int line = isSingleArrival ? i - (entity.maxArrivals / 2 - 1) : entity.alternateLines() ? i % 2 : 0;
				if (line == 0 || line == 1) {
					final String warning = !isSingleArrival && !entity.alternateLines() ? MetroPid.DROP_OFF_MESSAGE :
							line == 0 ? MetroPid.DROP_OFF_LINE_1 : MetroPid.DROP_OFF_LINE_2;
					renderText(graphicsHolder, warning, entity.textColor(), maxWidth * scale / 16, HorizontalAlignment.CENTER);
				}
			} else if (renderCustomMessage) {
				renderText(graphicsHolder, customMessageSplit[languageIndex], entity.textColor(), maxWidth * scale / 16, HorizontalAlignment.LEFT);
			} else {
				final long arrival = (arrivalResponse.getArrival() - ArrivalsCacheClient.INSTANCE.getMillisOffset() - System.currentTimeMillis()) / 1000;
				final int color = arrival <= 0 ? entity.textColorArrived() : entity.textColor();
				final String destination = destinationSplit[languageIndex];
				final boolean isCjk = IGui.isCjk(destination);
				final String destinationFormatted;

				switch (arrivalResponse.getCircularState()) {
					case CLOCKWISE:
						destinationFormatted = (isCjk ? TranslationProvider.GUI_MTR_CLOCKWISE_VIA_CJK : TranslationProvider.GUI_MTR_CLOCKWISE_VIA).getString(destination);
						break;
					case ANTICLOCKWISE:
						destinationFormatted = (isCjk ? TranslationProvider.GUI_MTR_ANTICLOCKWISE_VIA_CJK : TranslationProvider.GUI_MTR_ANTICLOCKWISE_VIA).getString(destination);
						break;
					default:
						destinationFormatted = destination;
						break;
				}

				final String carLengthString = (isCjk ? TranslationProvider.GUI_MTR_ARRIVAL_CAR_CJK : TranslationProvider.GUI_MTR_ARRIVAL_CAR).getString(arrivalResponse.getCarCount());
				final String arrivalString = getArrivalString(arrival, arrivalResponse.getRealtime(), isCjk);

				if (isSingleArrival) {
					if (i == 0) {
						final float halfWidth = maxWidth * scale / 16 / 2;
						renderText(graphicsHolder, arrivalString, color, halfWidth, HorizontalAlignment.LEFT);
						graphicsHolder.translate(halfWidth, 0, 0);
						renderText(graphicsHolder, (isCjk ? TranslationProvider.GUI_MTR_PLATFORM_ABBREVIATED_CJK : TranslationProvider.GUI_MTR_PLATFORM_ABBREVIATED).getString(arrivalResponse.getPlatformName()), color, halfWidth, HorizontalAlignment.RIGHT);
					} else if (i == 1) {
						renderText(graphicsHolder, destinationFormatted, color, maxWidth * scale / 16, HorizontalAlignment.LEFT);
					} else if (i == 3) {
						final SimplifiedRoute simplifiedRoute = MinecraftClientData.getInstance().simplifiedRouteIdMap.get(arrivalResponse.getRouteId());
						final ObjectArrayList<SimplifiedRoutePlatform> stations = new ObjectArrayList<>();
						final int callIndex = arrivalResponse.getPidStopIndex() < 0 && simplifiedRoute != null ?
								simplifiedRoute.getPlatformIndex(arrivalResponse.getPlatformId()) : arrivalResponse.getPidStopIndex();
						if (simplifiedRoute != null) {
							for (int j = callIndex + 1; j < simplifiedRoute.getPlatforms().size(); j++) {
								stations.add(simplifiedRoute.getPlatforms().get(j));
							}
						}

						final ObjectArrayList<String> lines = new ObjectArrayList<>();

						if (stations.isEmpty()) {
							lines.addAll(wrapLines((isCjk ? TranslationProvider.GUI_MTR_TERMINATES_HERE_CJK : TranslationProvider.GUI_MTR_TERMINATES_HERE).getString(), maxWidth * scale / 16));
						} else {
							final int callingAtMaxPages = (int) Math.max(Math.ceil(stations.size() / (float) STATIONS_PER_PAGE), 1);
							final int callingAtPage = callingAtMaxPages == 1 ? 0 : (int) Math.floor(InitClient.getGameTick() / SWITCH_PAGE_TICKS) % callingAtMaxPages;
							lines.add((isCjk ? TranslationProvider.GUI_MTR_CALLING_AT_CJK : TranslationProvider.GUI_MTR_CALLING_AT).getString(callingAtPage + 1, callingAtMaxPages));
							for (int j = 0; j < STATIONS_PER_PAGE; j++) {
								final SimplifiedRoutePlatform simplifiedRoutePlatform = Utilities.getElement(stations, j + callingAtPage * STATIONS_PER_PAGE);
								if (simplifiedRoutePlatform != null) {
									final String[] stationNameSplit = simplifiedRoutePlatform.getStationName().split("\\|");
									lines.add(arrivalResponse.isPidPickUpOnly(callIndex + 1 + j + callingAtPage * STATIONS_PER_PAGE) ? "—" : stationNameSplit[languageTicks % stationNameSplit.length]);
								}
							}
						}

						lines.forEach(line -> {
							renderText(graphicsHolder, line, color, maxWidth * scale / 16, stations.isEmpty() ? HorizontalAlignment.CENTER : HorizontalAlignment.LEFT);
							graphicsHolder.translate(0, maxHeight * scale / entity.maxArrivals / 16, 0);
						});
					} else if (i == 15) {
						renderText(graphicsHolder, carLengthString, 0xFF0000, maxWidth * scale / 16, HorizontalAlignment.RIGHT);
					}
				} else {
					if (entity.alternateLines()) {
						if (i % 2 == 0) {
							renderText(graphicsHolder, destinationFormatted, color, maxWidth * scale / 16, HorizontalAlignment.LEFT);
						} else {
							if (hasDifferentCarLengths) {
								renderText(graphicsHolder, carLengthString, 0xFF0000, 32, HorizontalAlignment.LEFT);
								graphicsHolder.translate(32, 0, 0);
							}
							renderText(graphicsHolder, arrivalString, color, maxWidth * scale / 16 - (hasDifferentCarLengths ? 32 : 0), HorizontalAlignment.RIGHT);
						}
					} else {
						final boolean showPlatformNumber = entity instanceof BlockArrivalProjectorBase.BlockEntityArrivalProjectorBase;

						if (entity.showArrivalNumber()) {
							renderText(graphicsHolder, String.valueOf(arrivalIndex), color, 12, HorizontalAlignment.LEFT);
							graphicsHolder.translate(12, 0, 0);
						}

						final float destinationWidth = maxWidth * scale / 16 - 40 - (hasDifferentCarLengths || showPlatformNumber ? showPlatformNumber ? 16 : 32 : 0) - (entity.showArrivalNumber() ? 12 : 0);
						renderText(graphicsHolder, destinationFormatted, color, destinationWidth, HorizontalAlignment.LEFT);
						graphicsHolder.translate(destinationWidth, 0, 0);

						if (hasDifferentCarLengths || showPlatformNumber) {
							if (showPlatformNumber) {
								renderText(graphicsHolder, arrivalResponse.getPlatformName(), color, 16, HorizontalAlignment.LEFT);
								graphicsHolder.translate(16, 0, 0);
							} else {
								renderText(graphicsHolder, carLengthString, 0xFF0000, 32, HorizontalAlignment.LEFT);
								graphicsHolder.translate(32, 0, 0);
							}
						}

						renderText(graphicsHolder, arrivalString, color, 40, HorizontalAlignment.RIGHT);
					}
				}
			}

			graphicsHolder.pop();
		}
	}

	private void position(GraphicsHolder graphicsHolder, BlockPos blockPos, Direction facing, Vector3d offset, float y, float scale) {
		graphicsHolder.push();
		graphicsHolder.translate(blockPos.getX() - offset.getXMapped() + 0.5, blockPos.getY() - offset.getYMapped(), blockPos.getZ() - offset.getZMapped() + 0.5);
		graphicsHolder.rotateYDegrees((rotate90 ? 90 : 0) - facing.asRotation());
		graphicsHolder.rotateZDegrees(180);
		graphicsHolder.translate((startX - 8) / 16, (y - startY) / 16, (startZ - 8) / 16 - SMALL_OFFSET * 2);
		graphicsHolder.scale(1 / scale, 1 / scale, 1 / scale);
	}

	private void renderText(GraphicsHolder graphicsHolder, String text, int color, float availableWidth, HorizontalAlignment horizontalAlignment) {
		graphicsHolder.push();
		final int textWidth = GraphicsHolder.getTextWidth(text);
		if (availableWidth < textWidth) {
			graphicsHolder.scale(textWidth == 0 ? 1 : availableWidth / textWidth, 1, 1);
		}
		renderText(graphicsHolder, text, (int) horizontalAlignment.getOffset(0, Math.min(0, textWidth - availableWidth)), 0, color | ARGB_BLACK);
		graphicsHolder.pop();
	}

	private static boolean hasDifferentCarLengths(ObjectArrayList<ArrivalResponse> arrivalResponseList) {
		int carCount = 0;
		for (final ArrivalResponse arrivalResponse : arrivalResponseList) {
			final int currentCarCount = arrivalResponse.getCarCount();
			if (carCount > 0 && currentCarCount != carCount) {
				return true;
			}
			carCount = currentCarCount;
		}
		return false;
	}

	private static ObjectArrayList<String> wrapLines(String text, float availableWidth) {
		final ObjectArrayList<String> lines = new ObjectArrayList<>();
		final String[] textSplit = text.split("\\s");
		String tempText = "";

		for (final String textPart : textSplit) {
			final String newText = tempText + " " + textPart;
			if (!tempText.isEmpty() && GraphicsHolder.getTextWidth(newText) > availableWidth) {
				lines.add(tempText);
				tempText = textPart;
			} else {
				tempText = newText;
			}
		}

		lines.add(tempText);
		return lines;
	}
}
