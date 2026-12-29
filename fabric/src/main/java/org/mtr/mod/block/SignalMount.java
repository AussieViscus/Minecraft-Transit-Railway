package org.mtr.mod.block;

import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mod.Blocks;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.StructureSpan.Frame;

import javax.annotation.Nullable;

/** Side sockets for Victorian signals. The lamp stays in the clicked cell.
 * Only the bracket reaches back to the actual surveyed wall or truss plane.
 * This keeps brush editing, block picking and node lookup on the same signal. */
public final class SignalMount {
	private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
	public final boolean gantry;
	public final int trackY, bottom, top;
	public final double distance, beamY;
	public final Frame frame;

	private SignalMount(boolean gantry, Frame frame, double distance, double beamY, int trackY, BlockVictorianSignal.Variant variant) {
		this.gantry = gantry;
		this.frame = frame;
		this.distance = distance;
		this.beamY = beamY;
		this.trackY = trackY;
		bottom = variant.extendsUp ? 0 : -variant.extensionCount();
		top = variant.extendsUp ? variant.extensionCount()+1 : 1;
	}

	/** Front of the truss faces the player. Wall signals run parallel to
	 * the track, in whichever of the two directions the player looks. */
	float yaw(float playerYaw) {
		final float yaw = (float) Math.toDegrees(Math.atan2(frame.nz, frame.nx));
		return !gantry && Math.cos(Math.toRadians(playerYaw - yaw)) < -1E-6 ? yaw + 180 : yaw;
	}

	private static boolean vertical(BlockState state) {
		return state.isOf(Blocks.SIGNAL_POLE.get()) || BlockOverheadSection.isBeam(state) ||
				state.getBlock().data instanceof BlockSignalBase || state.getBlock().data instanceof BlockVictorianSignalExtension;
	}

	@Nullable
	static SignalMount find(World world, BlockPos pos, BlockState state) {
		if (!(state.getBlock().data instanceof BlockVictorianSignal)) return null;
		final BlockVictorianSignal.Variant variant = ((BlockVictorianSignal) state.getBlock().data).variant;
		final Direction up = variant.extensionDirection();
		final int length = BlockVictorianSignal.isExtended(state) ? variant.extensionCount() : 0;
		if (vertical(world.getBlockState(pos.offset(up.getOpposite()))) || vertical(world.getBlockState(pos.offset(up, length + 1)))) return null;
		for (int i = 0; i <= length; i++) {
			final BlockPos part = pos.offset(up, i);
			for (Direction side : SIDES) {
				final SignalMount mount = at(world, pos, part.offset(side), variant);
				if (mount != null) return mount;
			}
		}
		return null;
	}

	@Nullable
	static SignalMount at(World world, BlockPos pos, BlockPos support, BlockVictorianSignal.Variant variant) {
		final BlockState state = world.getBlockState(support);
		final double x = pos.getX()+0.5, z = pos.getZ()+0.5;
		final Vector centre = new Vector(x, pos.getY(), z);
		if (BlockOverheadSection.isBeam(state)) {
			final BlockPos base = BlockOverheadSection.root(new BlockView(world.data), support);
			final BlockOverhead.BlockEntity entity = base == null ? null : BlockOverhead.get(world, base);
			if (entity == null) return null;
			final OverheadSupport beam = entity.support();
			final double dot = (x-beam.foot.x)*beam.dz - (z-beam.foot.z)*beam.dx;
			final int sign = dot < 0 ? -1 : 1;
			final Frame frame = new Frame(0, centre, sign*beam.dx, sign*beam.dz, 0, 0);
			return new SignalMount(true, frame, Math.abs(dot), beam.foot.y + beam.beamHeight - pos.getY(), base.getY(), variant);
		}
		if (!BlockStructurePart.wall(state)) return null;
		final BlockStructure.BlockEntity owner = StructureConstruction.owner(world, support);
		final StructureSpan span = owner == null ? null : owner.span();
		if (span == null || !span.settings.tunnel()) return null;
		final Frame wall = span.nearest(x, z);
		final double across = (x-wall.centre.x)*wall.nx + (z-wall.centre.z)*wall.nz;
		final int sign = across < 0 ? -1 : 1;
		final Frame frame = new Frame(0, centre, sign*wall.nx, sign*wall.nz, 0, 0);
		final double distance = Math.max(0.28, wall.width() - StructureSpan.LINING - Math.abs(across));
		return new SignalMount(false, frame, distance, 0, (int) Math.floor(wall.point(across, 0).y + 1E-7), variant);
	}

	boolean same(@Nullable SignalMount previous) {
		return previous != null && gantry == previous.gantry && trackY == previous.trackY && bottom == previous.bottom && top == previous.top &&
				distance == previous.distance && beamY == previous.beamY && frame.nx == previous.frame.nx && frame.nz == previous.frame.nz;
	}
}
