package org.mtr.mod.resource;

import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.OptimizedModel;
import org.mtr.mapping.mapper.OptimizedRenderer;
import org.mtr.mod.data.IGui;
import org.mtr.mod.render.FrameBatches;

import javax.annotation.Nullable;

public final class OptimizedRendererWrapper implements IGui {

	@Nullable
	private final OptimizedRenderer optimizedRenderer;
	private boolean uploadingBatch;

	public OptimizedRendererWrapper() {
		this.optimizedRenderer = OptimizedRenderer.hasOptimizedRendering() ? new OptimizedRenderer() : null;
	}

	// A batch uses the same GL state protection and shaders for all of its
	// models. The mappings recompile the shaders on every beginReload().
	void uploadBatch(Runnable upload) {
		beginReload();
		uploadingBatch = true;
		try {
			upload.run();
		} finally {
			uploadingBatch = false;
			finishReload();
		}
	}

	public void beginReload() {
		if (optimizedRenderer != null && !uploadingBatch) {
			optimizedRenderer.beginReload();
		}
	}

	public void finishReload() {
		if (optimizedRenderer != null && !uploadingBatch) {
			optimizedRenderer.finishReload();
		}
	}

	public void queue(OptimizedModelWrapper optimizedModel, GraphicsHolder graphicsHolder, int light) {
		if (optimizedRenderer != null && optimizedModel.optimizedModel != null) {
			optimizedRenderer.queue(optimizedModel.optimizedModel, graphicsHolder, ARGB_WHITE, light);
		}
	}

	void prepare(OptimizedModel model, GraphicsHolder graphics) {
		if (optimizedRenderer != null) {
			optimizedRenderer.queue(model, graphics, ARGB_WHITE, 0);
		}
	}

	public void render(boolean renderTranslucent) {
		if (optimizedRenderer != null) {
			optimizedRenderer.render(renderTranslucent);
		}
	}

	public void finishFrame(boolean renderTranslucent) {
		if ((Object) optimizedRenderer instanceof FrameBatches) {
			((FrameBatches) (Object) optimizedRenderer).mtr$finishFrame(renderTranslucent);
		}
	}
}
