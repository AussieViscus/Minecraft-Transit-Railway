package org.mtr.init;

import net.minecraft.world.phys.AABB;
import org.mtr.mapping.holder.BlockEntityType;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.mapper.BlockEntityExtension;
import org.mtr.mod.overhead.OverheadSupport;

import java.util.Set;

/** Forge frustum-tests even globally rendered block entities. Include the full
 * structure and the spans rendered by this foot, without disabling culling
 * for the whole line or loading the remote end of any wire. */
public abstract class OverheadBlockEntityBase extends BlockEntityExtension {

	protected OverheadBlockEntityBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public abstract Set<Long> links();

	@Override
	public AABB getRenderBoundingBox() {
		final BlockPos pos = getPos2();
		final long key = pos.asLong();
		int x1 = pos.getX(), x2 = x1;
		int y1 = pos.getY(), y2 = y1;
		int z1 = pos.getZ(), z2 = z1;
		for (long link : links()) {
			if (link <= key) continue;
			final BlockPos end = BlockPos.fromLong(link);
			x1 = Math.min(x1, end.getX());
			y1 = Math.min(y1, end.getY());
			z1 = Math.min(z1, end.getZ());
			x2 = Math.max(x2, end.getX());
			y2 = Math.max(y2, end.getY());
			z2 = Math.max(z2, end.getZ());
		}
		// Either foot may be an extended portal. Include both setbacks,
		// spacing tolerance, feeder brackets and the old taller handrails.
		final double margin = 2 * OverheadSupport.MAX_PORTAL_REACH + OverheadSupport.TRACK_CENTRES + 3;
		final int height = Math.max(OverheadSupport.LEGACY_BEAM, OverheadSupport.BEAM) + 3;
		return new AABB(x1 - margin, y1 - 1, z1 - margin, x2 + margin + 1, y2 + height, z2 + margin + 1);
	}
}
