package dev.donut.economy.config;

import java.util.ArrayList;
import java.util.List;

/**
 * One entry of {@code prices.json}, parsed and validated.
 *
 * <p>Prices arrive as dollars with decimal places and are immediately
 * converted to cents. A negative price is not clamped to zero: it is an
 * error, reported with the item id so the file can be fixed.
 */
public record PriceEntry(
	String itemId,
	String categoryId,
	long buyPrice,
	long sellPrice,
	boolean buyEnabled,
	boolean sellEnabled,
	boolean allowCustomItems
) {
	/**
	 * Validates one entry written in {@code prices.json}.
	 *
	 * @return the entry, or the problems found, as human-readable messages
	 */
	public static Result parse(String itemId, RawPriceEntry raw) {
		List<String> problems = new ArrayList<>();

		if (itemId == null || !PriceFile.isValidItemId(itemId)) {
			problems.add("\"" + itemId + "\": not a valid item id (expected something like minecraft:stone)");
			return new Result(null, problems);
		}

		String conflict = raw.conflictingSpelling();
		if (conflict != null) {
			problems.add(itemId + ": " + conflict + "; use one spelling");
		}

		ShopCategory category = ShopCategory.byKey(raw.category);
		if (category == null) {
			problems.add(itemId + ": unknown category \"" + raw.category + "\" (expected one of: " + ShopCategory.keys() + ")");
		}

		long buy = 0;
		if (raw.buyDollars() != null) {
			try {
				buy = PriceFile.toCents(itemId, "buy", raw.buyDollars());
			} catch (IllegalArgumentException error) {
				problems.add(error.getMessage());
			}
		}

		long sell = 0;
		if (raw.sellDollars() != null) {
			try {
				sell = PriceFile.toCents(itemId, "sell", raw.sellDollars());
			} catch (IllegalArgumentException error) {
				problems.add(error.getMessage());
			}
		}

		boolean buyEnabled = raw.buyEnabledOr(raw.buyDollars() != null);
		boolean sellEnabled = raw.sellEnabledOr(raw.sellDollars() != null);

		// An entry that is enabled but has no price would quietly do nothing.
		if (buyEnabled && buy <= 0 && raw.buyDollars() == null) {
			problems.add(itemId + ": buying is enabled but no buy price was given");
		}
		if (sellEnabled && sell <= 0 && raw.sellDollars() == null) {
			problems.add(itemId + ": selling is enabled but no sell price was given");
		}
		boolean allowCustom = raw.allowCustomItemsOr(false);

		if (problems.isEmpty()) {
			return new Result(new PriceEntry(itemId, category.key(), buy, sell, buyEnabled, sellEnabled, allowCustom),
				List.of());
		}
		return new Result(null, problems);
	}

	/** Whether this entry can produce a purchase at all. */
	public boolean purchasable() {
		return buyEnabled && buyPrice > 0;
	}

	/** Whether this entry can produce a sale at all. */
	public boolean sellable() {
		return sellEnabled && sellPrice > 0;
	}

	/** The outcome of parsing: either an entry or a list of problems. */
	public record Result(PriceEntry entry, List<String> problems) {
		public boolean ok() {
			return entry != null;
		}
	}
}
