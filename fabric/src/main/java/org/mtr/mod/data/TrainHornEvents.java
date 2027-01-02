package org.mtr.mod.data;

import org.mtr.core.data.PathData;
import org.mtr.core.data.Position;
import org.mtr.core.data.TrainHorns;
import org.mtr.core.data.Vehicle;
import org.mtr.core.tool.Angle;
import org.mtr.init.StructureBlockEntityBase;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.ServerWorld;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;
import org.mtr.mod.block.BlockStructure;
import org.mtr.mod.client.DriverSeat;
import org.mtr.mod.packet.PacketTrainHorn;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.TunnelBoundary;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;

/** One per dimension. Only immutable positions and identifiers cross the
 * simulator boundary. Never load chunks or inspect Minecraft on its thread. */
public final class TrainHornEvents implements TrainHorns.Dispatcher {
	private final ArrayBlockingQueue<Event> pending = new ArrayBlockingQueue<>(2048);

	@Override
	public int legacyHorns(String model) {
		// Existing VicTrains sidings predate the two optional equipment bits.
		return DriverSeat.forCar(model) == null ? 0 : TrainHorns.LOW | TrainHorns.HIGH;
	}

	@Override
	public void accept(Vehicle train, int car, TrainHorns.Cue cue, @Nullable PathData section) {
		final Position node = section == null ? null : section.reversePositions ? section.getOrderedPosition2() : section.getOrderedPosition1();
		final HornCab source = HornCab.capture(train, car);
		pending.offer(new Event(train.vehicleExtraData.getSidingId(), train.getId(), car, source, cue, node,
				section == null ? null : section.getFacingStart()));
	}

	public void flush(ServerWorld serverWorld) {
		if (pending.isEmpty()) return;
		final World world = new World(serverWorld.data);
		final Set<Long> played = new HashSet<>();
		while (true) {
			final Event event = pending.poll();
			if (event == null) return;
			if (played.contains(event.train)) continue;
			final PacketTrainHorn horn = new PacketTrainHorn(event.siding, event.train, event.car, event.cue != TrainHorns.Cue.DEPARTURE);
			if (horn.broadcast(serverWorld, event.source, null, () -> event.audible(world))) played.add(event.train);
		}
	}

	private static final class Event {
		private final long siding, train;
		private final int car;
		private final HornCab source;
		private final TrainHorns.Cue cue;
		private final Position node;
		private final Angle heading;

		private Event(long siding, long train, int car, HornCab source, TrainHorns.Cue cue, @Nullable Position node, @Nullable Angle heading) {
			this.siding = siding;
			this.train = train;
			this.car = car;
			this.source = source;
			this.cue = cue;
			this.node = node;
			this.heading = heading;
		}

		private boolean audible(World world) {
			if (cue == TrainHorns.Cue.DEPARTURE || cue == TrainHorns.Cue.PASS_PLATFORM) return true;
			if (node == null) return false;
			final BlockPos pos = Init.positionToBlockPos(node);
			if (cue == TrainHorns.Cue.CHECK_NODE) {
				return world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4) && BlockNode.hornRequired(world.getBlockState(pos));
			}
			final TunnelBoundary boundary = new TunnelBoundary(node, heading);
			StructureBlockEntityBase.nearby(world, pos, false, entity -> {
				if (entity instanceof BlockStructure.BlockEntity) {
					final StructureSpan span = ((BlockStructure.BlockEntity) entity).span();
					if (span != null) boundary.include(span);
				}
			});
			return boundary.portal();
		}
	}
}
