package org.mtr.mod.packet;

import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.operation.VehicleLiftResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;

import javax.annotation.Nonnull;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongConsumer;

public final class PacketUpdateVehiclesLifts extends PacketRequestResponseBase {

	public PacketUpdateVehiclesLifts(PacketBufferReceiver packetBufferReceiver) {
		super(packetBufferReceiver);
	}

	public PacketUpdateVehiclesLifts(VehicleLiftResponse vehicleLiftResponse) {
		super(Utilities.getJsonObjectFromData(vehicleLiftResponse).toString());
	}

	private PacketUpdateVehiclesLifts(String content) {
		super(content);
	}

	@Override
	protected void runClientInbound(JsonReader jsonReader) {
		final MinecraftClientData minecraftClientData = MinecraftClientData.getInstance();
		final VehicleLiftResponse vehicleLiftResponse = new VehicleLiftResponse(jsonReader, minecraftClientData);
		if (updateVehiclesOrLifts(minecraftClientData.vehicles, vehicleLiftResponse::iterateVehiclesToKeep, vehicleLiftResponse::iterateVehiclesToUpdate, vehicleUpdate -> new VehicleExtension(vehicleUpdate, minecraftClientData), minecraftClientData::updateVehicleCaches)) {
			minecraftClientData.removeDismountedPlayerInterpolations();
		}
		updateVehiclesOrLifts(minecraftClientData.lifts, vehicleLiftResponse::iterateLiftsToKeep, vehicleLiftResponse::iterateLiftsToUpdate, Function.identity(), minecraftClientData::updateLiftCaches);

		vehicleLiftResponse.iterateSignalBlockUpdates(signalBlockUpdate -> {
			minecraftClientData.railIdToPreBlockedSignalColors.put(signalBlockUpdate.getRailId(), signalBlockUpdate.getPreBlockedSignalColors());
			minecraftClientData.railIdToCurrentlyBlockedSignalColors.put(signalBlockUpdate.getRailId(), signalBlockUpdate.getCurrentlyBlockedSignalColors());
		});
	}

	@Override
	protected PacketRequestResponseBase getInstance(String content) {
		return new PacketUpdateVehiclesLifts(content);
	}

	@Override
	protected SerializedDataBase getDataInstance(JsonReader jsonReader) {
		return new SerializedDataBase() {
			@Override
			public void updateData(ReaderBase readerBase) {
			}

			@Override
			public void serializeData(WriterBase writerBase) {
			}
		};
	}

	@Nonnull
	@Override
	protected String getKey() {
		return OperationProcessor.UPDATE_DATA;
	}

	@Override
	protected PacketRequestResponseBase.ResponseType responseType() {
		return PacketRequestResponseBase.ResponseType.NONE;
	}

	private static <T extends NameColorDataBase, U> boolean updateVehiclesOrLifts(ObjectArraySet<T> dataSet, Consumer<LongConsumer> iterateKeep, Consumer<Consumer<U>> iterateUpdate, Function<U, T> createInstance, BiConsumer<T, T> onChange) {
		final LongOpenHashSet keepIds = new LongOpenHashSet();
		iterateKeep.accept(keepIds::add);

		final Long2ObjectLinkedOpenHashMap<T> updates = new Long2ObjectLinkedOpenHashMap<>();
		iterateUpdate.accept(update -> {
			final T item = createInstance.apply(update);
			updates.put(item.getId(), item);
		});

		final Long2ObjectOpenHashMap<T> previousItems = new Long2ObjectOpenHashMap<>();
		final boolean itemRemoved = dataSet.removeIf(data -> {
			if (keepIds.contains(data.getId()) && !updates.containsKey(data.getId())) {
				return false;
			}
			previousItems.put(data.getId(), data);
			return true;
		});
		for (final T item : updates.values()) {
			dataSet.add(item);
			onChange.accept(previousItems.remove(item.getId()), item);
		}
		previousItems.values().forEach(item -> onChange.accept(item, null));

		return itemRemoved || !updates.isEmpty();
	}
}
