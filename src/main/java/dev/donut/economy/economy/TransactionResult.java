package dev.donut.economy.economy;

/**
 * The outcome of a purchase or sale, as the server sees it.
 *
 * <p>Every failure carries a machine-readable reason as well as text, because
 * the GUI reacts differently to "no money" (the player may want to buy fewer)
 * than to "no room" (the player may want only what fits). The text is what the
 * player is told; the reason decides what the interface offers next.
 */
public record TransactionResult(Status status, Reason reason, int quantity,
		long total, long balanceAfter, String itemId, String displayName, int maxAffordable, int maxFit) {

	public enum Status {
		SUCCESS,
		FAILURE,
		/** The purchase is large enough that the server wants a second click. */
		NEEDS_CONFIRMATION,
	}

	public enum Reason {
		NONE,
		NOT_CONFIGURED,
		BUY_DISABLED,
		SELL_DISABLED,
		INVALID_QUANTITY,
		INSUFFICIENT_FUNDS,
		NO_INVENTORY_SPACE,
		CUSTOM_ITEM_PROTECTED,
		NOTHING_TO_SELL,
		BALANCE_LIMIT,
		ACCOUNT_BUSY,
		INTERNAL_ERROR,
	}

	public static TransactionResult success(int quantity, long total, long balanceAfter, String itemId,
			String displayName) {
		return new TransactionResult(Status.SUCCESS, Reason.NONE, quantity, total, balanceAfter, itemId, displayName,
			0, 0);
	}

	public static TransactionResult failure(Reason reason, String itemId, String displayName) {
		return new TransactionResult(Status.FAILURE, reason, 0, 0, 0, itemId, displayName, 0, 0);
	}

	public static TransactionResult failure(Reason reason, String itemId, String displayName, int maxAffordable,
			int maxFit, long balanceAfter) {
		return new TransactionResult(Status.FAILURE, reason, 0, 0, balanceAfter, itemId, displayName, maxAffordable,
			maxFit);
	}

	public static TransactionResult needsConfirmation(int quantity, long total, long balanceAfter, String itemId,
			String displayName) {
		return new TransactionResult(Status.NEEDS_CONFIRMATION, Reason.NONE, quantity, total, balanceAfter, itemId,
			displayName, 0, 0);
	}

	public boolean ok() {
		return this.status == Status.SUCCESS;
	}
}
