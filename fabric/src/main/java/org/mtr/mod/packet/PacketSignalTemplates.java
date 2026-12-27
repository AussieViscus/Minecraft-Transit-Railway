package org.mtr.mod.packet;

import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.PlayerEntity;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPathTemplates;
import org.mtr.mod.data.SignalPathTemplates.Library;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalPresets.Operation;
import org.mtr.mod.screen.SignalTemplateScreen;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The sender owns the library. Applying a template remains a separate, checked path edit. */
public final class PacketSignalTemplates extends PacketHandler {

	private final long request, revision;
	private final String dimension, name, newName;
	@Nullable private final Layout layout;
	@Nullable private final Operation operation;
	@Nullable private final SignalAppearance appearance;

	public PacketSignalTemplates(long request, String dimension, Library library, Operation operation, String name, String newName, @Nullable SignalAppearance appearance) {
		this.request = request;
		this.dimension = dimension;
		layout = library.layout;
		revision = library.revision;
		this.operation = operation;
		this.name = name;
		this.newName = newName;
		this.appearance = appearance;
	}

	public PacketSignalTemplates(PacketBufferReceiver buffer) {
		request = buffer.readLong();
		dimension = buffer.readString();
		layout = readLayout(buffer);
		final int action = buffer.readInt();
		operation = action < 0 || action >= Operation.values().length ? null : Operation.values()[action];
		revision = buffer.readLong();
		name = buffer.readString();
		newName = buffer.readString();
		appearance = layout != null && sendsAppearance() ? readAppearance(buffer, layout) : null;
	}

	@Nullable
	private static Layout readLayout(PacketBufferReceiver buffer) {
		final int index = buffer.readInt();
		return index < 0 || index >= Layout.values().length ? null : Layout.values()[index];
	}

	@Nullable
	private static SignalAppearance readAppearance(PacketBufferReceiver buffer, Layout layout) {
		final int[] values = new int[SignalPathTemplates.encodedSize(layout)];
		for (int i = 0; i < values.length; i++) values[i] = buffer.readInt();
		return SignalPathTemplates.decode(layout, values);
	}

	private boolean sendsAppearance() {
		return operation == Operation.SAVE || operation == Operation.UPDATE;
	}

	boolean valid() {
		if (layout == null || operation == null || name.length() > SignalPresets.NAME_LENGTH || newName.length() > SignalPresets.NAME_LENGTH) return false;
		if (operation == Operation.READ) return true;
		if (name.isEmpty()) return false;
		if (sendsAppearance()) return appearance != null && appearance.layout == layout;
		return operation == Operation.DELETE || operation == Operation.RENAME && !newName.isEmpty();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		if (!valid()) throw new IllegalArgumentException("Invalid signal template request");
		buffer.writeLong(request);
		buffer.writeString(dimension);
		buffer.writeInt(layout.ordinal());
		buffer.writeInt(operation.ordinal());
		buffer.writeLong(revision);
		buffer.writeString(name);
		buffer.writeString(newName);
		if (sendsAppearance()) {
			for (int value : SignalPathTemplates.encode(appearance)) buffer.writeInt(value);
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		if (!valid() || player.isSpectator() || !Init.getWorldId(player.getEntityWorld()).equals(dimension) ||
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null) return;
		final UUID owner = player.getUuid();
		final SignalPathTemplates templates = SignalPathTemplates.get(server);
		final boolean accepted = operation == Operation.READ || templates.edit(owner, layout, revision, operation, name, newName, appearance);
		Init.REGISTRY.sendPacketToClient(player, new Response(request, accepted, templates.getLibrary(owner, layout), SignalPresets.get(server).getLibrary(owner, layout)));
	}

	public static final class Response extends PacketHandler {

		private final long request;
		private final boolean accepted;
		@Nullable final Library snapshot;
		@Nullable final SignalPresets.Library defaults;

		Response(long request, boolean accepted, Library snapshot, SignalPresets.Library defaults) {
			this.request = request;
			this.accepted = accepted;
			this.snapshot = snapshot;
			this.defaults = defaults;
		}

		public Response(PacketBufferReceiver buffer) {
			request = buffer.readLong();
			accepted = buffer.readBoolean();
			final Layout layout = readLayout(buffer);
			snapshot = layout == null ? null : readTemplates(buffer, layout);
			defaults = snapshot == null ? null : readDefaults(buffer, layout);
		}

		@Nullable
		private static Library readTemplates(PacketBufferReceiver buffer, Layout layout) {
			final long revision = buffer.readLong();
			final int count = buffer.readInt();
			if (count < 0 || count > SignalPresets.MAX_NAMES) return null;
			final Map<String, SignalAppearance> entries = new LinkedHashMap<>();
			for (int i = 0; i < count; i++) entries.put(buffer.readString(), readAppearance(buffer, layout));
			final Library library = new Library(layout, revision, entries);
			return library.saved.size() == count ? library : null;
		}

		@Nullable
		private static SignalPresets.Library readDefaults(PacketBufferReceiver buffer, Layout layout) {
			final long revision = buffer.readLong();
			final String placement = buffer.readString();
			final int count = buffer.readInt();
			if (count < 0 || count > SignalPresets.MAX_NAMES) return null;
			final Map<String, SignalLampPreset> entries = new LinkedHashMap<>();
			for (int i = 0; i < count; i++) entries.put(buffer.readString(), PacketSignalPresets.readColors(buffer, layout));
			final SignalPresets.Library library = new SignalPresets.Library(layout, revision, placement, entries);
			return library.saved.size() == count ? library : null;
		}

		@Override
		public void write(PacketBufferSender buffer) {
			if (snapshot == null || defaults == null || snapshot.layout != defaults.layout) throw new IllegalArgumentException("Invalid signal template snapshot");
			buffer.writeLong(request);
			buffer.writeBoolean(accepted);
			buffer.writeInt(snapshot.layout.ordinal());
			buffer.writeLong(snapshot.revision);
			buffer.writeInt(snapshot.saved.size());
			snapshot.saved.forEach((name, appearance) -> {
				buffer.writeString(name);
				for (int value : SignalPathTemplates.encode(appearance)) buffer.writeInt(value);
			});
			buffer.writeLong(defaults.revision);
			buffer.writeString(defaults.placement);
			buffer.writeInt(defaults.saved.size());
			defaults.saved.forEach((name, lamps) -> {
				buffer.writeString(name);
				for (int value : lamps.encode()) buffer.writeInt(value);
			});
		}

		@Override
		public void runClient() {
			if (snapshot != null && defaults != null) SignalTemplateScreen.receive(request, accepted, snapshot, defaults);
		}
	}
}
