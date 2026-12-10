package dev.donut.economy.data;

/**
 * One line of history.
 *
 * <p>Amounts are in cents, unit prices too, and the balance afterwards is
 * recorded as it was at the time: recomputing it later from a changed price
 * file would rewrite history, which is exactly what a ledger must not do.
 *
 * @param time          epoch milliseconds when the transaction happened
 * @param type          what kind of transaction it was
 * @param itemId        the item involved, or an empty string for balance changes
 * @param displayName   the item name as the player saw it, for old or removed ids
 * @param quantity      how many items
 * @param unitPrice     cents per item
 * @param total         cents moved
 * @param balanceAfter  cents in the account afterwards
 */
public record Transaction(long time, TransactionType type, String itemId, String displayName, int quantity,
		long unitPrice, long total, long balanceAfter) {

	public Transaction {
		if (itemId == null) {
			itemId = "";
		}
		if (displayName == null) {
			displayName = "";
		}
		if (type == null) {
			type = TransactionType.CREDIT;
		}
	}

	/** True when this line moved items rather than money alone. */
	public boolean hasItem() {
		return !this.itemId.isEmpty();
	}
}
