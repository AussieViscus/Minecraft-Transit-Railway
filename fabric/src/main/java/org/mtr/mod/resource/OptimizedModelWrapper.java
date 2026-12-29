package org.mtr.mod.resource;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mapping.annotation.MappedMethod;
import org.mtr.mapping.holder.Identifier;
import org.mtr.mapping.mapper.ModelPartExtension;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Objects;
import java.util.stream.Collectors;

public final class OptimizedModelWrapper {
	/**
	 * Used as a fallback texture if a face does not have a texture
	 */
	public static final Identifier WHITE_TEXTURE = new Identifier(Init.MOD_ID, "textures/block/white.png");

	@Nullable
	final OptimizedModel optimizedModel;

	public static OptimizedModelWrapper fromMaterialGroups(@Nullable ObjectArrayList<MaterialGroupWrapper> materialGroupList) {
		if (!OptimizedRenderer.hasOptimizedRendering() || materialGroupList == null) {
			return new OptimizedModelWrapper(null);
		}
		final OptimizedModel model = OptimizedModel.fromMaterialGroups(materialGroupList.stream().map(materialGroup -> materialGroup.materialGroup).filter(Objects::nonNull).collect(Collectors.toList()));
		return new OptimizedModelWrapper(VehiclePreloader.trackUpload(model));
	}

	public static OptimizedModelWrapper fromObjModels(@Nullable ObjectArrayList<ObjModelWrapper> objModels) {
		if (!OptimizedRenderer.hasOptimizedRendering() || objModels == null) {
			return new OptimizedModelWrapper(null);
		}
		final OptimizedModel model = OptimizedModel.fromObjModels(objModels.stream().map(objModel -> objModel.objModel).filter(Objects::nonNull).collect(Collectors.toList()));
		return new OptimizedModelWrapper(VehiclePreloader.trackUpload(model));
	}

	/**
	 * Only called once all transformations for this car have been written.
	 * Both door states can now reuse the static buffers in their original
	 * order. Moving doors and cab controls get independent snapshots above.
	 */
	static OptimizedModelWrapper fromVehicleParts(ObjectArrayList<ObjModelWrapper> parts) {
		if (!VehiclePreloader.shareStaticParts()) {
			return fromObjModels(parts);
		}
		final OptimizedModel[] uploaded = new OptimizedModel[parts.size()];
		for (int i = 0; i < parts.size(); i++) {
			final ObjModelWrapper part = parts.get(i);
			if (part.uploaded == null) {
				part.uploaded = upload(part);
			}
			uploaded[i] = part.uploaded;
		}
		return combine(uploaded);
	}

	static OptimizedModel upload(ObjModelWrapper part) {
		return VehiclePreloader.trackUpload(OptimizedModel.fromObjModels(Collections.singletonList(part.objModel)));
	}

	static OptimizedModelWrapper combine(OptimizedModel[] uploaded) {
		return new OptimizedModelWrapper(new OptimizedModel(uploaded));
	}

	private OptimizedModelWrapper(@Nullable OptimizedModel optimizedModel) {
		this.optimizedModel = optimizedModel;
	}

	public OptimizedModelWrapper(@Nullable OptimizedModelWrapper optimizedModel1, @Nullable OptimizedModelWrapper optimizedModel2) {
		final boolean nonNull1 = optimizedModel1 != null && optimizedModel1.optimizedModel != null;
		final boolean nonNull2 = optimizedModel2 != null && optimizedModel2.optimizedModel != null;
		if (OptimizedRenderer.hasOptimizedRendering()) {
			if (nonNull1 && nonNull2) {
				optimizedModel = new OptimizedModel(optimizedModel1.optimizedModel, optimizedModel2.optimizedModel);
			} else if (nonNull1) {
				optimizedModel = optimizedModel1.optimizedModel;
			} else if (nonNull2) {
				optimizedModel = optimizedModel2.optimizedModel;
			} else {
				optimizedModel = null;
			}
		} else {
			optimizedModel = null;
		}
	}

	public static final class MaterialGroupWrapper {

		@Nullable
		private final OptimizedModel.MaterialGroup materialGroup;

		@MappedMethod
		public MaterialGroupWrapper(OptimizedModel.ShaderType shaderType, Identifier texture) {
			materialGroup = OptimizedRenderer.hasOptimizedRendering() ? new OptimizedModel.MaterialGroup(shaderType, texture) : null;
		}

		@MappedMethod
		public void addCube(ModelPartExtension modelPart, double x, double y, double z, boolean flipped, int light) {
			if (materialGroup != null) {
				materialGroup.addCube(modelPart, x, y, z, flipped, light);
			}
		}
	}

	public static final class ObjModelWrapper {

		public final OptimizedModel.ObjModel objModel;
		@Nullable
		private OptimizedModel uploaded;

		public ObjModelWrapper(OptimizedModel.ObjModel objModel) {
			this.objModel = objModel;
		}

		public void addTransformation(OptimizedModel.ShaderType shaderType, double x, double y, double z, boolean flipped) {
			objModel.addTransformation(shaderType, x, y, z, flipped);
		}
	}
}
