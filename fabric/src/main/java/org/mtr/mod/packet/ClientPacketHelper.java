package org.mtr.mod.packet;

import org.mtr.core.data.Lift;
import org.mtr.core.data.TransportMode;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.ScreenExtension;
import org.mtr.mod.Init;
import org.mtr.mod.block.*;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.ApproachSpeedOptions;
import org.mtr.mod.data.SignalPaths;
import org.mtr.mod.data.SignalPathNames;
import org.mtr.mod.data.SignalRouteSource;
import org.mtr.mod.screen.*;

import javax.annotation.Nullable;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Since packets are registered serverside, they will fail if any client classes are used (e.g. screens).
 */
public final class ClientPacketHelper {

	public static void openBlockEntityScreen(BlockPos blockPos) {
		getBlockEntity(blockPos, blockEntity -> {
			if (blockEntity.data instanceof BlockTrainAnnouncer.BlockEntity) {
				openScreen(new TrainAnnouncerScreen(blockPos, (BlockTrainAnnouncer.BlockEntity) blockEntity.data), screenExtension -> screenExtension instanceof TrainAnnouncerScreen);
			} else if (blockEntity.data instanceof BlockTrainScheduleSensor.BlockEntity) {
				openScreen(new TrainScheduleSensorScreen(blockPos, (BlockTrainScheduleSensor.BlockEntity) blockEntity.data), screenExtension -> screenExtension instanceof TrainScheduleSensorScreen);
			} else if (blockEntity.data instanceof BlockTrainSensorBase.BlockEntityBase) {
				openScreen(new TrainBasicSensorScreen(blockPos), screenExtension -> screenExtension instanceof TrainBasicSensorScreen);
			} else if (blockEntity.data instanceof BlockRailwaySign.BlockEntity || blockEntity.data instanceof BlockRouteSignBase.BlockEntityBase) {
				openScreen(new RailwaySignScreen(blockPos), screenExtension -> screenExtension instanceof RailwaySignScreen);
			} else if (blockEntity.data instanceof BlockCurveSpeedSign.BlockEntity) {
				openScreen(new CurveSpeedSignScreen(blockPos, ((BlockCurveSpeedSign.BlockEntity) blockEntity.data).getConfig()), screen -> screen instanceof CurveSpeedSignScreen);
			} else if (blockEntity.data instanceof BlockVRSpeedRouteSign.BlockEntity) {
				openScreen(new VRSpeedRouteSignScreen(blockPos, ((BlockVRSpeedRouteSign.BlockEntity) blockEntity.data).getText()), screen -> screen instanceof VRSpeedRouteSignScreen);
			} else if (blockEntity.data instanceof BlockLiftTrackFloor.BlockEntity) {
				openScreen(new LiftTrackFloorScreen(blockPos, (BlockLiftTrackFloor.BlockEntity) blockEntity.data), screenExtension -> screenExtension instanceof LiftTrackFloorScreen);
			} else if (blockEntity.data instanceof BlockDriverKeyDispenser.BlockEntity) {
				openScreen(new DriverKeyDispenserScreen(blockPos, (BlockDriverKeyDispenser.BlockEntity) blockEntity.data), screenExtension -> screenExtension instanceof DriverKeyDispenserScreen);
			} else if (blockEntity.data instanceof BlockEyeCandy.BlockEntity) {
				openScreen(new EyeCandyScreen(blockPos, (BlockEyeCandy.BlockEntity) blockEntity.data), screenExtension -> screenExtension instanceof EyeCandyScreen);
			}
		});
	}

	public static void openSignalScreen(BlockPos blockPos, boolean back) {
		getBlockEntity(blockPos, entity -> {
			if (entity.data instanceof BlockSignalBase.BlockEntityBase) {
				openScreen(new SignalColorScreen(blockPos, (BlockSignalBase.BlockEntityBase) entity.data, back), screen -> screen instanceof SignalColorScreen);
			}
		});
	}

	public static void updateSignalPaths(long requestId, SignalPaths paths, SignalRouteSource source, SignalPathNames names) {
		final Screen current = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (current != null && current.data instanceof SignalRouteScreen) {
			((SignalRouteScreen) current.data).update(requestId, paths, source, names);
		}
	}

	public static void openDashboardScreen(TransportMode transportMode, PacketOpenDashboardScreen.ScreenType screenType, long id) {
		switch (screenType) {
			case STATION:
				openScreen(new EditStationScreen(MinecraftClientData.getDashboardInstance().stationIdMap.get(id), new DashboardScreen(transportMode)), screenExtension -> screenExtension instanceof EditStationScreen);
				break;
			case DEPOT:
				openScreen(new EditDepotScreen(MinecraftClientData.getDashboardInstance().depotIdMap.get(id), transportMode, new DashboardScreen(transportMode)), screenExtension -> screenExtension instanceof EditDepotScreen);
				break;
			case PLATFORM:
				openScreen(new PlatformScreen(MinecraftClientData.getDashboardInstance().platformIdMap.get(id), transportMode, new DashboardScreen(transportMode)), screenExtension -> screenExtension instanceof PlatformScreen);
				break;
			case SIDING:
				openScreen(new SidingScreen(MinecraftClientData.getDashboardInstance().sidingIdMap.get(id), transportMode, new DashboardScreen(transportMode)), screenExtension -> screenExtension instanceof SidingScreen);
				break;
			default:
				openScreen(new DashboardScreen(transportMode), screenExtension -> screenExtension instanceof DashboardScreen);
				break;
		}
	}

	public static void openLiftCustomizationScreen(BlockPos blockPos) {
		for (final Lift lift : MinecraftClientData.getInstance().lifts) {
			if (lift.getFloorIndex(Init.blockPosToPosition(blockPos)) >= 0) {
				MinecraftClient.getInstance().openScreen(new Screen(new LiftCustomizationScreen(lift)));
				break;
			}
		}
	}

	public static void openPIDSConfigScreen(BlockPos blockPos, int maxArrivals) {
		getBlockEntity(blockPos, blockEntity -> {
			if (blockEntity.data instanceof BlockMetroPid.Entity) {
				openScreen(new MetroPidScreen((BlockMetroPid.Entity) blockEntity.data), screen -> screen instanceof MetroPidScreen);
			} else if (blockEntity.data instanceof BlockPIDSBase.BlockEntityBase) {
				openScreen(new PIDSConfigScreen(blockPos, maxArrivals), screenExtension -> screenExtension instanceof PIDSConfigScreen);
			}
		});
	}

	public static void openRailShapeModifierScreen(String railId) {
		openRailShapeModifierScreen(railId, null);
	}

	public static void openRailShapeModifierScreen(String railId, @Nullable BlockPos node) {
		openScreen(new RailModifierScreen(railId, node), screenExtension -> screenExtension instanceof RailModifierScreen);
	}

	public static void updateSignalJunction(long requestId, SignalPaths paths, SignalPathNames names, boolean copied, boolean rejected) {
		final Screen current = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (current != null && current.data instanceof SignalJunctionScreen) {
			((SignalJunctionScreen) current.data).update(requestId, paths, names, rejected);
		} else if (current != null && current.data instanceof RailModifierScreen) {
			((RailModifierScreen) current.data).junctionUpdated(requestId, paths, names, copied);
		}
	}

	public static void updateApproachSpeed(long requestId, ApproachSpeedOptions options, boolean rejected) {
		final Screen current = MinecraftClient.getInstance().getCurrentScreenMapped();
		if (current != null && current.data instanceof ApproachSpeedScreen) {
			((ApproachSpeedScreen) current.data).update(requestId, options, rejected);
		}
	}

	public static void openTicketMachineScreen(int balance) {
		openScreen(new TicketMachineScreen(balance), screenExtension -> screenExtension instanceof TicketMachineScreen);
	}

	private static void openScreen(ScreenExtension screenExtension, Predicate<ScreenExtension> isInstance) {
		final MinecraftClient minecraftClient = MinecraftClient.getInstance();
		final Screen screen = minecraftClient.getCurrentScreenMapped();
		if (screen == null || screen.data instanceof ScreenExtension && !isInstance.test((ScreenExtension) screen.data)) {
			minecraftClient.openScreen(new Screen(screenExtension));
		}
	}

	private static void getBlockEntity(BlockPos blockPos, Consumer<BlockEntity> consumer) {
		final ClientWorld clientWorld = MinecraftClient.getInstance().getWorldMapped();
		if (clientWorld != null) {
			final BlockEntity blockEntity = clientWorld.getBlockEntity(blockPos);
			if (blockEntity != null) {
				consumer.accept(blockEntity);
			}
		}
	}
}
