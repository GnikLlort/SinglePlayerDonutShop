package dev.donut.economy.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The catalogue that ships with the mod.
 *
 * <p>These are the checks that catch a typo in {@link DatabaseDefaults} before a
 * player does: a preset with no prices, a double quote instead of a single one,
 * a sell price above the buy price (which would let a player print money by
 * buying and immediately selling), or a duplicate item.
 */
class DatabaseDefaultsTest {
	@ParameterizedTest
	@EnumSource(DatabaseDefaults.Preset.class)
	@DisplayName("every preset has a usable catalogue")
	void everyPresetIsUsable(DatabaseDefaults.Preset preset) {
		List<PriceEntry> catalogue = DatabaseDefaults.catalogue(preset);

		assertTrue(catalogue.size() >= 40, preset + " should offer a real shop, not a stub");
		for (PriceEntry entry : catalogue) {
			assertTrue(entry.itemId().startsWith("minecraft:"), "ids are namespaced: " + entry.itemId());
			assertTrue(ShopCategory.byKey(entry.categoryId()) != null,
				entry.itemId() + " names an unknown category " + entry.categoryId());
			assertTrue(entry.buyPrice() >= 0, entry.itemId() + " has a negative buy price");
			assertTrue(entry.sellPrice() >= 0, entry.itemId() + " has a negative sell price");
		}
	}

	@Test
	@DisplayName("no item is declared twice")
	void noDuplicateItems() {
		// This is checked on the declared lines rather than the built catalogue:
		// building collapses duplicates, which is exactly how a second
		// end_stone line with null prices once zeroed the real one.
		List<String> seen = new ArrayList<>();
		List<String> duplicates = new ArrayList<>();
		for (String itemId : DatabaseDefaults.allItemIds()) {
			if (!seen.add(itemId)) {
				duplicates.add(itemId);
			}
		}
		assertTrue(duplicates.isEmpty(), "declared more than once: " + duplicates);
	}

	@ParameterizedTest
	@EnumSource(DatabaseDefaults.Preset.class)
	@DisplayName("selling never pays more than buying, or the shop prints money")
	void sellPriceNeverBeatsBuyPrice(DatabaseDefaults.Preset preset) {
		for (PriceEntry entry : DatabaseDefaults.catalogue(preset)) {
			if (entry.buyPrice() > 0 && entry.sellPrice() > 0) {
				assertTrue(entry.sellPrice() <= entry.buyPrice(),
					entry.itemId() + " sells for more than it costs: " + entry.sellPrice() + " > "
						+ entry.buyPrice());
				assertTrue(entry.sellPrice() < entry.buyPrice(),
					entry.itemId() + " sells for exactly what it costs, which is a free loop");
			}
		}
	}

	@Test
	@DisplayName("the presets actually differ, so the setting means something")
	void presetsDiffer() {
		long historical = DatabaseDefaults.catalogue(DatabaseDefaults.Preset.HISTORICAL).stream()
			.mapToLong(PriceEntry::buyPrice).sum();
		long balanced = DatabaseDefaults.catalogue(DatabaseDefaults.Preset.BALANCED).stream()
			.mapToLong(PriceEntry::buyPrice).sum();
		assertTrue(historical > balanced, "the balanced preset should be cheaper than the historical one");
	}

	@Test
	@DisplayName("the historical preset divides bundle quotes instead of quoting the bundle once")
	void bundlePricesAreSplit() {
		PriceEntry endStone = DatabaseDefaults
			.catalogueById(DatabaseDefaults.Preset.HISTORICAL)
			.get("minecraft:end_stone");

		assertTrue(endStone != null, "end stone should be in the catalogue");
		// The reference quote was "End Stone (16) — $128", so one is $8.
		assertEquals(800L, endStone.buyPrice());
	}

	@Test
	@DisplayName("an unknown preset name falls back instead of throwing")
	void unknownPresetFallsBack() {
		assertEquals(DatabaseDefaults.Preset.HISTORICAL, DatabaseDefaults.Preset.byKey("not-a-preset"));
		assertEquals(DatabaseDefaults.Preset.BALANCED, DatabaseDefaults.Preset.byKey("  BALANCED "));
	}

	@Test
	@DisplayName("no shipped price is disabled, and none names a non-item")
	void shippedPricesAreAllUsable() {
		// A live log showed three problems from the shipped preset: two ids that
		// are not items in 26.3 (minecraft:carrots, minecraft:potatoes) and one
		// item declared twice with all-null prices, which blanked the real entry.
		for (DatabaseDefaults.Preset preset : DatabaseDefaults.Preset.values()) {
			for (PriceEntry entry : DatabaseDefaults.catalogue(preset)) {
				assertTrue(entry.buyEnabled() || entry.sellEnabled(),
					preset + ": " + entry.itemId() + " is listed but does nothing");
			}
		}
		assertTrue(DatabaseDefaults.explanationFor("minecraft:carrots") != null,
			"a common wrong id should be explained, not just skipped");
	}

	@Test
	@DisplayName("every category the shop shows can be reached")
	void everyCategoryHasItems() {
		for (ShopCategory category : ShopCategory.values()) {
			boolean used = DatabaseDefaults.catalogue(DatabaseDefaults.Preset.HISTORICAL).stream()
				.anyMatch(entry -> entry.categoryId().equals(category.key()));
			assertTrue(used, category.key() + " has no items, so its page would be empty");
		}
	}
}
