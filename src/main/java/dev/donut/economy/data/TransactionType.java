package dev.donut.economy.data;

/**
 * What an entry in the transaction history represents.
 *
 * <p>The type is stored as a name in JSON, never as an ordinal: reordering this
 * enum must not silently relabel somebody's purchase history.
 */
public enum TransactionType {
	/** Items bought from the shop. */
	PURCHASE,
	/** Items sold to the shop. */
	SALE,
	/** Money added by a command or a reward. */
	CREDIT,
	/** Money removed by a command. */
	DEBIT,
	/** The first time an account was created. */
	STARTING_BALANCE,
	;

	/** Whether this transaction took money out of the account. */
	public boolean isSpend() {
		return this == PURCHASE || this == DEBIT;
	}
}
