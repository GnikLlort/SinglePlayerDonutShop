package dev.donut.economy.config;

import java.math.BigDecimal;

/**
 * One entry exactly as it appears in {@code prices.json}.
 *
 * <p>Everything is boxed and nullable so that "missing" can be told apart from
 * "false" or "zero" while the file is being validated. Gson fills this class
 * by field name; the validated {@link PriceEntry} is what the rest of the mod
 * uses.
 */
public final class RawPriceEntry {
	/** Dollar price paid by the player, with decimal places allowed. */
	public BigDecimal buyPrice;

	/** Dollar price paid to the player, with decimal places allowed. */
	public BigDecimal sellPrice;

	/** Absent means "enabled if a price was given". */
	public Boolean buyEnabled;

	/** Absent means "enabled if a price was given". */
	public Boolean sellEnabled;

	/** One of {@link ShopCategory} keys. Returned by the generator, required. */
	public String category;

	/**
	 * Whether items whose data components have been changed (enchantments,
	 * custom names) may be sold at this price. Default {@code false}: a named
	 * or enchanted item is something the player built, and a shop that eats it
	 * for the price of the plain item is a shop nobody trusts.
	 */
	public Boolean allowCustomItems;

	public boolean buyEnabledOr(boolean fallback) {
		return this.buyEnabled == null ? fallback : this.buyEnabled;
	}

	public boolean sellEnabledOr(boolean fallback) {
		return this.sellEnabled == null ? fallback : this.sellEnabled;
	}

	public boolean allowCustomItemsOr(boolean fallback) {
		return this.allowCustomItems == null ? fallback : this.allowCustomItems;
	}
}
