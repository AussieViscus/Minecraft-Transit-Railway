package org.mtr.mod.render;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.holder.Vector3d;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mod.resource.PartCondition;

import javax.annotation.Nullable;
import java.util.function.Consumer;

public class StoredMatrixTransformations {

	public final boolean useDefaultOffset;
	private final ObjectArrayList<Consumer<GraphicsHolder>> transformations = new ObjectArrayList<>();
	private final double initialTranslateX;
	private final double initialTranslateY;
	private final double initialTranslateZ;
	@Nullable
	StoredMatrixTransformations coupler1, coupler2;

	public StoredMatrixTransformations forPart(PartCondition condition) {
		if (condition == PartCondition.COUPLED_END_1 && coupler1 != null) return coupler1;
		if (condition == PartCondition.COUPLED_END_2 && coupler2 != null) return coupler2;
		return this;
	}

	public StoredMatrixTransformations() {
		useDefaultOffset = false;
		initialTranslateX = 0;
		initialTranslateY = 0;
		initialTranslateZ = 0;
	}

	public StoredMatrixTransformations(double initialTranslateX, double initialTranslateY, double initialTranslateZ) {
		useDefaultOffset = true;
		this.initialTranslateX = initialTranslateX;
		this.initialTranslateY = initialTranslateY;
		this.initialTranslateZ = initialTranslateZ;
	}

	private StoredMatrixTransformations(boolean useDefaultOffset, double initialTranslateX, double initialTranslateY, double initialTranslateZ) {
		this.useDefaultOffset = useDefaultOffset;
		this.initialTranslateX = initialTranslateX;
		this.initialTranslateY = initialTranslateY;
		this.initialTranslateZ = initialTranslateZ;
	}

	public void add(Consumer<GraphicsHolder> transformation) {
		transformations.add(transformation);
	}

	public void add(StoredMatrixTransformations storedMatrixTransformations) {
		transformations.addAll(storedMatrixTransformations.transformations);
	}

	public void transform(GraphicsHolder graphicsHolder, Vector3d offset) {
		graphicsHolder.push();
		if (useDefaultOffset) {
			graphicsHolder.translate(initialTranslateX - offset.getXMapped(), initialTranslateY - offset.getYMapped(), initialTranslateZ - offset.getZMapped());
		}
		for (int i = 0; i < transformations.size(); i++) {
			transformations.get(i).accept(graphicsHolder);
		}
	}

	public StoredMatrixTransformations copy() {
		final StoredMatrixTransformations storedMatrixTransformations = new StoredMatrixTransformations(useDefaultOffset, initialTranslateX, initialTranslateY, initialTranslateZ);
		storedMatrixTransformations.transformations.addAll(transformations);
		storedMatrixTransformations.coupler1 = coupler1;
		storedMatrixTransformations.coupler2 = coupler2;
		return storedMatrixTransformations;
	}
}
