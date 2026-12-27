package org.mtr.mod.data;

import org.mtr.core.data.Position;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Server-thread snapshot. Signal editors see only eligible exits. Node editors can also clear retired names. */
public final class SignalPathNames {

	public static final SignalPathNames EMPTY = new SignalPathNames(null, "", Collections.emptyMap(), "");
	@Nullable public final BlockPos node;
	public final String junction, brush;
	public final Map<Position, String> exits;

	private SignalPathNames(@Nullable BlockPos node, String junction, Map<Position, String> exits, String brush) {
		this.node = node;
		this.junction = junction;
		this.exits = Collections.unmodifiableMap(exits);
		this.brush = brush;
	}

	public static SignalPathNames snapshot(SignalJunctions state, @Nullable BlockPos node, @Nullable Set<Position> visible, @Nullable BlockPos remembered) {
		final Map<Position, String> exits = new HashMap<>();
		if (node != null) state.getNames(node).forEach((end, name) -> {
			if (visible == null || visible.contains(end)) exits.put(end, name);
		});
		return new SignalPathNames(node, node == null ? "" : state.name(node, null), exits, remembered == null ? "" : state.name(remembered, null));
	}

	public void write(PacketBufferSender buffer) {
		buffer.writeBoolean(node != null);
		if (node != null) buffer.writeLong(node.asLong());
		buffer.writeString(junction);
		buffer.writeString(brush);
		buffer.writeInt(exits.size());
		exits.forEach((end, name) -> {
			buffer.writeLong(Init.positionToBlockPos(end).asLong());
			buffer.writeString(name);
		});
	}

	public static SignalPathNames read(PacketBufferReceiver buffer) {
		final BlockPos node = buffer.readBoolean() ? BlockPos.fromLong(buffer.readLong()) : null;
		final String junction = buffer.readString();
		final String brush = buffer.readString();
		final Map<Position, String> exits = new HashMap<>();
		final int count = buffer.readInt();
		for (int i = 0; i < count; i++) exits.put(Init.blockPosToPosition(BlockPos.fromLong(buffer.readLong())), buffer.readString());
		return new SignalPathNames(node, junction, exits, brush);
	}
}
