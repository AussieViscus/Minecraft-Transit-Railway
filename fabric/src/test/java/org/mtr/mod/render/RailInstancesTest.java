package org.mtr.mod.render;

import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;
import org.mtr.mapping.holder.Matrix4f;
import org.mtr.mapping.render.object.VertexArray;
import org.mtr.mapping.render.tool.Utilities;
import org.mtr.mapping.render.vertex.VertexAttributeState;

import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RailInstancesTest {

	@Test
	void onlyConsecutivePlacementsWithMatchingLightingAndColourAreCombined() {
		final RailInstances.Call a = placement(0xFFFFFF, 0xF00090, 0);
		final RailInstances.Call b = placement(0xFFFFFF, 0xF00090, 1);
		final RailInstances.Call night = placement(0xFFFFFF, 0x800050, 2);
		final RailInstances.Call tint = placement(0xFFAAAA, 0x800050, 3);
		final RailInstances.Call missing = call(new VertexAttributeState(0xFFAAAA, 0x800050, null));
		final List<RailInstances.Call> calls = Arrays.asList(a, b, night, night, tint, missing, a, b);
		assertEquals(2, RailInstances.runEnd(calls, 0));
		assertEquals(4, RailInstances.runEnd(calls, 2));
		assertEquals(5, RailInstances.runEnd(calls, 4));
		assertEquals(8, RailInstances.runEnd(calls, 6));
	}

	@Test
	void longTracksAreSplitIntoBoundedUploads() {
		final List<RailInstances.Call> calls = Collections.nCopies(2051, placement(-1, 0xF000F0, 2));
		assertEquals(1024, RailInstances.runEnd(calls, 0));
		assertEquals(2048, RailInstances.runEnd(calls, 1024));
		assertEquals(2051, RailInstances.runEnd(calls, 2048));
	}

	@Test
	void eachMatrixMatchesTheSingleDrawAttributeOrderEvenAfterSmallerUploads() {
		final List<RailInstances.Call> calls = Arrays.asList(placement(-1, 0, 1), placement(-1, 0, 2), placement(-1, 0, 3));
		final FloatBuffer instances = BufferUtils.createFloatBuffer(48);
		final FloatBuffer original = FloatBuffer.allocate(16);
		for (int start : new int[]{1, 2, 0}) {
			RailInstances.pack(calls, start, calls.size(), instances);
			assertEquals(0, instances.position());
			assertEquals((calls.size() - start) * 16, instances.remaining());
			for (int i = start; i < calls.size(); i++) {
				Utilities.store(calls.get(i).mtr$getAttributes().matrix4f, original);
				for (int j = 0; j < 16; j++) {
					assertEquals(original.get(j), instances.get());
				}
			}
		}
	}

	private static RailInstances.Call placement(int colour, int light, float offset) {
		final Matrix4f matrix = new Matrix4f(new org.joml.Matrix4f().translation(offset, -5, 32).rotateYXZ(0.6F * offset, -0.03F, 0.1F));
		return call(new VertexAttributeState(colour, light, matrix));
	}

	private static RailInstances.Call call(VertexAttributeState state) {
		return new RailInstances.Call() {
			@Override
			public VertexArray mtr$getVertexArray() {
				// A common identity without creating any OpenGL objects.
				return null;
			}

			@Override
			public VertexAttributeState mtr$getAttributes() {
				return state;
			}
		};
	}
}
