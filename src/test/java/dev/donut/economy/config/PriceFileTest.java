package dev.donut.economy.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.ItemMeta;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The price-file parser, which is where a hand-edited {@code prices.json} most
 * often goes wrong.
 *
 * <p>The rule under test throughout: a bad entry is reported and skipped, and it
 * never takes the rest of the file down with it. A typo in one price must not
 * empty the shop.
 */
class PriceFileTest {
	@Test
	@DisplayName("a well-formed file loads every entry")
	void loadsCleanFile() {
		PriceFile.LoadResult result = PriceFile.parse("""
			{
			  "minecraft:diamond": { "buy": 9.00, "sell": 6.00, "category": "ores" },
			  "minecraft:stone":   { "buy": 0.50, "sell": 0.20, "category": "blocks" }
			}
			""", false);

		assertTrue(result.ok(), result.problems().toString());
		assertEquals(2, result.entries().size());
		assertEquals(900L, result.entries().get("minecraft:diamond").buyPrice());
		assertEquals(600L, result.entries().get("minecraft:diamond").sellPrice());
	}

	@Test
	@DisplayName("a negative price is refused, and the rest of the file survives")
	void negativePriceIsRefused() {
		PriceFile.LoadResult result = PriceFile.parse("""
			{
			  "minecraft:diamond": { "buy": -5.00, "sell": 6.00, "category": "ores" },
			  "minecraft:stone":   { "buy": 0.50, "sell": 0.20, "category": "blocks" }
			}
			""", false);

		assertEquals(1, result.entries().size(), "the good entry still loads");
		assertTrue(result.entries().containsKey("minecraft:stone"));
		assertFalse(result.entries().containsKey("minecraft:diamond"));
		assertEquals(1, result.problems().size());
		assertTrue(result.problems().get(0).contains("minecraft:diamond"), result.problems().toString());
	}

	@Test
	@DisplayName("an unknown category is reported rather than guessed at")
	void unknownCategoryIsReported() {
		PriceFile.LoadResult result = PriceFile.parse("""
			{ "minecraft:diamond": { "buy": 9.00, "sell": 6.00, "category": "jewels" } }
			""", false);

		assertTrue(result.entries().isEmpty());
		assertTrue(result.problems().get(0).contains("jewels")
			|| result.problems().get(0).contains("category"), result.problems().toString());
	}

	@Test
	@DisplayName("a malformed id is reported")
	void malformedIdIsReported() {
		PriceFile.LoadResult result = PriceFile.parse("""
			{ "Not An Id": { "buy": 9.00, "sell": 6.00, "category": "ores" } }
			""", false);

		assertTrue(result.entries().isEmpty());
		assertFalse(result.problems().isEmpty());
	}

	@Test
	@DisplayName("invalid JSON is reported as such, not as an empty shop")
	void invalidJsonIsReported() {
		PriceFile.LoadResult result = PriceFile.parse("{ this is not json", false);

		assertTrue(result.entries().isEmpty());
		assertEquals(1, result.problems().size());
		assertTrue(result.problems().get(0).contains("JSON"), result.problems().toString());
	}

	@Test
	@DisplayName("too many decimal places is refused rather than rounded away silently")
	void precisionIsLimited() {
		PriceFile.LoadResult result = PriceFile.parse("""
			{ "minecraft:diamond": { "buy": 9.123456, "sell": 6.00, "category": "ores" } }
			""", false);

		assertTrue(result.entries().isEmpty());
		assertTrue(result.problems().get(0).toLowerCase().contains("decimal"), result.problems().toString());
	}

	@Test
	@DisplayName("prices survive a write and a read back unchanged")
	void roundTrips() {
		String json = PriceFile.toJson(List.of(
			new PriceEntry("minecraft:diamond", "ores", 900L, 600L, true, true, false),
			new PriceEntry("minecraft:stone", "blocks", 50L, 20L, true, true, false)));

		PriceFile.LoadResult result = PriceFile.parse(json, false);

		assertTrue(result.ok(), result.problems().toString());
		assertEquals(2, result.entries().size());
		assertEquals(900L, result.entries().get("minecraft:diamond").buyPrice());
		assertEquals(20L, result.entries().get("minecraft:stone").sellPrice());
	}

	@Test
	@DisplayName("an item that is not in this version of the game is skipped with a message")
	void missingItemIsSkipped() {
		List<PriceEntry> entries = List.of(
			new PriceEntry("minecraft:diamond", "ores", 900L, 600L, true, true, false),
			new PriceEntry("minecraft:not_a_real_item", "ores", 900L, 600L, true, true, false));

		Catalog catalog = Catalog.of(entries, List.of(), "test",
			id -> id.equals("minecraft:not_a_real_item") ? null : new ItemMeta(64, id));

		assertEquals(1, catalog.size());
		assertTrue(catalog.get("minecraft:diamond") != null);
		assertTrue(catalog.loadProblems().stream().anyMatch(problem -> problem.contains("not_a_real_item")),
			catalog.loadProblems().toString());
	}
}
