package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.holder.World;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.client.MetroPidCache;
import org.mtr.mod.data.MetroPid;
import org.mtr.mod.data.SignalNetwork;

import java.util.*;

/** Batch visible platforms. Only the first service needs a stopping pattern.
 * For the later rows the server's classification and destination suffice. */
public final class PacketMetroDepartures extends PacketHandler {
	public static final int BATCH = 8;
	private final long generation, now;
	private final long[] ids;
	private final Map<Long, String> names = new HashMap<>();
	private final Map<Long, Long> passEntries = new HashMap<>();
	private final Map<Long, List<MetroPid.Service>> replies = new HashMap<>();

	public PacketMetroDepartures(long generation, long[] ids) {
		this.generation = generation;
		this.ids = ids;
		now = 0;
	}

	public PacketMetroDepartures(PacketMetroDepartures request, MetroPid.Timetable timetable) {
		generation = request.generation;
		ids = request.ids;
		now = timetable.now();
		replies.putAll(timetable.sample(ids));
		for (long id : ids) {
			names.put(id, timetable.platformName(id));
			passEntries.put(id, timetable.passEntryTime(id));
		}
	}

	public PacketMetroDepartures(PacketBufferReceiver buffer) {
		generation = buffer.readLong();
		now = buffer.readLong();
		ids = new long[count(buffer, BATCH)];
		for (int i = 0; i < ids.length; i++) {
			ids[i] = buffer.readLong();
			if (now == 0) continue;
			final String platform = buffer.readString();
			names.put(ids[i], platform);
			passEntries.put(ids[i], buffer.readLong());
			final int size = count(buffer, MetroPid.ROWS);
			final List<MetroPid.Service> rows = new ArrayList<>(size);
			for (int row = 0; row < size; row++) {
				final int color = buffer.readInt();
				if (buffer.readBoolean()) {
					rows.add(MetroPid.Service.dropOffOnly(platform, color));
					continue;
				}
				final String destination = buffer.readString(), description = buffer.readString();
				final boolean terminating = buffer.readBoolean();
				final long scheduled = buffer.readLong(), expected = buffer.readLong();
				final long closingUntil = row == 0 ? buffer.readLong() : 0;
				final int length = row == 0 ? count(buffer, MetroPid.MAX_STOPS) : 0;
				final List<MetroPid.Stop> stops = new ArrayList<>(length);
				for (int j = 0; j < length; j++) stops.add(new MetroPid.Stop(buffer.readString(), buffer.readBoolean()));
				rows.add(new MetroPid.Service(platform, color, destination, terminating, scheduled, expected, closingUntil, stops, description));
			}
			replies.put(ids[i], rows);
		}
	}

	private static int count(PacketBufferReceiver buffer, int max) {
		final int value = buffer.readInt();
		if (value < 0 || value > max) throw new IllegalArgumentException("Invalid Metro display entry count");
		return value;
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(generation);
		buffer.writeLong(now);
		buffer.writeInt(ids.length);
		for (long id : ids) {
			buffer.writeLong(id);
			if (now == 0) continue;
			buffer.writeString(names.get(id));
			buffer.writeLong(passEntries.get(id));
			final List<MetroPid.Service> rows = replies.getOrDefault(id, Collections.emptyList());
			buffer.writeInt(rows.size());
			for (int row = 0; row < rows.size(); row++) {
				final MetroPid.Service service = rows.get(row);
				buffer.writeInt(service.color);
				buffer.writeBoolean(service.dropOffOnly);
				if (service.dropOffOnly) continue;
				buffer.writeString(service.destination);
				buffer.writeString(service.description);
				buffer.writeBoolean(service.terminating);
				buffer.writeLong(service.scheduled);
				buffer.writeLong(service.expected);
				if (row != 0) continue;
				buffer.writeLong(service.closingUntil);
				buffer.writeInt(service.stops.size());
				for (MetroPid.Stop stop : service.stops) {
					buffer.writeString(stop.name);
					buffer.writeBoolean(stop.express);
				}
			}
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		if (now != 0 || ids.length == 0) return;
		final World world = player.getEntityWorld();
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (network == null) return;
		network.run(() -> {
			final PacketMetroDepartures reply = new PacketMetroDepartures(this, network.timetable);
			server.execute(() -> {
				if (player.getEntityWorld().data == world.data) Init.REGISTRY.sendPacketToClient(player, reply);
			});
		});
	}

	@Override
	public void runClient() {
		replies.forEach((id, rows) -> MetroPidCache.receive(generation, now, id, names.get(id), rows, passEntries.get(id)));
	}
}
