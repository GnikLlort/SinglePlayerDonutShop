package dev.donut.economy.config;

import dev.donut.economy.money.Money;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The shop catalogue that ships with the mod.
 *
 * <p>Every price here is a starting value, editable in {@code prices.json}
 * without rebuilding anything. Three presets are shipped, chosen in
 * {@code settings.json} (or with {@code /shop preset}):
 *
 * <ul>
 *   <li>{@link Preset#HISTORICAL} — the old DonutSMP reference values, quoted
 *       per item. Where the reference quoted a bundle ("End Stone (16) —
 *       $128") the bundle price is divided by its size, so one end stone costs
 *       $8 and never $128.</li>
 *   <li>{@link Preset#BALANCED} — cheaper numbers for players who do not want
 *       a diamond to cost thousands.</li>
 *   <li>{@link Preset#CLASSIC} — the figures in the original design brief
 *       (Obsidian $100/$40, End Crystal $350/$140, Golden Apple $250/$100).</li>
 * </ul>
 *
 * <p>Sell prices are always below buy prices: the shop must never be a way to
 * print money. They are set independently, so an owner can be generous or mean
 * about selling without touching buying.
 *
 * <p>Nothing here is consulted once {@code prices.json} exists. This class only
 * seeds that file the first time, and backs the preset commands.
 */
public final class DatabaseDefaults {
	/** Price presets that ship with the mod, selectable from settings.json. */
	public enum Preset {
		HISTORICAL("historical"),
		BALANCED("balanced"),
		CLASSIC("classic"),
		;

		private final String key;

		Preset(String key) {
			this.key = key;
		}

		public String key() {
			return key;
		}

		public static Preset byKey(String key) {
			if (key != null) {
				for (Preset preset : values()) {
					if (preset.key.equalsIgnoreCase(key.trim())) {
						return preset;
					}
				}
			}
			return HISTORICAL;
		}

		public static String keys() {
			StringBuilder out = new StringBuilder();
			for (Preset preset : values()) {
				if (out.length() > 0) {
					out.append(", ");
				}
				out.append(preset.key);
			}
			return out.toString();
		}
	}

	/** One catalogue line: the item, its category, and a price per preset. */
	private record Line(String itemId, ShopCategory category, String historicalBuy, String historicalSell,
			String balancedBuy, String balancedSell, String classicBuy, String classicSell, boolean allowCustom) {
	}

	/**
	 * Ids that are not vanilla items but are commonly pasted into a price file,
	 * usually from a server plugin or a modpack. Reported by name so the problem
	 * reads as "this is a Hypixel item", not "no such item".
	 */
	private static final Map<String, String> KNOWN_NOT_ITEMS = Map.ofEntries(
		Map.entry("minecraft:carrots", "the item is minecraft:carrot"),
		Map.entry("minecraft:potatoes", "the item is minecraft:potato"),
		Map.entry("minecraft:raw_fish", "fish are separate items (cod, salmon, tropical_fish, pufferfish)"),
		Map.entry("minecraft:leather_helmet_dyed", "dyed armour is one item with a colour component"),
		Map.entry("skyblock:enchanted_diamond", "this is a Hypixel SkyBlock item, not a Minecraft item"),
		Map.entry("hypixel:hyperion", "this is a Hypixel SkyBlock item, not a Minecraft item")
	);

	/** A human explanation for a common wrong id, or {@code null}. */
	public static String explanationFor(String itemId) {
		return KNOWN_NOT_ITEMS.get(itemId);
	}

	private DatabaseDefaults() {
	}

	/**
	 * The whole catalogue, with the prices of one preset.
	 *
	 * @return entries in display order, ready to be written to prices.json
	 */
	public static List<PriceEntry> catalogue(Preset preset) {
		List<Line> lines = new ArrayList<>(lines());
		Map<String, PriceEntry> entries = new LinkedHashMap<>();

		for (Line line : lines) {
			String buy = switch (preset) {
				case HISTORICAL -> line.historicalBuy;
				case BALANCED -> line.balancedBuy;
				case CLASSIC -> line.classicBuy;
			};
			String sell = switch (preset) {
				case HISTORICAL -> line.historicalSell;
				case BALANCED -> line.balancedSell;
				case CLASSIC -> line.classicSell;
			};

			long buyCents = buy == null ? 0 : Money.fromDollars(new BigDecimal(buy));
			long sellCents = sell == null ? 0 : Money.fromDollars(new BigDecimal(sell));
			entries.putIfAbsent(line.itemId, new PriceEntry(line.itemId, line.category.key(), buyCents, sellCents,
				buyCents > 0, sellCents > 0, line.allowCustom));
		}

		return List.copyOf(entries.values());
	}

	/**
	 * Every catalogue line exactly as declared, duplicates included, so tests can
	 * prove there are none. The public catalogue keeps the first entry per id.
	 */
	public static List<String> allItemIds() {
		List<String> ids = new ArrayList<>();
		for (Line line : lines()) {
			ids.add(line.itemId);
		}
		return ids;
	}

	/** Convenience: the catalogue as a map keyed by item id. */
	public static Map<String, PriceEntry> catalogueById(Preset preset) {
		Map<String, PriceEntry> byId = new LinkedHashMap<>();
		for (PriceEntry entry : catalogue(preset)) {
			byId.put(entry.itemId(), entry);
		}
		return byId;
	}

	/**
	 * Every catalogue line, in category order.
	 *
	 * <p>Columns, in order: item, historical buy, historical sell, balanced
	 * buy, balanced sell, classic buy, classic sell. A {@code null} price means
	 * "not sold" (or "not bought") under that preset.
	 */
	private static List<Line> lines() {
		List<Line> lines = new ArrayList<>();

		// ------------------------------------------------------------------
		// Blocks
		// ------------------------------------------------------------------
		block(lines, "stone", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "cobblestone", "0.75", "0.20", "0.75", "0.20", "0.75", "0.20");
		block(lines, "dirt", "0.50", "0.10", "0.50", "0.10", "0.50", "0.10");
		block(lines, "grass_block", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "sand", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "gravel", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "glass", "2.00", "0.50", "2.00", "0.50", "2.00", "0.50");
		block(lines, "obsidian", "100.00", "40.00", "25.00", "10.00", "100.00", "40.00");
		block(lines, "crying_obsidian", "250.00", "100.00", "60.00", "24.00", "250.00", "100.00");
		block(lines, "deepslate", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "cobbled_deepslate", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "bricks", "3.00", "1.00", "3.00", "1.00", "3.00", "1.00");
		block(lines, "terracotta", "2.00", "0.75", "2.00", "0.75", "2.00", "0.75");
		block(lines, "white_concrete", "3.00", "1.00", "3.00", "1.00", "3.00", "1.00");
		block(lines, "white_wool", "2.00", "0.75", "2.00", "0.75", "2.00", "0.75");
		block(lines, "oak_log", "2.00", "0.60", "2.00", "0.60", "2.00", "0.60");
		block(lines, "oak_planks", "0.50", "0.15", "0.50", "0.15", "0.50", "0.15");
		block(lines, "spruce_log", "2.00", "0.60", "2.00", "0.60", "2.00", "0.60");
		block(lines, "birch_log", "2.00", "0.60", "2.00", "0.60", "2.00", "0.60");
		block(lines, "stone_bricks", "2.00", "0.75", "2.00", "0.75", "2.00", "0.75");
		block(lines, "quartz_block", "12.00", "4.00", "8.00", "3.00", "12.00", "4.00");
		block(lines, "smooth_stone", "1.50", "0.50", "1.50", "0.50", "1.50", "0.50");
		block(lines, "netherrack", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");
		block(lines, "end_stone", "8.00", "1.50", "4.00", "1.00", "8.00", "1.50");
		block(lines, "glass_pane", "1.00", "0.25", "1.00", "0.25", "1.00", "0.25");

		// ------------------------------------------------------------------
		// Ores and Minerals
		// ------------------------------------------------------------------
		ore(lines, "coal", "30.00", "10.00", "8.00", "3.00", "30.00", "10.00");
		ore(lines, "raw_iron", "60.00", "20.00", "15.00", "5.00", "60.00", "20.00");
		ore(lines, "iron_ingot", "90.00", "30.00", "22.00", "8.00", "90.00", "30.00");
		ore(lines, "raw_gold", "120.00", "40.00", "30.00", "10.00", "120.00", "40.00");
		ore(lines, "gold_ingot", "180.00", "60.00", "45.00", "15.00", "180.00", "60.00");
		ore(lines, "diamond", "1750.00", "700.00", "400.00", "150.00", "1750.00", "700.00");
		ore(lines, "emerald", "400.00", "160.00", "100.00", "40.00", "400.00", "160.00");
		ore(lines, "lapis_lazuli", "45.00", "15.00", "12.00", "4.00", "45.00", "15.00");
		ore(lines, "redstone", "20.00", "6.00", "6.00", "2.00", "20.00", "6.00");
		ore(lines, "netherite_scrap", "900.00", "350.00", "250.00", "100.00", "900.00", "350.00");
		ore(lines, "netherite_ingot", "4000.00", "1600.00", "1000.00", "400.00", "4000.00", "1600.00");
		ore(lines, "copper_ingot", "12.00", "4.00", "4.00", "1.50", "12.00", "4.00");
		ore(lines, "raw_copper", "8.00", "3.00", "3.00", "1.00", "8.00", "3.00");
		ore(lines, "amethyst_shard", "60.00", "20.00", "20.00", "7.00", "60.00", "20.00");

		// ------------------------------------------------------------------
		// Food
		// ------------------------------------------------------------------
		food(lines, "cooked_beef", "35.00", "12.00", "10.00", "4.00", "35.00", "12.00");
		food(lines, "cooked_chicken", "20.00", "7.00", "6.00", "2.00", "20.00", "7.00");
		food(lines, "cooked_porkchop", "25.00", "9.00", "8.00", "3.00", "25.00", "9.00");
		food(lines, "bread", "15.00", "5.00", "5.00", "2.00", "15.00", "5.00");
		food(lines, "golden_apple", "250.00", "100.00", "120.00", "50.00", "250.00", "100.00");
		food(lines, "enchanted_golden_apple", "2500.00", "1000.00", "1200.00", "500.00", "2500.00", "1000.00");
		food(lines, "golden_carrot", "120.00", "48.00", "40.00", "16.00", "120.00", "48.00");
		food(lines, "carrot", "8.00", "3.00", "3.00", "1.00", "8.00", "3.00");
		food(lines, "potato", "8.00", "3.00", "3.00", "1.00", "8.00", "3.00");
		food(lines, "baked_potato", "15.00", "5.00", "5.00", "2.00", "15.00", "5.00");
		food(lines, "melon_slice", "4.00", "1.00", "2.00", "0.75", "4.00", "1.00");
		food(lines, "pumpkin_pie", "30.00", "10.00", "10.00", "4.00", "30.00", "10.00");
		food(lines, "apple", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");

		// ------------------------------------------------------------------
		// Farming
		// ------------------------------------------------------------------
		farm(lines, "wheat", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");
		farm(lines, "wheat_seeds", "2.00", "0.50", "1.00", "0.25", "2.00", "0.50");
		farm(lines, "sugar_cane", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");
		farm(lines, "cactus", "6.00", "2.00", "3.00", "1.00", "6.00", "2.00");
		farm(lines, "bamboo", "6.00", "2.00", "3.00", "1.00", "6.00", "2.00");
		farm(lines, "nether_wart", "6.00", "2.00", "3.00", "1.00", "6.00", "2.00");
		farm(lines, "beetroot", "8.00", "3.00", "3.00", "1.00", "8.00", "3.00");
		farm(lines, "cocoa_beans", "12.00", "4.00", "4.00", "1.50", "12.00", "4.00");
		farm(lines, "pumpkin", "25.00", "8.00", "8.00", "3.00", "25.00", "8.00");
		farm(lines, "melon", "20.00", "6.00", "7.00", "2.00", "20.00", "6.00");
		farm(lines, "sweet_berries", "8.00", "2.00", "3.00", "1.00", "8.00", "2.00");
		farm(lines, "oak_sapling", "5.00", "1.50", "2.00", "0.75", "5.00", "1.50");
		farm(lines, "bone_meal", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");

		// ------------------------------------------------------------------
		// Nether
		// ------------------------------------------------------------------
		nether(lines, "blaze_rod", "150.00", "60.00", "50.00", "20.00", "150.00", "60.00");
		nether(lines, "blaze_powder", "80.00", "32.00", "28.00", "11.00", "80.00", "32.00");
		nether(lines, "ghast_tear", "350.00", "140.00", "120.00", "48.00", "350.00", "140.00");
		nether(lines, "magma_cream", "96.00", "38.00", "30.00", "12.00", "96.00", "38.00");
		nether(lines, "quartz", "30.00", "12.00", "10.00", "4.00", "30.00", "12.00");
		nether(lines, "glowstone_dust", "15.00", "6.00", "5.00", "2.00", "15.00", "6.00");
		nether(lines, "glowstone", "60.00", "24.00", "20.00", "8.00", "60.00", "24.00");
		nether(lines, "soul_sand", "50.00", "20.00", "15.00", "6.00", "50.00", "20.00");
		nether(lines, "soul_soil", "50.00", "20.00", "15.00", "6.00", "50.00", "20.00");
		nether(lines, "ancient_debris", "1200.00", "480.00", "350.00", "140.00", "1200.00", "480.00");
		nether(lines, "nether_brick", "6.00", "2.00", "3.00", "1.00", "6.00", "2.00");
		nether(lines, "netherite_scrap", null, null, "250.00", "100.00", "900.00", "350.00");
		nether(lines, "crimson_stem", "4.00", "1.50", "3.00", "1.00", "4.00", "1.50");

		// ------------------------------------------------------------------
		// The End
		// ------------------------------------------------------------------
		end(lines, "ender_pearl", "75.00", "30.00", "30.00", "12.00", "75.00", "30.00");
		end(lines, "ender_chest", "2500.00", "1000.00", "600.00", "240.00", "2500.00", "1000.00");
		end(lines, "end_rod", "100.00", "40.00", "35.00", "14.00", "100.00", "40.00");
		end(lines, "chorus_fruit", "108.00", "43.00", "35.00", "14.00", "108.00", "43.00");
		end(lines, "popped_chorus_fruit", "24.00", "10.00", "10.00", "4.00", "24.00", "10.00");
		end(lines, "shulker_shell", "350.00", "140.00", "150.00", "60.00", "350.00", "140.00");
		end(lines, "shulker_box", "800.00", "320.00", "300.00", "120.00", "800.00", "320.00");
		end(lines, "dragon_breath", "1000.00", "400.00", "400.00", "160.00", "1000.00", "400.00");
		end(lines, "elytra", "20000.00", "8000.00", "5000.00", "2000.00", "20000.00", "8000.00");
		end(lines, "purpur_block", "20.00", "8.00", "8.00", "3.00", "20.00", "8.00");

		// ------------------------------------------------------------------
		// Combat and Gear
		// ------------------------------------------------------------------
		gear(lines, "end_crystal", "350.00", "140.00", "150.00", "60.00", "350.00", "140.00");
		gear(lines, "totem_of_undying", "1500.00", "600.00", "800.00", "320.00", "1500.00", "600.00");
		gear(lines, "respawn_anchor", "1000.00", "400.00", "400.00", "160.00", "1000.00", "400.00");
		gear(lines, "shield", "200.00", "80.00", "80.00", "32.00", "200.00", "80.00");
		gear(lines, "bow", "120.00", "48.00", "50.00", "20.00", "120.00", "48.00");
		gear(lines, "crossbow", "300.00", "120.00", "120.00", "48.00", "300.00", "120.00");
		gear(lines, "arrow", "3.00", "1.00", "2.00", "0.50", "3.00", "1.00");
		gear(lines, "spectral_arrow", "8.00", "3.00", "4.00", "1.50", "8.00", "3.00");
		gear(lines, "experience_bottle", "100.00", "40.00", "40.00", "16.00", "100.00", "40.00");
		gear(lines, "diamond_helmet", "2800.00", "1000.00", "600.00", "240.00", "2800.00", "1000.00");
		gear(lines, "diamond_chestplate", "5000.00", "2000.00", "1000.00", "400.00", "5000.00", "2000.00");
		gear(lines, "diamond_leggings", "4200.00", "1700.00", "900.00", "360.00", "4200.00", "1700.00");
		gear(lines, "diamond_boots", "2200.00", "900.00", "500.00", "200.00", "2200.00", "900.00");
		gear(lines, "iron_helmet", "300.00", "80.00", "70.00", "20.00", "300.00", "80.00");
		gear(lines, "iron_chestplate", "480.00", "130.00", "110.00", "30.00", "480.00", "130.00");
		gear(lines, "diamond_sword", "4000.00", "1600.00", "1000.00", "400.00", "4000.00", "1600.00");
		gear(lines, "iron_sword", "250.00", "75.00", "60.00", "18.00", "250.00", "75.00");
		gear(lines, "netherite_sword", "9000.00", "3600.00", "2200.00", "880.00", "9000.00", "3600.00");
		gear(lines, "diamond_pickaxe", "6000.00", "2400.00", "1400.00", "560.00", "6000.00", "2400.00");
		gear(lines, "diamond_axe", "6000.00", "2400.00", "1400.00", "560.00", "6000.00", "2400.00");
		gear(lines, "iron_pickaxe", "330.00", "100.00", "80.00", "25.00", "330.00", "100.00");
		gear(lines, "trident", "4000.00", "1600.00", "1200.00", "480.00", "4000.00", "1600.00");

		// ------------------------------------------------------------------
		// Miscellaneous
		// ------------------------------------------------------------------
		misc(lines, "string", "12.00", "4.00", "4.00", "1.50", "12.00", "4.00");
		misc(lines, "leather", "25.00", "8.00", "8.00", "3.00", "25.00", "8.00");
		misc(lines, "slime_ball", "20.00", "7.00", "7.00", "2.50", "20.00", "7.00");
		misc(lines, "gunpowder", "20.00", "7.00", "7.00", "2.50", "20.00", "7.00");
		misc(lines, "bone", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");
		misc(lines, "phantom_membrane", "80.00", "30.00", "25.00", "10.00", "80.00", "30.00");
		misc(lines, "name_tag", "400.00", "150.00", "150.00", "60.00", "400.00", "150.00");
		misc(lines, "saddle", "600.00", "240.00", "200.00", "80.00", "600.00", "240.00");
		misc(lines, "book", "30.00", "10.00", "10.00", "4.00", "30.00", "10.00");
		misc(lines, "paper", "5.00", "1.50", "2.00", "0.75", "5.00", "1.50");
		misc(lines, "ink_sac", "10.00", "3.00", "4.00", "1.50", "10.00", "3.00");
		misc(lines, "feather", "6.00", "2.00", "3.00", "1.00", "6.00", "2.00");
		misc(lines, "flint", "8.00", "3.00", "3.00", "1.00", "8.00", "3.00");
		misc(lines, "tnt", "60.00", "20.00", "20.00", "7.00", "60.00", "20.00");
		misc(lines, "bucket", "100.00", "30.00", "30.00", "10.00", "100.00", "30.00");
		misc(lines, "enchanting_table", "2000.00", "800.00", "600.00", "240.00", "2000.00", "800.00");

		return List.copyOf(lines);
	}

	private static void block(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.BLOCKS, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void ore(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.ORES, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void food(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.FOOD, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void farm(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.FARMING, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void nether(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.NETHER, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void end(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.END, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void gear(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.COMBAT, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}

	private static void misc(List<Line> lines, String item, String hBuy, String hSell, String bBuy, String bSell,
			String cBuy, String cSell) {
		lines.add(new Line("minecraft:" + item, ShopCategory.MISC, hBuy, hSell, bBuy, bSell, cBuy, cSell, false));
	}
}
