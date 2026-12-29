package org.mtr.init;

import com.mojang.blaze3d.vertex.PoseStack;
import org.mtr.mapping.mapper.GraphicsHolder;

import java.util.function.Consumer;

/** Standalone matrix for preparing optimized meshes before there is a world camera. */
public final class VehicleRenderContext {

	private VehicleRenderContext() {
	}

	public static void use(Consumer<GraphicsHolder> render) {
		GraphicsHolder.createInstanceSafe(new PoseStack(), null, render);
	}
}
