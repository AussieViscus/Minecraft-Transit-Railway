package org.mtr.mod.packet;

import org.mtr.core.data.Position;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.block.ConfigurableSignalEntity;
import org.mtr.mod.data.*;
import org.mtr.mod.data.SignalBrush.Result;
import org.mtr.mod.item.ItemBrush;

import javax.annotation.Nullable;
import java.util.Objects;

/** The client selects an operation. All copied and pasted settings come from the server. */
public final class PacketSignalBrush extends PacketHandler {

	public enum Action { INSPECT, COPY_PATH, COPY_FACE, COPY_FULL, PASTE_PATH, PASTE_FACE, PASTE_FULL }

	private final long request, token;
	private final String dimension;
	private final BlockPos pos;
	private final boolean back, offHand;
	private final int faceVersion, brushVersion, operation, path;

	public PacketSignalBrush(long request, long token, String dimension, BlockPos pos, boolean back, boolean offHand, int faceVersion, int brushVersion, Action action, int path) {
		this.request = request;
		this.token = token;
		this.dimension = dimension;
		this.pos = pos;
		this.back = back;
		this.offHand = offHand;
		this.faceVersion = faceVersion;
		this.brushVersion = brushVersion;
		this.operation = action.ordinal();
		this.path = path;
	}

	public PacketSignalBrush(PacketBufferReceiver buffer) {
		request = buffer.readLong();
		token = buffer.readLong();
		dimension = buffer.readString();
		pos = BlockPos.fromLong(buffer.readLong());
		back = buffer.readBoolean();
		offHand = buffer.readBoolean();
		faceVersion = buffer.readInt();
		brushVersion = buffer.readInt();
		operation = buffer.readInt();
		path = buffer.readInt();
	}

	@Override
	public void write(PacketBufferSender buffer) {
		buffer.writeLong(request);
		buffer.writeLong(token);
		buffer.writeString(dimension);
		buffer.writeLong(pos.asLong());
		buffer.writeBoolean(back);
		buffer.writeBoolean(offHand);
		buffer.writeInt(faceVersion);
		buffer.writeInt(brushVersion);
		buffer.writeInt(operation);
		buffer.writeInt(path);
	}

	// Ignore live aspect ticks, redstone and the opposite face when checking the user's snapshot.
	public static int version(SignalProfiles profiles, SignalRouteSource source, IntAVLTreeSet filter) {
		final CompoundTag face = new CompoundTag();
		profiles.write(face, false);
		return Objects.hash(profiles.get(SignalProfiles.DEFAULT_ROUTE).layout.name(), face, source, filter);
	}

	public static int version(ConfigurableSignalEntity signal, boolean back) {
		return version(signal.getProfiles(back), signal.getRouteSource(back), signal.getSignalColors(back));
	}

	boolean matches(long currentToken, String world, int face, int brush) {
		return token != 0 && token == currentToken && dimension.equals(world) && faceVersion == face && brushVersion == brush;
	}

	@Nullable
	private ItemStack held(ServerPlayerEntity player, World world, ConfigurableSignalEntity signal) {
		final ItemStack brush = offHand ? player.getOffHandStack() : player.getMainHandStack();
		return brush.getItem().data instanceof ItemBrush && !player.isSpectator() &&
				matches(signal.getEditToken(), Init.getWorldId(world), version(signal, back), Objects.hashCode(brush.getTag())) ? brush : null;
	}

	@Override
	public void runServer(MinecraftServer server, ServerPlayerEntity player) {
		if (operation < 0 || operation >= Action.values().length || !SignalProfiles.isRouteColor(path)) return;
		final World world = player.getEntityWorld();
		final ConfigurableSignalEntity signal = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
		final ItemStack brush = signal == null ? null : held(player, world, signal);
		if (brush == null) {
			reply(player, Result.STALE);
			return;
		}
		final SignalProfiles profiles = signal.getProfiles(back);
		final SignalRouteSource source = signal.getRouteSource(back);
		final SignalAppearance.Layout layout = profiles.get(SignalProfiles.DEFAULT_ROUTE).layout;
		final Action action = Action.values()[operation];
		if (action == Action.INSPECT) {
			final SignalBrush face = SignalBrush.readFace(brush.getTag());
			final SignalJunctions names = SignalJunctions.get(player.getServerWorld());
			final String current = source.junction == null ? "" : names.name(source.junction, null);
			final String copied = face == null || face.source == null || face.source.junction == null || !dimension.equals(face.dimension) ?
					"" : names.name(face.source.junction, null);
			Init.REGISTRY.sendPacketToClient(player, new PacketSignalBrushResponse(request, Result.READY, current, copied));
			return;
		}
		if (action == Action.COPY_PATH) {
			SignalBrush.copyPath(brush.getOrCreateTag(), path, profiles.get(path));
			reply(player, Result.COPIED);
			return;
		}
		if (action == Action.COPY_FACE || action == Action.COPY_FULL) {
			final boolean full = action == Action.COPY_FULL;
			if (full && !source.choices.isEmpty()) validateLink(server, player, world, signal, brush, source, null);
			else {
				SignalBrush.copyFace(brush.getOrCreateTag(), profiles, full ? source : null, dimension, null);
				reply(player, Result.COPIED);
			}
			return;
		}

		final SignalBrush clip = action == Action.PASTE_PATH ? SignalBrush.readPath(brush.getTag(), layout) : SignalBrush.readFace(brush.getTag());
		if (clip == null || action == Action.PASTE_PATH && clip.path != path || action == Action.PASTE_FULL && clip.source == null) {
			reply(player, Result.INVALID);
		} else if (!clip.compatible(layout)) {
			reply(player, Result.LAYOUT);
		} else if (action != Action.PASTE_FULL) {
			apply(player, signal, clip, false);
		} else if (!dimension.equals(clip.dimension)) {
			reply(player, Result.DIMENSION);
		} else if (SignalRouteSource.LOCAL.equals(clip.source)) {
			apply(player, signal, clip, true);
		} else {
			validateLink(server, player, world, signal, brush, clip.source, clip);
		}
	}

	private float angle(World world) {
		return BlockSignalBase.getAngle(world.getBlockState(pos)) + (back ? 270 : 90);
	}

	private void validateLink(MinecraftServer server, ServerPlayerEntity player, World world, ConfigurableSignalEntity signal, ItemStack brush,
							  SignalRouteSource source, @Nullable SignalBrush paste) {
		final SignalNetwork network = Init.getSignalNetwork(world);
		if (network == null) {
			reply(player, Result.JUNCTION);
			return;
		}
		final float angle = angle(world);
		final Position junction = source.junction == null ? null : Init.blockPosToPosition(source.junction);
		final Position approach = source.approach == null ? null : Init.blockPosToPosition(source.approach);
		final Position node = junction == null ? ConfigurableSignalEntity.node(world, pos, angle) : null;
		final IntAVLTreeSet filter = new IntAVLTreeSet(signal.getSignalColors(back));
		final long generation = paste == null ? 0 : signal.beginRouteJunctionEdit(back);
		// Read the simulator graph even for very distant links. No remote world or chunk access.
		network.run(() -> {
			final SignalPaths paths = network.getSignalPaths(node, angle, filter, junction, approach, false, source.choices);
			final Result result = paste == null ? Result.READY : paste.validateSource(dimension, node, paths, filter);
			server.execute(() -> {
				final ConfigurableSignalEntity target = PacketLinkSignalJunction.editingSignal(player, world, pos, back);
				final ItemStack current = target == signal ? held(player, world, signal) : null;
				if (current == null || brush.data != current.data || paste != null && !signal.isCurrentRouteJunctionEdit(back, generation) ||
						junction == null && (angle != angle(world) || !Objects.equals(node, ConfigurableSignalEntity.node(world, pos, angle)))) {
					reply(player, Result.STALE);
				} else if (paste == null) {
					SignalBrush.copyFace(current.getOrCreateTag(), signal.getProfiles(back), SignalBrush.relevant(source, paths, filter), dimension, node);
					reply(player, Result.COPIED);
				} else if (result != Result.READY) {
					reply(player, result);
				} else apply(player, signal, paste, true);
			});
		});
	}

	private void apply(ServerPlayerEntity player, ConfigurableSignalEntity signal, SignalBrush clip, boolean full) {
		clip.pasteAppearances(signal.getProfiles(back));
		if (full) {
			signal.beginRouteJunctionEdit(back);
			signal.setRouteSource(back, clip.source);
		}
		signal.markDirty2();
		reply(player, Result.APPLIED);
	}

	private void reply(ServerPlayerEntity player, Result result) {
		Init.REGISTRY.sendPacketToClient(player, new PacketSignalBrushResponse(request, result, "", ""));
	}
}
