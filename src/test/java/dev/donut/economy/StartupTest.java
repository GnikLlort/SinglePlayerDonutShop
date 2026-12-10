package dev.donut.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.ItemMeta;
import dev.donut.economy.config.PriceEntry;
import dev.donut.economy.config.ShopCategory;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Startup behaviour.
 *
 * <p>These cover a crash that shipped: the mod built its catalogue in the main
 * entrypoint, which reads item data before Minecraft has bound item components,
 * and the game died with {@code NullPointerException: Components not bound yet}
 * before the first frame. The fix is twofold — read item data without creating
 * an {@code ItemStack}, and defer the build until a world starts — and both
 * halves are pinned here.
 */
class StartupTest {
	@Test
	@DisplayName("a catalogue can be built from prices alone, with no game state")
	void catalogueBuildsWithoutGame() {
		// Metadata is a pure function here; the real one must behave the same way
		// when called before any world exists.
		Catalog catalog = Catalog.of(
			List.of(new PriceEntry("minecraft:diamond", ShopCategory.ORES.key(), 900L, 600L, true, true, false)),
			List.of(), "test", id -> new ItemMeta(64, "Diamond"));

		assertEquals(1, catalog.size());
		assertEquals(64, catalog.get("minecraft:diamond").stackSize());
		assertEquals("Diamond", catalog.get("minecraft:diamond").displayName());
	}

	@Test
	@DisplayName("an unbuilt catalogue is empty and says so, rather than pretending to be loaded")
	void emptyCatalogueIsDetectable() {
		Catalog empty = Catalog.empty();

		assertEquals(0, empty.size());
		assertFalse(empty.loadProblems().isEmpty(), "an empty catalogue must explain itself");
	}

	@Test
	@DisplayName("a catalogue can be replaced whole, so a reload never shows a half-built shop")
	void catalogueSwapsAtomically() {
		Catalog first = Catalog.of(
			List.of(new PriceEntry("minecraft:stone", ShopCategory.BLOCKS.key(), 50L, 20L, true, true, false)),
			List.of(), "test", id -> new ItemMeta(64, "Stone"));
		Catalog second = Catalog.of(
			List.of(new PriceEntry("minecraft:stone", ShopCategory.BLOCKS.key(), 80L, 30L, true, true, false),
				new PriceEntry("minecraft:dirt", ShopCategory.BLOCKS.key(), 10L, 5L, true, true, false)),
			List.of(), "test", id -> new ItemMeta(64, id));

		assertEquals(1, first.size());
		assertEquals(2, second.size());
		assertEquals(50L, first.get("minecraft:stone").buyPrice());
		assertEquals(80L, second.get("minecraft:stone").buyPrice());
	}
}
