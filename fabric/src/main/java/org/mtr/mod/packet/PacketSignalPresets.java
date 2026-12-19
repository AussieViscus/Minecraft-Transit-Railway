package org.mtr.mod.packet;

import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalJunctions;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalPresets.Library;
import org.mtr.mod.data.SignalPresets.Operation;
import org.mtr.mod.data.SignalProfiles;

import javax.annotation.Nullable;
import java.util.UUID;

/** The server supplies player identity and the actual destination. No brush data is transferred. */
public final class PacketSignalPresets extends PacketHandler {

	private final long request, revision, token;
	private final String dimension, name, newName;
	private final Layout layout;
	private final Operation operation;
	@Nullable private final SignalLampPreset lamps;
	@Nullable private final BlockPos pos;
	private final boolean back;

	public PacketSignalPresets(long request, String dimension, Library library, Operation operation, String name, String newName,
							   @Nullable SignalLampPreset lamps, @Nullable BlockPos pos, boolean back, long token) {
		this.request = request;
		this.dimension = dimension;
		layout = library.layout;
		revision = library.revision;
		this.operation = operation;
		this.name = name;
		this.newName = newName;
		this.lamps = lamps;
		this.pos = pos;
		this.back = back;
		this.token = token;
	}

	public PacketSignalPresets(PacketBufferReceiver buffer) {
		request = buffer.readLong();
		dimension = buffer.readString();
		final int type = buffer.readInt(), action = buffer.readInt();
		layout = type < 0 || type >= Layout.values().length ? null : Layout.values()[type];
		operation = action < 0 || action >= Operation.values().length ? null : Operation.values()[action];
		revision = buffer.readLong();
		name = buffer.readString();
		newName = buffer.readString();
		lamps = layout != null && sendsColors() ? readColors(buffer, layout) : null;
		if (operation == Operation.APPLY_FACE && layout != null) {
			pos = BlockPos.fromLong(buffer.readLong());
			back = buffer.readBoolean();
			token = buffer.readLong();
		} else {
			pos = null;
			back = false;
			token = 0;
		}
	}

	private boolean sendsColors() {
		return operation == Operation.SAVE || operation == Operation.UPDATE || operation == Operation.APPLY_FACE;
	}

	@Nullable
	static SignalLampPreset readColors(PacketBufferReceiver buffer, Layout layout) {
		final int[] colors = new int[SignalLampPreset.ROWS * layout.lampCount];
		for (int i = 0; i < colors.length; i++) colors[i] = buffer.readInt();
		return SignalLampPreset.decode(layout, colors);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(request);
		buffer.writeString(dimension);
		buffer.writeInt(layout.ordinal());
		buffer.writeInt(operation.ordinal());
		buffer.writeLong(revision);
		buffer.writeString(name);
		buffer.writeString(newName);
		if (sendsColors()) {
			if (lamps == null || lamps.layout != layout) throw new IllegalArgumentException("Missing or incompatible signal lamps");
			for (int value : lamps.encode()) buffer.writeInt(value);
		}
		if (operation == Operation.APPLY_FACE) {
			buffer.writeLong(pos.asLong());
			buffer.writeBoolean(back);
			buffer.writeLong(token);
		}
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		final World world = player.getEntityWorld();
		if (layout == null || operation == null || !Init.getWorldId(world).equals(dimension) ||
				SignalJunctions.heldBrush(new PlayerEntity(player.data)) == null) return;
		final UUID owner = player.getUuid();
		final SignalPresets presets = SignalPresets.get(server);
		final boolean accepted;
		if (operation == Operation.APPLY_FACE) {
			final ConfigurableSignalEntity signal = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
			accepted = signal != null && signal.getEditToken() == token && apply(signal, presets.getLibrary(owner, layout));
		} else {
			accepted = operation == Operation.READ || presets.edit(owner, layout, revision, operation, name, newName, lamps);
		}
		Init.REGISTRY.sendPacketToClient(player, new PacketSignalPresetsResponse(request, accepted, presets.getLibrary(owner, layout)));
	}

	private boolean apply(ConfigurableSignalEntity signal, Library library) {
		if (lamps == null) return false;
		final SignalAppearance current = signal.getProfiles(back).get(SignalProfiles.DEFAULT_ROUTE);
		final SignalAppearance merged = library.apply(name, revision, lamps, current);
		if (merged == null) return false;
		if (current != merged) signal.setAppearance(back, SignalProfiles.DEFAULT_ROUTE, merged);
		return true;
	}
}
