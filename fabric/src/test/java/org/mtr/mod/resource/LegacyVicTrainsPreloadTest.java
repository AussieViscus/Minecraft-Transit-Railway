package org.mtr.mod.resource;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LegacyVicTrainsPreloadTest {

	@Test
	void matchesOnlyTheCompleteFiveFamilyRegistry() {
		final Map<String, String> folders = LegacyVicTrainsPreload.carFolders();
		assertEquals(19, folders.size());
		assertEquals(5, new HashSet<>(folders.values()).size());
		assertEquals("melbourne_hcmt", folders.get("melbourne_hcmt_9901_cab_2"));
		assertEquals("vline_vlocity", folders.get("vline_vlocity_rear"));
		assertEquals("melbourne_xtrapolis", folders.get("mtr_custom_train_melbourne_xtrapolis_carriage_trailer"));
		assertFalse(folders.containsKey("mtr_custom_train_melbourne_siemens"));
		assertFalse(folders.containsKey("melbourne_hcmt_9002_cab_1"));
	}

	@Test
	void texturesAreScopedToTheKnownCarFoldersAndStartWithTheLargestDecode() {
		final Map<String, String> folders = LegacyVicTrainsPreload.carFolders();
		for (final LegacyVicTrainsPreload.Layout layout : LegacyVicTrainsPreload.Layout.values()) {
			final Set<String> textures = LegacyVicTrainsPreload.legacyTextures(layout);
			assertEquals("mtr:vline_vlocity/interior.png", textures.iterator().next());
			for (final String texture : textures) {
				assertTrue(texture.startsWith("mtr:") && texture.endsWith(".png"));
				assertTrue(folders.containsValue(texture.substring(4, texture.indexOf('/'))));
			}
			textures.clear();
			assertFalse(LegacyVicTrainsPreload.legacyTextures(layout).isEmpty());
		}
	}

	@Test
	void olderPacksHaveDistinctInventories() {
		final Set<String> original = LegacyVicTrainsPreload.legacyTextures(LegacyVicTrainsPreload.Layout.ORIGINAL);
		final Set<String> hcmt = LegacyVicTrainsPreload.legacyTextures(LegacyVicTrainsPreload.Layout.HCMT);
		final Set<String> metro = LegacyVicTrainsPreload.legacyTextures(LegacyVicTrainsPreload.Layout.METRO);
		assertEquals(159, original.size());
		assertEquals(164, hcmt.size());
		assertEquals(88, metro.size());
		assertTrue(hcmt.containsAll(original));
		assertFalse(original.contains("mtr:melbourne_hcmt/saloon_floor_dt.png"));
		assertTrue(metro.contains("mtr:melbourne_hcmt/saloon_floor_dt.png"));
		assertTrue(original.contains("mtr:melbourne_comeng/doormiddle.png"));
		assertFalse(metro.contains("mtr:melbourne_comeng/doormiddle.png"));
	}
}
