package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

class RenderRailsMixinCompatibilityTest {

	private static final String OWNER = "org/mtr/mod/render/RenderRails";
	private static final String PREVIEW = "(Lorg/mtr/mapping/holder/ClientWorld;Lorg/mtr/core/data/Rail;L" + OWNER + "$RenderState;F)V";
	private static final String MODEL = "org/mtr/mod/resource/RailResource";
	private static final String TILT = "(Lorg/mtr/mapping/holder/ClientWorld;L" + MODEL + ";Z[ZLorg/mtr/mapping/holder/BlockPos;DDDDDDDDDD)V";

	@Test
	void drawsStandardRailsThroughMagicsRequiredPreviewHooks() throws IOException {
		// MAGIC injects both HEAD and TAIL at this exact descriptor. An unused overload would load but lose its features.
		final ClassNode renderer = readRenderer();
		assertTrue(renderer.methods.stream().anyMatch(method -> method.name.equals("renderRailStandard") && method.desc.equals(PREVIEW)));
		assertTrue(renderer.methods.stream().filter(method -> !method.name.equals("renderRailStandard")).anyMatch(method -> calls(method, OWNER, "renderRailStandard", PREVIEW)));
	}

	@Test
	void submitsModelPlacementsThroughMagicsTiltRedirect() throws IOException {
		// The addon redirects this invocation to rotate individual rail models, including those drawn in batches.
		final ClassNode renderer = readRenderer();
		final String placementHook = "lambda$renderRailStandard$16";
		final MethodNode target = renderer.methods.stream().filter(method -> method.name.equals(placementHook) && method.desc.equals(TILT)).findFirst().orElseThrow(AssertionError::new);
		assertTrue(calls(target, MODEL, "render", "(Lorg/mtr/mod/render/StoredMatrixTransformations;I)V"));
		assertTrue(renderer.methods.stream().anyMatch(method -> calls(method, OWNER, placementHook, TILT)));
	}

	private static ClassNode readRenderer() throws IOException {
		final ClassNode renderer = new ClassNode();
		try (InputStream stream = RenderRails.class.getResourceAsStream("RenderRails.class")) {
			assertNotNull(stream);
			new ClassReader(stream).accept(renderer, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		}
		return renderer;
	}

	private static boolean calls(MethodNode method, String owner, String name, String descriptor) {
		for (final AbstractInsnNode instruction : method.instructions) {
			if (instruction instanceof MethodInsnNode) {
				final MethodInsnNode call = (MethodInsnNode) instruction;
				if (call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)) {
					return true;
				}
			}
		}
		return false;
	}
}
