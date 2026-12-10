package dev.donut.economy.data;

import dev.donut.economy.money.Money;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * One player's money and history.
 *
 * <p>Not thread safe: everything that touches an account runs on the server
 * thread, and the containers that hold accounts are synchronised for the two
 * places where a save happens on another thread (autosave).
 *
 * <p>The totals are derived from the ledger as well as maintained
 * incrementally. On load, the ledger is replayed to rebuild the totals, so a
 * truncated or hand-edited file cannot produce a balance that disagrees with
 * its own history by more than the history that was trimmed.
 */
public final class Account {
	/** Stable identity: the player UUID for a per-player account, or the world key. */
	private final String id;

	private long balance;
	private long totalEarned;
	private long totalSpent;
	private long saleCount;
	private long purchaseCount;
	private long creditCount;
	private long debitCount;
	private long createdAt;
	private long lastDailyRewardDay;

	/** Newest first. */
	private final Deque<Transaction> history = new ArrayDeque<>();

	/** Set while a transaction is being applied, so a re-entrant click cannot double-spend. */
	private transient boolean busy;

	public Account(String id) {
		this.id = id;
	}

	public String id() {
		return this.id;
	}

	public long balance() {
		return this.balance;
	}

	public long totalEarned() {
		return this.totalEarned;
	}

	public long totalSpent() {
		return this.totalSpent;
	}

	public long saleCount() {
		return this.saleCount;
	}

	public long purchaseCount() {
		return this.purchaseCount;
	}

	public long creditCount() {
		return this.creditCount;
	}

	public long debitCount() {
		return this.debitCount;
	}

	public long createdAt() {
		return this.createdAt;
	}

	public long lastDailyRewardDay() {
		return this.lastDailyRewardDay;
	}

	public void setLastDailyRewardDay(long day) {
		this.lastDailyRewardDay = day;
	}

	public List<Transaction> history() {
		return new ArrayList<>(this.history);
	}

	public int historySize() {
		return this.history.size();
	}

	/** Whether a write is currently in progress for this account. */
	public boolean isBusy() {
		return this.busy;
	}

	public void setBusy(boolean busy) {
		this.busy = busy;
	}

	/**
	 * Establishes the opening balance. Only valid for an account with no
	 * history: an existing account must never be reset by a starting-balance
	 * change in the settings.
	 */
	public void openWith(long startingCents, long now, int historyLimit) {
		this.createdAt = now;
		if (this.balance == 0 && this.history.isEmpty() && startingCents > 0) {
			this.balance = startingCents;
			record(new Transaction(now, TransactionType.STARTING_BALANCE, "", "Starting balance", 1,
				startingCents, startingCents, this.balance), historyLimit);
		}
	}

	/**
	 * Applies a transaction to the balance and records it.
	 *
	 * <p>The caller has already validated that the money and items are
	 * available; this method is the single place where the ledger changes.
	 */
	public void apply(TransactionType type, String itemId, String displayName, int quantity, long unitPrice, long total,
			long now, int historyLimit) {
		switch (type) {
			case PURCHASE -> {
				this.balance = Money.subtract(this.balance, total);
				this.totalSpent = Money.add(this.totalSpent, total);
				this.purchaseCount++;
			}
			case SALE -> {
				this.balance = Money.add(this.balance, total);
				this.totalEarned = Money.add(this.totalEarned, total);
				this.saleCount++;
			}
			case CREDIT -> {
				this.balance = Money.add(this.balance, total);
				this.totalEarned = Money.add(this.totalEarned, total);
				this.creditCount++;
			}
			case DEBIT -> {
				this.balance = Money.subtract(this.balance, total);
				this.totalSpent = Money.add(this.totalSpent, total);
				this.debitCount++;
			}
			case STARTING_BALANCE -> this.balance = Money.add(this.balance, total);
			default -> throw new IllegalStateException("Unhandled transaction type " + type);
		}

		if (this.balance < 0) {
			// Cannot happen: the callers check the balance first and the maths is
			// exact. Reset rather than persist a negative balance if it ever does.
			throw new IllegalStateException("Refusing to persist a negative balance for " + this.id);
		}

		record(new Transaction(now, type, itemId, displayName, quantity, unitPrice, total, this.balance),
			historyLimit);
	}

	private void record(Transaction transaction, int historyLimit) {
		this.history.addFirst(transaction);
		int limit = Math.max(0, historyLimit);
		while (this.history.size() > limit) {
			this.history.removeLast();
		}
	}

	/**
	 * Rebuilds totals and balance from the ledger.
	 *
	 * <p>Called after loading from disk. The ledger always ends with the most
	 * recent transaction, whose {@code balanceAfter} is authoritative; the
	 * totals are then summed from every entry still present.
	 */
	void rebuildFromHistory() {
		this.totalEarned = 0;
		this.totalSpent = 0;
		this.saleCount = 0;
		this.purchaseCount = 0;
		this.creditCount = 0;
		this.debitCount = 0;

		for (Transaction transaction : this.history) {
			switch (transaction.type()) {
				case PURCHASE -> {
					this.totalSpent = Money.add(this.totalSpent, transaction.total());
					this.purchaseCount++;
				}
				case SALE -> {
					this.totalEarned = Money.add(this.totalEarned, transaction.total());
					this.saleCount++;
				}
				case CREDIT, STARTING_BALANCE -> {
					this.totalEarned = Money.add(this.totalEarned, transaction.total());
					if (transaction.type() == TransactionType.CREDIT) {
						this.creditCount++;
					}
				}
				case DEBIT -> {
					this.totalSpent = Money.add(this.totalSpent, transaction.total());
					this.debitCount++;
				}
			}
		}

		Transaction newest = this.history.peekFirst();
		if (newest != null) {
			this.balance = newest.balanceAfter();
		}
		if (this.createdAt == 0 && newest != null) {
			this.createdAt = newest.time();
		}
	}

	/** Total transactions on record, for the account screen. */
	public long transactionCount() {
		return this.saleCount + this.purchaseCount + this.creditCount + this.debitCount;
	}

	// ---------------------------------------------------------------------
	// Serialisation helpers. Gson reads and writes the fields directly; these
	// accessors exist so the loader can rebuild the object it was given
	// without exposing mutable state to the rest of the mod.
	// ---------------------------------------------------------------------

	void restore(long balance, long totalEarned, long totalSpent, long saleCount, long purchaseCount,
			long creditCount, long debitCount, long createdAt, long lastDailyRewardDay, List<Transaction> history) {
		this.balance = balance;
		this.totalEarned = totalEarned;
		this.totalSpent = totalSpent;
		this.saleCount = saleCount;
		this.purchaseCount = purchaseCount;
		this.creditCount = creditCount;
		this.debitCount = debitCount;
		this.createdAt = createdAt;
		this.lastDailyRewardDay = lastDailyRewardDay;
		this.history.clear();
		if (history != null) {
			// Stored oldest first; the deque is newest first.
			List<Transaction> ordered = new ArrayList<>(history);
			for (int i = ordered.size() - 1; i >= 0; i--) {
				Transaction transaction = ordered.get(i);
				if (transaction != null) {
					this.history.addLast(transaction);
				}
			}
		}
	}

	/** True when the given UUID-shaped string is acceptable as an account key. */
	public static boolean isValidId(String id) {
		return id != null && id.matches("[a-zA-Z0-9_.:-]{1,128}");
	}
}
