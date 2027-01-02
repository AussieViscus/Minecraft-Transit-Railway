package org.mtr.mod.data;

import org.junit.jupiter.api.Test;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.CompoundTag;
import org.mtr.mod.render.RenderSignalBase;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class SignalNodeConnectionTest {

	@Test
	void magicCanRecogniseAUniversalNodeInTheClientSignalLookup() throws IOException {
		final ClassNode renderer = new ClassNode();
		try (InputStream stream = RenderSignalBase.class.getResourceAsStream("RenderSignalBase.class")) {
			new ClassReader(stream).accept(renderer, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		}
		final var lookup = renderer.methods.stream().filter(method -> method.name.equals("getNodePos")).findFirst().orElseThrow();
		for (final var instruction : lookup.instructions) {
			if (instruction.getOpcode() == Opcodes.INSTANCEOF && ((TypeInsnNode) instruction).desc.equals("org/mtr/mod/block/BlockNode")) return;
		}
		fail("MAGIC 1.7.1 requires a BlockNode check in RenderSignalBase.getNodePos");
	}

	@Test
	void horizontalRadiusAndRailRelativeHeightAreIndependentAndInclusive() {
		final BlockPos node = new BlockPos(-120, -14, 77);
		for (int sign : new int[]{-1, 1}) {
			final int y = node.getY() + sign * 20;
			assertTrue(SignalNodeConnection.inRange(new BlockPos(-100, y, 77), node));
			assertTrue(SignalNodeConnection.inRange(new BlockPos(-132, y, 93), node));
			assertFalse(SignalNodeConnection.inRange(new BlockPos(-132, y + sign, 93), node));
			assertFalse(SignalNodeConnection.inRange(new BlockPos(-100, -14, 78), node));
			assertFalse(SignalNodeConnection.inRange(new BlockPos(-135, -14, 92), node));
		}
		assertFalse(SignalNodeConnection.inRange(new BlockPos(-20, -14, 77), node));
		assertFalse(SignalNodeConnection.inRange(new BlockPos(-29999999, 70, 0), new BlockPos(29999999, 70, 0)));
	}

	@Test
	void eachFaceRoundTripsAndClearsWithoutAffectingTheLinkedJunction() {
		final BlockPos signal = new BlockPos(12, 20, 16);
		final BlockPos front = BlockPos.fromLong(0);
		final BlockPos back = new BlockPos(12, 15, 32);
		final SignalRouteSource source = new SignalRouteSource(new BlockPos(-350, 65, 4), new BlockPos(-400, 65, 4), true, Collections.emptyMap());
		final CompoundTag saved = new CompoundTag();
		source.write(saved, false);
		assertNull(SignalNodeConnection.read(saved, false, signal));
		SignalNodeConnection.write(saved, false, front);
		SignalNodeConnection.write(saved, true, back);
		final CompoundTag loaded = saved.copy();
		assertEquals(front, SignalNodeConnection.read(loaded, false, signal));
		assertEquals(back, SignalNodeConnection.read(loaded, true, signal));
		assertNull(SignalNodeConnection.read(loaded, false, signal.up()), "A pasted post must still respect the height limit");
		SignalNodeConnection.write(loaded, false, null);
		assertNull(SignalNodeConnection.read(loaded, false, signal));
		assertEquals(back, SignalNodeConnection.read(loaded, true, signal));
		assertEquals(source, SignalRouteSource.read(loaded, false));
	}

	@Test
	void brushSelectionIsDimensionBoundAndIndependentOfFaceAndJunctionCopies() {
		final String world = "minecraft/overworld";
		final BlockPos node = BlockPos.fromLong(0);
		final CompoundTag brush = new CompoundTag();
		brush.putLong("mtr_route_junction", 123);
		brush.putLong("mtr_route_junction_approach", 456);
		brush.putString("mtr_route_junction_world", world);
		assertNull(SignalNodeConnection.selected(brush, world));
		SignalNodeConnection.select(brush, world, node);
		assertEquals(123, brush.getLong("mtr_route_junction"));
		assertEquals(456, brush.getLong("mtr_route_junction_approach"));
		SignalBrush.copyFace(brush, new SignalProfiles(SignalAppearance.Layout.TWO.defaults), SignalRouteSource.LOCAL, world, null);
		assertEquals(node, SignalNodeConnection.selected(brush.copy(), world));
		assertNull(SignalNodeConnection.selected(brush, "minecraft/the_end"));
		SignalNodeConnection.select(brush, world, node.up());
		assertEquals(node.up(), SignalNodeConnection.selected(brush, world));
		assertNotNull(SignalBrush.readFace(brush));
	}
}
