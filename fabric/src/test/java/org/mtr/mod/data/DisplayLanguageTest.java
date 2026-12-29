package org.mtr.mod.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayLanguageTest {

	@Test
	void mixedLineClassificationIncludesSupplementaryCharacters() {
		assertFalse(IGui.isCjk(""));
		assertFalse(IGui.isCjk("Flinders Street | 12:30 | Café 🚆"));
		assertFalse(IGui.isCjk("\uD83D A \uDE86"));
		assertTrue(IGui.isCjk("Destination 中環"));
		assertTrue(IGui.isCjk("快速 | 서울"));
		assertTrue(IGui.isCjk("Next " + new String(Character.toChars(0x20000))));
		assertTrue(IGui.isCjk("カタカナ"));
		assertTrue(IGui.isCjk("Platform、1"));
	}
}
