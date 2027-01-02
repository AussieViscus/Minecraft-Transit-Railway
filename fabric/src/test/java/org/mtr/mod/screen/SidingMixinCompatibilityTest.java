package org.mtr.mod.screen;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SidingMixinCompatibilityTest {

	private static final String SLIDER = "org/mtr/mod/screen/WidgetShorterSlider";
	private static final String SLIDER_CONSTRUCTOR = "(IIILjava/util/function/IntFunction;Ljava/util/function/IntConsumer;)V";
	private static final String CHECKBOX = "org/mtr/mapping/mapper/CheckboxWidgetExtension";

	@Test
	void magicCustomisesTheActualSpeedSliderConstructor() throws IOException {
		final ClassNode screen = readScreen();
		assertTrue(screen.fields.stream().anyMatch(field -> field.name.equals("sliderMaxManualSpeed") && field.desc.equals("L" + SLIDER + ";")));

		// MAGIC changes the range and formatter on constructor ordinal 4, then shadows this widget.
		int ordinal = 0;
		for (final AbstractInsnNode instruction : method(screen, "<init>").instructions) {
			if (isCall(instruction, SLIDER, "<init>", SLIDER_CONSTRUCTOR) && ordinal++ == 4) {
				final AbstractInsnNode next = nextInstruction(instruction);
				assertTrue(next instanceof FieldInsnNode);
				assertEquals(Opcodes.PUTFIELD, next.getOpcode());
				assertEquals("sliderMaxManualSpeed", ((FieldInsnNode) next).name);
				return;
			}
		}
		fail("MAGIC's fifth slider constructor target is missing");
	}

	@Test
	void magicCanConvertSpeedWhenClosingTheSiding() throws IOException {
		for (final AbstractInsnNode instruction : method(readScreen(), "onClose2").instructions) {
			if (isCall(instruction, "org/mtr/core/data/Siding", "setMaxManualSpeed", "(D)V")) return;
		}
		fail("MAGIC's speed conversion requires a direct setMaxManualSpeed call in onClose2");
	}

	@Test
	void magicCanRelocateEveryAffectedLabel() throws IOException {
		final Set<Integer> constants = new HashSet<>();
		for (final AbstractInsnNode instruction : method(readScreen(), "render").instructions) {
			if (instruction instanceof IntInsnNode) {
				constants.add(((IntInsnNode) instruction).operand);
			} else if (instruction instanceof LdcInsnNode && ((LdcInsnNode) instruction).cst instanceof Integer) {
				constants.add((Integer) ((LdcInsnNode) instruction).cst);
			}
		}
		// These are MAGIC's required @ModifyConstant targets, including the speed and timeout labels.
		for (final int y : new int[]{114, 134, 154, 214, 234}) {
			assertTrue(constants.contains(y), "Missing label position " + y);
		}
	}

	@Test
	void magicsFirstCheckboxRedirectControlsSpeedVisibility() throws IOException {
		String sliderReceiver = null;
		int checkboxCalls = 0;
		for (final AbstractInsnNode instruction : method(readScreen(), "setButtons").instructions) {
			if (instruction instanceof FieldInsnNode) {
				final FieldInsnNode field = (FieldInsnNode) instruction;
				if (field.getOpcode() == Opcodes.GETFIELD && field.desc.equals("L" + SLIDER + ";")) {
					sliderReceiver = field.name;
				} else if (field.getOpcode() == Opcodes.PUTFIELD && (field.name.equals("visible") || field.name.equals("field_22764"))) {
					// The Fabric release uses the intermediary name for ClickableWidget.visible.
					// The redirected result must reach the speed widget before either dwell-time widget.
					assertEquals("sliderMaxManualSpeed", sliderReceiver);
					assertEquals(1, checkboxCalls);
					return;
				}
			}
			if (isCall(instruction, CHECKBOX, "isChecked2", "()Z")) {
				checkboxCalls++;
			}
		}
		fail("Speed slider visibility assignment is missing");
	}

	private static ClassNode readScreen() throws IOException {
		final ClassNode screen = new ClassNode();
		try (InputStream stream = SidingScreen.class.getResourceAsStream("SidingScreen.class")) {
			assertNotNull(stream);
			new ClassReader(stream).accept(screen, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		}
		return screen;
	}

	private static MethodNode method(ClassNode screen, String name) {
		return screen.methods.stream().filter(method -> method.name.equals(name)).findFirst().orElseThrow(AssertionError::new);
	}

	private static boolean isCall(AbstractInsnNode instruction, String owner, String name, String descriptor) {
		if (!(instruction instanceof MethodInsnNode)) {
			return false;
		}
		final MethodInsnNode call = (MethodInsnNode) instruction;
		return call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor);
	}

	private static AbstractInsnNode nextInstruction(AbstractInsnNode instruction) {
		AbstractInsnNode next = instruction.getNext();
		while (next != null && next.getOpcode() < 0) {
			next = next.getNext();
		}
		return next;
	}
}
