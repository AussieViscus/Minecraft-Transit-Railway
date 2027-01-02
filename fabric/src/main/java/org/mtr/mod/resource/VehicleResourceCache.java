package org.mtr.mod.resource;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.Box;

public final class VehicleResourceCache {

	public final ObjectImmutableList<Box> floors;
	public final ObjectImmutableList<Box> doorways;
	public final boolean hasCoupler1;
	public final boolean hasCoupler2;
	public final Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModels;
	public final Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsDoorsClosed;
	public final Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie1;
	public final Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie2;

	public VehicleResourceCache(
			ObjectImmutableList<Box> floors,
			ObjectImmutableList<Box> doorways,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModels,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsDoorsClosed,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie1,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie2
	) {
		this(floors, doorways, optimizedModels, optimizedModelsDoorsClosed, optimizedModelsBogie1, optimizedModelsBogie2, false, false);
	}

	VehicleResourceCache(
			ObjectImmutableList<Box> floors,
			ObjectImmutableList<Box> doorways,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModels,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsDoorsClosed,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie1,
			Object2ObjectOpenHashMap<PartCondition, OptimizedModelWrapper> optimizedModelsBogie2,
			boolean hasCoupler1, boolean hasCoupler2
	) {
		this.hasCoupler1 = hasCoupler1;
		this.hasCoupler2 = hasCoupler2;
		this.floors = floors;
		this.doorways = doorways;
		this.optimizedModels = optimizedModels;
		this.optimizedModelsDoorsClosed = optimizedModelsDoorsClosed;
		this.optimizedModelsBogie1 = optimizedModelsBogie1;
		this.optimizedModelsBogie2 = optimizedModelsBogie2;
	}
}
