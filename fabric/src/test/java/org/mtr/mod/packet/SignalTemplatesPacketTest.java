package org.mtr.mod.packet;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.data.SignalAppearance;
import org.mtr.mod.data.SignalAppearance.Layout;
import org.mtr.mod.data.SignalAppearance.State;
import org.mtr.mod.data.SignalLampPreset;
import org.mtr.mod.data.SignalPathTemplates;
import org.mtr.mod.data.SignalPresets;
import org.mtr.mod.data.SignalPresets.Operation;
import org.mtr.mod.packet.PacketSignalTemplates.Response;

import java.util.Collections;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class SignalTemplatesPacketTest {

	private static final String DIMENSION = "minecraft/overworld";

	@Test
	void allTemplateActionsAndBothLibrariesRoundTripForEachLayout() {
		for (Layout layout : Layout.values()) {
			final int[] colors = layout.defaults.toArray();
			colors[0] = 0x123456;
			colors[1] = SignalAppearance.UNLIT;
			colors[layout.lampCount * State.COOLDOWN_2.ordinal()] = 0x654321;
			final SignalAppearance draft = layout == Layout.VR_INDICATOR ?
					layout.fromArray(colors).withDisplays(State.PROCEED, "\u2192", "008").withDisplays(State.COOLDOWN_2, "Z", "099") : layout.fromArray(colors);
			final SignalPathTemplates.Library library = new SignalPathTemplates.Library(layout, 77, Collections.singletonMap("Loop", draft));
			final SignalPresets.Library presets = new SignalPresets.Library(layout, 99, "Main", Collections.singletonMap("Main", SignalLampPreset.capture(layout.defaults)));
			for (Operation action : new Operation[]{Operation.READ, Operation.SAVE, Operation.UPDATE, Operation.RENAME, Operation.DELETE}) {
				final SignalAppearance appearance = action == Operation.SAVE || action == Operation.UPDATE ? draft : null;
				final PacketSignalTemplates packet = new PacketSignalTemplates(123, DIMENSION, library, action, action == Operation.READ ? "" : "Loop", "New loop", appearance);
				roundTrip(packet, PacketSignalTemplates::new, decoded -> assertTrue(decoded.valid()));
			}
			for (boolean accepted : new boolean[]{false, true}) {
				roundTrip(new Response(123, accepted, library, presets), Response::new, decoded -> {
					assertEquals(77, decoded.snapshot.revision);
					assertEquals(99, decoded.defaults.revision);
					assertEquals("Main", decoded.defaults.placement);
					assertTrue(decoded.defaults.saved.get("Main").matches(layout.defaults));
					final SignalAppearance received = decoded.snapshot.saved.get("Loop");
					assertEquals(0x123456, received.getColor(State.STOP, 0));
					assertEquals(SignalAppearance.UNLIT, received.getColor(State.STOP, 1));
					assertEquals(layout.defaults.getColor(State.COOLDOWN_2, 0), received.getColor(State.COOLDOWN_2, 0));
					if (layout == Layout.VR_INDICATOR) {
						assertEquals("\u2192", received.getLeftDisplay(State.PROCEED));
						assertEquals("008", received.getRightDisplay(State.PROCEED));
						assertEquals("", received.getRightDisplay(State.COOLDOWN_2));
					}
				});
			}
		}
	}

	@Test
	void rejectsPlacementFaceEditsUnknownLayoutsAndInvalidLampOrIndicatorValues() {
		final Layout layout = Layout.VR_INDICATOR;
		final SignalPathTemplates.Library library = new SignalPathTemplates.Library(layout, 0, Collections.emptyMap());
		for (Operation action : new Operation[]{Operation.SELECT_NEW, Operation.APPLY_FACE}) {
			assertFalse(new PacketSignalTemplates(2, DIMENSION, library, action, "Loop", "", layout.defaults).valid());
		}
		assertFalse(new PacketSignalTemplates(2, DIMENSION, library, Operation.SAVE, "Loop", "", Layout.TWO.defaults).valid());
		assertFalse(new PacketSignalTemplates(2, DIMENSION, library, Operation.UPDATE, "Loop", "", null).valid());
		for (int[] invalid : new int[][]{{-1, 0}, {0, -2}, {1, 0x1000000}, {8, '?'}, {9, 42}}) {
			final ByteBuf bytes = encode(out -> {
				out.writeLong(2);
				out.writeString(DIMENSION);
				out.writeInt(invalid[0] == -1 ? Integer.MAX_VALUE : layout.ordinal());
				out.writeInt(Operation.UPDATE.ordinal());
				out.writeLong(0);
				out.writeString("Loop");
				out.writeString("");
				if (invalid[0] >= 0) {
					final int[] data = SignalPathTemplates.encode(layout.defaults);
					data[invalid[0]] = invalid[1];
					for (int value : data) out.writeInt(value);
				}
			});
			try {
				PacketBufferReceiver.receive(bytes, in -> assertFalse(new PacketSignalTemplates(in).valid()), Runnable::run);
			} finally {
				bytes.release();
			}
		}
	}

	private static ByteBuf encode(Consumer<PacketBufferSender> write) {
		final ByteBuf bytes = Unpooled.buffer();
		final PacketBufferSender sender = new PacketBufferSender(() -> bytes);
		write.accept(sender);
		sender.send(buffer -> buffer.setLong(0, 0), Runnable::run);
		return bytes;
	}

	private static <T extends PacketHandler> void roundTrip(T packet, Function<PacketBufferReceiver, T> decode, Consumer<T> verify) {
		final ByteBuf bytes = encode(packet::write);
		try {
			PacketBufferReceiver.receive(bytes, buffer -> {
				final T decoded = decode.apply(buffer);
				verify.accept(decoded);
				final ByteBuf restored = encode(decoded::write);
				try {
					assertEquals(bytes, restored);
				} finally {
					restored.release();
				}
			}, Runnable::run);
		} finally {
			bytes.release();
		}
	}
}
