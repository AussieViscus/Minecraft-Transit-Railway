package org.mtr.mod.packet;

import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalPresets.Library;
import org.mtr.mod.screen.SignalPresetScreen;

import java.util.LinkedHashMap;
import java.util.Map;

public final class PacketSignalPresetsResponse extends PacketHandler {

	private final long request;
	private final boolean accepted;
	private final Library library;

	PacketSignalPresetsResponse(long request, boolean accepted, Library library) {
		this.request = request;
		this.accepted = accepted;
		this.library = library;
	}

	public PacketSignalPresetsResponse(PacketBufferReceiver buffer) {
		request = buffer.readLong();
		accepted = buffer.readBoolean();
		final Layout layout = Layout.values()[buffer.readInt()];
		final long revision = buffer.readLong();
		final String placement = buffer.readString();
		final Map<String, SignalLampPreset> entries = new LinkedHashMap<>();
		final int count = Math.min(SignalPresets.MAX_NAMES, buffer.readInt());
		for (int i = 0; i < count; i++) entries.put(buffer.readString(), PacketSignalPresets.readColors(buffer, layout));
		library = new Library(layout, revision, placement, entries);
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(request);
		buffer.writeBoolean(accepted);
		buffer.writeInt(library.layout.ordinal());
		buffer.writeLong(library.revision);
		buffer.writeString(library.placement);
		buffer.writeInt(library.saved.size());
		library.saved.forEach((name, lamps) -> {
			buffer.writeString(name);
			for (int value : lamps.encode()) buffer.writeInt(value);
		});
	}

	@Override
	public void runClient() {
		SignalPresetScreen.receive(request, accepted, library);
	}
}
