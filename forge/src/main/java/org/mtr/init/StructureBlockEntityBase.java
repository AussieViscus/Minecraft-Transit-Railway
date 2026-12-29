package org.mtr.init;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import org.mtr.mapping.holder.*;
import org.mtr.mapping.mapper.BlockEntityExtension;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/** Loader-specific access to loaded section owners and vanilla terrain
 * palettes. Numeric global block state IDs must not be saved in a world. */
public abstract class StructureBlockEntityBase extends BlockEntityExtension {

	protected StructureBlockEntityBase(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	public static void nearby(World world, BlockPos pos, boolean load, Consumer<StructureBlockEntityBase> callback) {
		for (int x = (pos.getX() - 15) >> 4; x <= (pos.getX() + 15) >> 4; x++) {
			for (int z = (pos.getZ() - 15) >> 4; z <= (pos.getZ() + 15) >> 4; z++) {
				if (load && !world.isClient() || world.isChunkLoaded(x, z)) {
					world.getChunk(x, z).data.getBlockEntities().values().forEach(entity -> {
						if (entity instanceof StructureBlockEntityBase) callback.accept((StructureBlockEntityBase) entity);
					});
				}
			}
		}
	}

	public static String key(BlockState state) {
		return BuiltInRegistries.BLOCK.getKey(state.getBlock().data).toString();
	}

	public static int variant(BlockState state) {
		return state.getBlock().data.getStateDefinition().getPossibleStates().indexOf(state.data);
	}

	@Nullable
	public static BlockState restore(String key, int variant) {
		final ResourceLocation id = ResourceLocation.tryParse(key);
		if (id == null) return null;
		final List<net.minecraft.world.level.block.state.BlockState> states = BuiltInRegistries.BLOCK.get(id).getStateDefinition().getPossibleStates();
		return variant < 0 || variant >= states.size() ? null : new BlockState(states.get(variant));
	}

	protected abstract int lowestPoint();

	@Override
	public AABB getRenderBoundingBox() {
		final BlockPos pos = getPos2();
		return new AABB(pos.getX() - 14, lowestPoint() - 1, pos.getZ() - 14, pos.getX() + 15, pos.getY() + 21, pos.getZ() + 15);
	}
}
