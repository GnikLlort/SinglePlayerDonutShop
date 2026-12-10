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

	/**
	 * Short form of {@link #buyPrice}, which is what the README and every example
	 * show. Both spellings are accepted; a file that mixes them is reported
	 * rather than silently picking one.
	 */
	public BigDecimal buy;

	/** Short form of {@link #sellPrice}. */
	public BigDecimal sell;

	/** The buy price in dollars, whichever spelling the file used. */
	public BigDecimal buyDollars() {
		return this.buyPrice != null ? this.buyPrice : this.buy;
	}

	/** The sell price in dollars, whichever spelling the file used. */
	public BigDecimal sellDollars() {
		return this.sellPrice != null ? this.sellPrice : this.sell;
	}

	/** A field named twice with different values, which cannot be resolved. */
	public String conflictingSpelling() {
		if (this.buyPrice != null && this.buy != null && this.buyPrice.compareTo(this.buy) != 0) {
			return "buy and buyPrice disagree (" + this.buy.toPlainString() + " vs " + this.buyPrice.toPlainString()
				+ ")";
		}
		if (this.sellPrice != null && this.sell != null && this.sellPrice.compareTo(this.sell) != 0) {
			return "sell and sellPrice disagree (" + this.sell.toPlainString() + " vs "
				+ this.sellPrice.toPlainString() + ")";
		}
		return null;
	}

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
