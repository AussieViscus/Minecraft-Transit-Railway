package org.mtr.mod.packet;

import org.mtr.core.operation.DataRequest;
import org.mtr.core.operation.DataResponse;
import org.mtr.core.serializer.JsonReader;
import org.mtr.core.serializer.ReaderBase;
import org.mtr.core.serializer.SerializedDataBase;
import org.mtr.core.serializer.WriterBase;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.tool.Utilities;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mod.client.MinecraftClientData;

import javax.annotation.Nonnull;

public final class PacketRequestData extends PacketRequestResponseBase {

	public static final String VEHICLE_SOUND_DISTANCE = "vehicleSoundDistance";

	public PacketRequestData(PacketBufferReceiver packetBufferReceiver) {
		super(packetBufferReceiver);
	}

	public PacketRequestData(DataRequest dataRequest) {
		this(dataRequest, 0);
	}

	public PacketRequestData(DataRequest dataRequest, int vehicleSoundDistance) {
		this(Utilities.getJsonObjectFromData(new Request(dataRequest, vehicleSoundDistance)).toString());
	}

	/** Allow two chunks of travel between requests. Cap additional live
	 * tracking at 32 chunks. Distant horns have their own cab snapshots. */
	public static long trackingRadius(long view, long sound) {
		return sound <= 0 ? view : Math.max(view, Math.min(480, sound) + 32);
	}

	private PacketRequestData(String content) {
		super(content);
	}

	@Override
	protected void runClientInbound(JsonReader jsonReader) {
		new DataResponse(jsonReader, MinecraftClientData.getInstance()).write();
	}

	@Override
	protected PacketRequestResponseBase getInstance(String content) {
		return new PacketRequestData(content);
	}

	@Override
	protected SerializedDataBase getDataInstance(JsonReader jsonReader) {
		return new Request(new DataRequest(jsonReader), jsonReader.getLong(VEHICLE_SOUND_DISTANCE, 0));
	}

	/** The simulator queue serializes the request a second time on its way
	 * to the operation processor. Preserve the optional field on both hops. */
	static final class Request implements SerializedDataBase {
		private final DataRequest request;
		private long distance;

		Request(DataRequest request, long distance) {
			this.request = request;
			this.distance = distance;
		}

		@Override
		public void updateData(ReaderBase reader) {
			request.updateData(reader);
			distance = reader.getLong(VEHICLE_SOUND_DISTANCE, distance);
		}

		@Override
		public void serializeData(WriterBase writer) {
			request.serializeData(writer);
			if (distance > 0) writer.writeLong(VEHICLE_SOUND_DISTANCE, distance);
		}
	}

	@Nonnull
	@Override
	protected String getKey() {
		return OperationProcessor.GET_DATA;
	}

	@Override
	protected PacketRequestResponseBase.ResponseType responseType() {
		return PacketRequestResponseBase.ResponseType.PLAYER;
	}
}
