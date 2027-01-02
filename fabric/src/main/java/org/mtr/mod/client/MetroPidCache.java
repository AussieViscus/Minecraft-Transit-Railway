package org.mtr.mod.client;

import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mod.InitClient;
import org.mtr.mod.data.MetroPid;
import org.mtr.mod.packet.PacketMetroDepartures;

import java.util.*;

public final class MetroPidCache {
	private static final Map<Long, List<MetroPid.Service>> DATA = new HashMap<>();
	private static final Map<Long, String> NAMES = new HashMap<>();
	private static final Map<Long, Long> PASS_ENTRIES = new HashMap<>();
	private static final Set<Long> QUEUED = new LinkedHashSet<>();
	private static long generation, nextUpdate, nextRefresh, offset, lastResponse;

	public static List<MetroPid.Service> request(long[] platforms, boolean station) {
		for (long id : platforms) if (id != 0) QUEUED.add(id);
		final long now = now();
		return station ? MetroPid.rows(platforms, id -> display(id, now)) : display(platforms[0], now);
	}

	private static List<MetroPid.Service> display(long id, long now) {
		return MetroPid.displayRows(NAMES.getOrDefault(id, ""), DATA.getOrDefault(id, Collections.emptyList()), PASS_ENTRIES.getOrDefault(id, 0L), now);
	}

	public static boolean passing(long platform) {
		if (platform == 0) return false;
		QUEUED.add(platform);
		return MetroPid.warnForPass(PASS_ENTRIES.getOrDefault(platform, 0L), now());
	}

	public static String[] names(long[] ids) {
		final String[] names = new String[ids.length];
		for (int i = 0; i < ids.length; i++) names[i] = NAMES.getOrDefault(ids[i], "");
		return names;
	}

	public static void tick() {
		final long gameTime = InitClient.getGameMillis();
		if (gameTime < nextUpdate || QUEUED.isEmpty()) return;
		// Rendering can queue a board just before the player leaves a world.
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.getWorldMapped() == null || client.getPlayerMapped() == null || client.getNetworkHandler() == null) {
			reset();
			return;
		}
		nextUpdate = gameTime + 100;
		// The client can switch on the warning from the preview timestamp.
		// Poll rapidly around entry and clearance, even on an empty board.
		final boolean refresh = gameTime >= nextRefresh;
		final long now = now();
		final long[] pending = QUEUED.stream().filter(id -> {
			final List<MetroPid.Service> rows = DATA.get(id);
			final Long entry = PASS_ENTRIES.get(id);
			return refresh || rows == null || entry != null && entry - now <= 8000 ||
					!rows.isEmpty() && !rows.get(0).dropOffOnly && rows.get(0).expected - now <= 8000;
		}).mapToLong(Long::longValue).toArray();
		if (refresh) {
			nextRefresh = gameTime + 800;
			DATA.keySet().retainAll(QUEUED);
			NAMES.keySet().retainAll(QUEUED);
			PASS_ENTRIES.keySet().retainAll(QUEUED);
			QUEUED.clear();
		}
		for (int i = 0; i < pending.length; i += PacketMetroDepartures.BATCH) {
			final int end = Math.min(pending.length, i + PacketMetroDepartures.BATCH);
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketMetroDepartures(generation, Arrays.copyOfRange(pending, i, end)));
		}
	}

	public static long now() {
		return lastResponse == 0 ? System.currentTimeMillis() : InitClient.getGameMillis() + offset;
	}

	public static void receive(long responseGeneration, long time, long platform, String name, List<MetroPid.Service> services, long passEntry) {
		if (generation != responseGeneration || time < lastResponse) return;
		lastResponse = time;
		offset = time - InitClient.getGameMillis();
		DATA.put(platform, services);
		NAMES.put(platform, name);
		if (passEntry == 0) PASS_ENTRIES.remove(platform);
		else PASS_ENTRIES.put(platform, passEntry);
	}

	public static void reset() {
		generation++;
		nextUpdate = nextRefresh = lastResponse = 0;
		offset = 0;
		QUEUED.clear();
		DATA.clear();
		NAMES.clear();
		PASS_ENTRIES.clear();
	}

	private MetroPidCache() {
	}
}
