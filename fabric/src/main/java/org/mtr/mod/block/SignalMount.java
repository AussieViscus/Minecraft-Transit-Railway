package org.mtr.mod.block;

import org.mtr.core.tool.Vector;
import org.mtr.mapping.holder.*;
import org.mtr.mod.overhead.OverheadSupport;
import org.mtr.mod.structure.StructureSpan;
import org.mtr.mod.structure.StructureSpan.Frame;

import javax.annotation.Nullable;

import static org.mtr.mod.block.BlockOverheadSection.socket;

/** The attachment supplies the rail height and continuous direction. The
 * lamp stays in the clicked cell so brushes, picking and rail lookup agree. */
public final class SignalMount {
	private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
	public enum Kind {
		GANTRY_FACE, TUNNEL_WALL, POST;

		/** A truss face points outwards. On a post or wall the direction
		 * of placement chooses which way along the track the signal faces. */
		float yaw(Frame frame, float reference) {
			final float yaw = (float) Math.toDegrees(Math.atan2(frame.nz, frame.nx));
			return this != GANTRY_FACE && Math.cos(Math.toRadians(reference - yaw)) < -1E-6 ? yaw + 180 : yaw;
		}
	}
	public final Kind kind;
	public final int trackY, bottom, top;
	public final double distance, beamY;
	public final Frame frame;

	private SignalMount(Kind kind, Frame frame, double distance, double beamY, int trackY, @Nullable BlockVictorianSignal.Variant variant) {
		this.kind = kind;
		this.frame = frame;
		this.distance = distance;
		this.beamY = beamY;
		this.trackY = trackY;
		bottom = variant == null || variant.extendsUp ? 0 : -variant.extensionCount();
		top = variant != null && variant.extendsUp ? variant.extensionCount()+1 : 1;
	}

	float yaw(float reference) {
		return kind.yaw(frame, reference);
	}

	/** A loaded beam cell has no model of its own. Its foot, which can be
	 * two chunks away, must be present before an aligned signal can draw. */
	public static boolean waitingForGantry(World world, BlockSignalBase.BlockEntityBase signal) {
		if (signal.mount(world) != null) return false;
		final BlockPos pos = signal.getPos2();
		if (BlockOverheadSection.beamInColumn(world, pos) != null) return true;
		// A side bracket can also straddle the boundary of the beam's chunk.
		for (Direction side : SIDES) {
			final BlockPos neighbour = pos.offset(side);
			if (!world.isChunkLoaded(neighbour.getX() >> 4, neighbour.getZ() >> 4) || BlockOverheadSection.isBeam(world.getBlockState(neighbour))) return true;
		}
		return false;
	}

	@Nullable
	static SignalMount placement(ItemPlacementContext context, BlockSignalBase block) {
		final Direction toward = context.getSide().getOpposite();
		final World world = context.getWorld();
		final BlockPos pos = context.getBlockPos();
		final BlockVictorianSignal.Variant variant = block instanceof BlockVictorianSignal ? ((BlockVictorianSignal) block).variant : null;
		return toward == Direction.UP || toward == Direction.DOWN ? column(world, pos, toward, variant) :
				at(world, pos, pos.offset(toward), variant, true);
	}

	/** A normal post gets no correction. Follow only a continuous stack
	 * terminating on the beam, deck or lining, never a nearby free post. */
	@Nullable
	private static SignalMount column(World world, BlockPos pos, Direction toward, @Nullable BlockVictorianSignal.Variant variant) {
		BlockPos cell = pos;
		for (int i = 0; i < OverheadSupport.LEGACY_BEAM; i++) {
			final BlockPos next = cell.offset(toward);
			final BlockState state = world.getBlockState(next);
			if (!socket(state)) {
				final SignalMount end = at(world, pos, next, variant, false);
				if (end != null || i == 0 || toward != Direction.DOWN) return end;
				// A bridge fascia also accepts a pole beside the parapet.
				final BlockPos side = BlockStructurePart.deckSide(world, cell);
				return side == null ? null : at(world, pos, side, variant, false);
			}
			cell = next;
		}
		return null;
	}

	@Nullable
	static SignalMount find(World world, BlockPos pos, BlockState state) {
		final boolean aligned = BlockSignalBase.isAligned(state);
		final BlockVictorianSignal.Variant variant = state.getBlock().data instanceof BlockVictorianSignal ?
				((BlockVictorianSignal) state.getBlock().data).variant : null;
		if (!aligned && variant == null) return null;
		final Direction up = variant == null ? Direction.UP : variant.extensionDirection();
		final int length = variant != null && BlockVictorianSignal.isExtended(state) ? variant.extensionCount() : 0;
		final BlockState a = world.getBlockState(pos.offset(up.getOpposite())), b = world.getBlockState(pos.offset(up, length + 1));
		if (socket(a) || socket(b) || BlockOverheadSection.isBeam(a) || BlockOverheadSection.isBeam(b)) {
			if (!aligned) return null;
			final SignalMount first = column(world, pos, up.getOpposite(), variant);
			return first != null ? first : column(world, pos, up, variant);
		}
		for (int i = 0; i <= length; i++) {
			final BlockPos part = pos.offset(up, i);
			for (Direction side : SIDES) {
				final SignalMount mount = at(world, pos, part.offset(side), variant, true);
				if (mount != null && (aligned || mount.kind != Kind.POST)) return mount;
			}
		}
		if (!aligned) return null;
		final SignalMount first = column(world, pos, up.getOpposite(), variant);
		return first != null ? first : column(world, pos, up, variant);
	}

	@Nullable
	private static SignalMount at(World world, BlockPos pos, BlockPos support, @Nullable BlockVictorianSignal.Variant variant, boolean side) {
		final BlockState state = world.getBlockState(support);
		final double x = pos.getX()+0.5, z = pos.getZ()+0.5;
		if (BlockOverheadSection.isBeam(state)) {
			final BlockPos base = BlockOverheadSection.root(new BlockView(world.data), support);
			final BlockOverhead.BlockEntity entity = base == null ? null : BlockOverhead.get(world, base);
			if (entity == null) return null;
			final OverheadSupport beam = entity.support();
			if (!beam.kind.isGantry()) return null;
			final double dot = (x-beam.foot.x)*beam.dz - (z-beam.foot.z)*beam.dx;
			final int sign = dot < 0 ? -1 : 1;
			final Frame frame = new Frame(0, new Vector(x, pos.getY(), z), sign*beam.dx, sign*beam.dz, 0, 0);
			return new SignalMount(side ? Kind.GANTRY_FACE : Kind.POST, frame, Math.abs(dot), beam.foot.y + beam.beamHeight - pos.getY(), base.getY(), variant);
		}
		if (!(state.getBlock().data instanceof BlockStructurePart)) return null;
		final int part = IBlock.getStatePropertySafe(state, BlockStructurePart.PART);
		final boolean wall = side && BlockStructurePart.wall(state);
		if (!wall && !BlockStructurePart.deck(state) && (side || part != BlockStructurePart.ROOF && part != BlockStructurePart.LIGHT)) return null;
		final BlockStructure.BlockEntity owner = StructureConstruction.owner(world, support);
		final StructureSpan span = owner == null ? null : owner.span();
		if (span == null) return null;
		final Frame section = span.nearest(x, z);
		final double across = section.across(x, z);
		final int sign = across < 0 ? -1 : 1;
		final Frame frame = new Frame(0, new Vector(x, pos.getY(), z), sign*section.nx, sign*section.nz, 0, 0);
		final double distance = Math.max(0.28, section.width() - StructureSpan.LINING - Math.abs(across));
		return new SignalMount(wall ? Kind.TUNNEL_WALL : Kind.POST, frame, distance, 0, (int) Math.floor(section.point(across, 0).y + 1E-7), variant);
	}

	boolean same(@Nullable SignalMount previous) {
		return previous != null && kind == previous.kind && trackY == previous.trackY && bottom == previous.bottom && top == previous.top &&
				distance == previous.distance && beamY == previous.beamY && frame.nx == previous.frame.nx && frame.nz == previous.frame.nz;
	}
}
