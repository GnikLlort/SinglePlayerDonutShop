package dev.donut.economy.config;

import java.util.Locale;

/**
 * The fixed set of categories the shop displays, in display order.
 *
 * <p>Categories are a closed set authored by the mod rather than by
 * {@code prices.json}. That is deliberate: a category is a page of the GUI,
 * and a typo in a price file should not be able to create a stray page or
 * silently hide items. Unknown category names in the price file are rejected
 * with a clear message, and new items are added by pointing them at one of
 * these keys.
 */
public enum ShopCategory {
	BLOCKS("blocks", "Blocks", "bricks"),
	ORES("ores", "Ores and Minerals", "diamond"),
	FOOD("food", "Food", "cooked_beef"),
	FARMING("farming", "Farming", "wheat"),
	NETHER("nether", "Nether", "netherrack"),
	END("end", "The End", "end_stone"),
	COMBAT("combat", "Combat and Gear", "netherite_sword"),
	MISC("misc", "Miscellaneous", "name_tag"),
	;

	private final String key;
	private final String displayName;
	private final String iconItem;

	ShopCategory(String key, String displayName, String iconItem) {
		this.key = key;
		this.displayName = displayName;
		this.iconItem = iconItem;
	}

	/** The key used in {@code prices.json}, lower case. */
	public String key() {
		return key;
	}

	public String displayName() {
		return displayName;
	}

	/** The {@code minecraft:} item id whose icon represents the category. */
	public String iconItem() {
		return "minecraft:" + iconItem;
	}

	/** Parses a price-file category key, or {@code null} when unknown. */
	public static ShopCategory byKey(String key) {
		if (key == null) {
			return null;
		}
		String normalised = key.trim().toLowerCase(Locale.ROOT);
		for (ShopCategory category : values()) {
			if (category.key.equals(normalised)) {
				return category;
			}
		}
		return null;
	}

	/** The keys a user may write, for error messages and tab completion. */
	public static String keys() {
		StringBuilder out = new StringBuilder();
		for (ShopCategory category : values()) {
			if (out.length() > 0) {
				out.append(", ");
			}
			out.append(category.key);
		}
		return out.toString();
	}
}
