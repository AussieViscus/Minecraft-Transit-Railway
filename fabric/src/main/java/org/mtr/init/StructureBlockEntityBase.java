package org.mtr.init;

import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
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

	protected abstract int lowestPoint();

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
		return Registries.BLOCK.getId(state.getBlock().data).toString();
	}

	public static int variant(BlockState state) {
		return state.getBlock().data.getStateManager().getStates().indexOf(state.data);
	}

	@Nullable
	public static BlockState restore(String key, int variant) {
		final Identifier id = Identifier.tryParse(key);
		if (id == null) return null;
		final List<net.minecraft.block.BlockState> states = Registries.BLOCK.get(id).getStateManager().getStates();
		return variant < 0 || variant >= states.size() ? null : new BlockState(states.get(variant));
	}
}
