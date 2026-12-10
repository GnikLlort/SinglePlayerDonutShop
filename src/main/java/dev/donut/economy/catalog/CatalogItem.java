package dev.donut.economy.catalog;

import dev.donut.economy.config.ShopCategory;

/**
 * A catalogue entry joined with the game's knowledge of the item.
 *
 * <p>{@code maxStackSize} comes from the item itself, so a shop that offers
 * ender pearls and swords handles 64- and 1-stack items without special cases.
 *
 * @param id            the item id, for example {@code minecraft:obsidian}
 * @param stackSize     the largest stack the item allows
 * @param category      the page of the shop it appears on
 * @param buyPrice      cents per item, 0 when buying is disabled
 * @param sellPrice     cents per item, 0 when selling is disabled
 * @param buyEnabled    whether it may be bought
 * @param sellEnabled   whether it may be sold
 * @param allowCustom   whether modified items (named, enchanted) may be sold
 * @param displayName   the item's name in the player's language, sent by the server
 */
public record CatalogItem(String id, int stackSize, ShopCategory category, long buyPrice, long sellPrice,
		boolean buyEnabled, boolean sellEnabled, boolean allowCustom, String displayName) {

	public CatalogItem {
		if (stackSize < 1) {
			stackSize = 1;
		}
		if (displayName == null || displayName.isBlank()) {
			displayName = id;
		}
	}

	/** Whether a purchase of at least one item is possible. */
	public boolean purchasable() {
		return this.buyEnabled && this.buyPrice > 0;
	}

	/** Whether a sale of at least one item is possible. */
	public boolean sellable() {
		return this.sellEnabled && this.sellPrice > 0;
	}

	/** The cheapest quantity at which buying makes sense: one item. */
	public long minimumPurchase() {
		return 1;
	}
}
