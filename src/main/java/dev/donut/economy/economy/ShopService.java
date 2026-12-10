package dev.donut.economy.economy;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.config.ShopSettings;
import dev.donut.economy.data.Account;
import dev.donut.economy.data.AccountStore;
import dev.donut.economy.data.TransactionType;
import dev.donut.economy.money.Money;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The rules of the shop.
 *
 * <p>This class owns the transaction sequence and is the only thing that moves
 * money. It has no Minecraft types in it: it is driven with an
 * {@link InventoryBridge}, which the game fills in with a real inventory and
 * the unit tests fill in with a test one.
 *
 * <h2>Purchase</h2>
 * <ol>
 *   <li>the item must be in the catalogue and purchasable,</li>
 *   <li>the quantity must be sane (positive, and the total must not overflow),</li>
 *   <li>the player must be able to afford all of it,</li>
 *   <li>the inventory must have room for all of it,</li>
 *   <li>the money is deducted and recorded, then</li>
 *   <li>the items are delivered.</li>
 * </ol>
 * If delivery falls short of what was paid for — it should not, because the
 * space was checked first — the shortfall is refunded immediately and the
 * result says so. Nothing is ever silently deleted, and the player is never
 * charged for items they did not receive.
 *
 * <h2>Sale</h2>
 * <ol>
 *   <li>the item must be in the catalogue and sellable,</li>
 *   <li>the quantity must be available,</li>
 *   <li>the items are removed and counted, then</li>
 *   <li>the money is credited for exactly what was removed.</li>
 * </ol>
 * Removing before crediting is what makes "sold twice" impossible: the second
 * sale finds nothing to remove and pays nothing.
 *
 * <h2>Re-entrancy</h2>
 * A click cannot start a transaction while the same account is already inside
 * one. The guard is per account, not global, so two players in a shared world
 * do not queue behind each other.
 */
public final class ShopService {
	private static final Logger LOGGER = LoggerFactory.getLogger(ShopService.class);

	/** Quantities beyond this are refused as nonsense before any arithmetic. */
	public static final int MAX_QUANTITY = 36 * 64 * 64;

	private final AccountStore store;
	private final ShopSettings settings;
	private volatile Catalog catalog;
	private final Set<String> inFlight = new HashSet<>();
	private final long clockOverrideMillis;
	private final boolean useRealClock;

	public ShopService(AccountStore store, ShopSettings settings, Catalog catalog) {
		this(store, settings, catalog, -1L);
	}

	/** Test constructor with a fixed clock, so timestamps are predictable. */
	ShopService(AccountStore store, ShopSettings settings, Catalog catalog, long fixedNow) {
		this.store = store;
		this.settings = settings;
		this.catalog = catalog;
		this.clockOverrideMillis = fixedNow;
		this.useRealClock = fixedNow < 0;
	}

	public ShopSettings settings() {
		return this.settings;
	}

	public AccountStore store() {
		return this.store;
	}

	public Catalog catalog() {
		return this.catalog;
	}

	/** Swaps in a freshly loaded catalogue. */
	public void setCatalog(Catalog catalog) {
		this.catalog = catalog;
	}

	private long now() {
		return this.useRealClock ? System.currentTimeMillis() : this.clockOverrideMillis;
	}

	/** The account for {@code id}, creating it with the configured starting balance. */
	public Account account(String id) {
		Account account = this.store.account(id, this.settings.startingBalanceCents(), now(),
			this.settings.historyLimit);
		if (this.store.isDirty()) {
			this.store.saveIfDirty();
		}
		return account;
	}

	/**
	 * Buys items.
	 *
	 * @param allowPartial when the inventory cannot hold everything, buy only
	 *                     what fits instead of refusing; the GUI offers this
	 *                     as a separate button after a
	 *                     {@link TransactionResult.Reason#NO_INVENTORY_SPACE}
	 */
	public TransactionResult buy(String accountId, InventoryBridge inventory, String itemId, int quantity,
			boolean allowPartial) {
		CatalogItem item = this.catalog.get(itemId);
		if (item == null) {
			return TransactionResult.failure(TransactionResult.Reason.NOT_CONFIGURED, itemId, itemId);
		}
		if (!item.purchasable()) {
			return TransactionResult.failure(TransactionResult.Reason.BUY_DISABLED, itemId, item.displayName());
		}
		if (quantity <= 0 || quantity > MAX_QUANTITY) {
			return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, itemId, item.displayName());
		}

		Account account = account(accountId);
		return locked(account, () -> {
			int space = inventory.spaceFor(itemId);
			int affordable = affordableQuantity(account.balance(), item.buyPrice());
			int fit = Math.min(affordable, space);

			if (fit <= 0) {
				TransactionResult.Reason reason = affordable <= 0
					? TransactionResult.Reason.INSUFFICIENT_FUNDS
					: TransactionResult.Reason.NO_INVENTORY_SPACE;
				return TransactionResult.failure(reason, itemId, item.displayName(), affordable, space,
					account.balance());
			}

			int toBuy = quantity;
			if (quantity > fit) {
				if (!allowPartial) {
					TransactionResult.Reason reason = space <= affordable
						? TransactionResult.Reason.NO_INVENTORY_SPACE
						: TransactionResult.Reason.INSUFFICIENT_FUNDS;
					return TransactionResult.failure(reason, itemId, item.displayName(), affordable, space,
						account.balance());
				}
				toBuy = fit;
			}

			long total;
			try {
				total = Money.multiply(item.buyPrice(), toBuy);
			} catch (ArithmeticException overflow) {
				return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, itemId, item.displayName());
			}
			if (total <= 0) {
				return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, itemId, item.displayName());
			}
			if (total > account.balance()) {
				return TransactionResult.failure(TransactionResult.Reason.INSUFFICIENT_FUNDS, itemId,
					item.displayName(), affordable, space, account.balance());
			}
			if (Money.add(account.balance(), total) > Money.MAX_AMOUNT) {
				return TransactionResult.failure(TransactionResult.Reason.BALANCE_LIMIT, itemId, item.displayName());
			}

			try {
				account.apply(TransactionType.PURCHASE, itemId, item.displayName(), toBuy, item.buyPrice(), total,
					now(), this.settings.historyLimit);
			} catch (RuntimeException failure) {
				LOGGER.error("Purchase of {} x{} failed while recording it; nothing was charged.", itemId, toBuy,
					failure);
				return TransactionResult.failure(TransactionResult.Reason.INTERNAL_ERROR, itemId, item.displayName());
			}
			this.store.markDirty();

			int delivered;
			try {
				delivered = inventory.add(itemId, toBuy);
			} catch (RuntimeException failure) {
				LOGGER.error("Purchase of {} x{} was charged but delivery threw; refunding.", itemId, toBuy, failure);
				delivered = 0;
			}

			if (delivered < toBuy) {
				int missing = toBuy - delivered;
				refund(account, item, missing, "delivery shortfall");
				LOGGER.warn("Delivered {} of {} {}; refunded the difference.", delivered, toBuy, itemId);
				return TransactionResult.success(delivered, Money.multiply(item.buyPrice(), delivered),
					account.balance(), itemId, item.displayName());
			}

			return TransactionResult.success(toBuy, total, account.balance(), itemId, item.displayName());
		});
	}

	/** Whether a purchase of this size needs a confirmation click first. */
	public boolean needsPurchaseConfirmation(long totalCents) {
		long threshold = this.settings.confirmAboveDollars > 0
			? Money.fromDollars(java.math.BigDecimal.valueOf(this.settings.confirmAboveDollars))
			: Long.MAX_VALUE;
		return totalCents >= threshold;
	}

	/** Whether a sale of this size needs a confirmation click first. */
	public boolean needsSaleConfirmation(long totalCents) {
		long threshold = this.settings.confirmSalesAboveDollars > 0
			? Money.fromDollars(java.math.BigDecimal.valueOf(this.settings.confirmSalesAboveDollars))
			: Long.MAX_VALUE;
		return totalCents >= threshold;
	}

	/**
	 * Sells up to {@code quantity} items of one kind.
	 *
	 * @param includeOffhand whether the offhand may be sold; the offhand is only
	 *                       ever touched when the player explicitly asks for it
	 */
	public TransactionResult sell(String accountId, InventoryBridge inventory, String itemId, int quantity,
			boolean includeOffhand) {
		return guarded(account(accountId), () -> sellLocked(accountId, inventory, itemId, quantity, includeOffhand));
	}

	/**
	 * Runs an action under the account's busy guard and returns
	 * {@link TransactionResult.Reason#ACCOUNT_BUSY} if the account was already
	 * inside one. Used by {@link #sell} and by the guard test, which needs a
	 * seam that sits inside the guard rather than in front of it.
	 */
	TransactionResult guarded(Account account, java.util.function.Supplier<TransactionResult> action) {
		return locked(account, action);
	}

	/** The body of a sale, without the guard; only {@link #sell} and tests may call it. */
	TransactionResult sellLocked(String accountId, InventoryBridge inventory, String itemId, int quantity,
			boolean includeOffhand) {
		CatalogItem item = this.catalog.get(itemId);
		if (item == null) {
			return TransactionResult.failure(TransactionResult.Reason.NOT_CONFIGURED, itemId, itemId);
		}
		if (!item.sellable()) {
			return TransactionResult.failure(TransactionResult.Reason.SELL_DISABLED, itemId, item.displayName());
		}
		if (quantity <= 0 || quantity > MAX_QUANTITY) {
			return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, itemId, item.displayName());
		}

		{
			Account account = account(accountId);
			int available = inventory.countEligible(itemId, item.allowCustom(), includeOffhand);
			if (available <= 0) {
				return TransactionResult.failure(TransactionResult.Reason.NOTHING_TO_SELL, itemId, item.displayName());
			}
			int toSell = Math.min(quantity, available);

			int removed;
			try {
				removed = inventory.removeEligible(itemId, toSell, item.allowCustom());
			} catch (RuntimeException failure) {
				LOGGER.error("Selling {} threw before anything was removed; nothing was paid.", itemId, failure);
				return TransactionResult.failure(TransactionResult.Reason.INTERNAL_ERROR, itemId, item.displayName());
			}
			if (removed <= 0) {
				return TransactionResult.failure(TransactionResult.Reason.NOTHING_TO_SELL, itemId, item.displayName());
			}

			long total;
			try {
				total = Money.multiply(item.sellPrice(), removed);
			} catch (ArithmeticException overflow) {
				// Give the items back rather than keep them without paying.
				inventory.add(itemId, removed);
				return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, itemId, item.displayName());
			}

			if (Money.add(account.balance(), total) > Money.MAX_AMOUNT) {
				inventory.add(itemId, removed);
				return TransactionResult.failure(TransactionResult.Reason.BALANCE_LIMIT, itemId, item.displayName());
			}

			try {
				account.apply(TransactionType.SALE, itemId, item.displayName(), removed, item.sellPrice(), total,
					now(), this.settings.historyLimit);
			} catch (RuntimeException failure) {
				LOGGER.error("Sale of {} x{} failed while recording it; returning the items.", itemId, removed,
					failure);
				int returned = inventory.add(itemId, removed);
				if (returned != removed) {
					LOGGER.error("Could not return {} {} after a failed sale; {} lost.", removed - returned, itemId,
						removed - returned);
				}
				return TransactionResult.failure(TransactionResult.Reason.INTERNAL_ERROR, itemId, item.displayName());
			}
			this.store.markDirty();

			return TransactionResult.success(removed, total, account.balance(), itemId, item.displayName());
		}
	}

	/** Adds money to an account (commands, rewards). */
	public TransactionResult credit(String accountId, long cents, String description) {
		if (cents <= 0) {
			return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, "", description);
		}
		Account account = account(accountId);
		return locked(account, () -> {
			if (Money.add(account.balance(), cents) > Money.MAX_AMOUNT) {
				return TransactionResult.failure(TransactionResult.Reason.BALANCE_LIMIT, "", description);
			}
			account.apply(TransactionType.CREDIT, "", description, 1, cents, cents, now(),
				this.settings.historyLimit);
			this.store.markDirty();
			return TransactionResult.success(1, cents, account.balance(), "", description);
		});
	}

	/** Removes money from an account (commands). */
	public TransactionResult debit(String accountId, long cents, String description) {
		if (cents <= 0) {
			return TransactionResult.failure(TransactionResult.Reason.INVALID_QUANTITY, "", description);
		}
		Account account = account(accountId);
		return locked(account, () -> {
			if (account.balance() < cents) {
				return TransactionResult.failure(TransactionResult.Reason.INSUFFICIENT_FUNDS, "", description, 0, 0,
					account.balance());
			}
			account.apply(TransactionType.DEBIT, "", description, 1, cents, cents, now(),
				this.settings.historyLimit);
			this.store.markDirty();
			return TransactionResult.success(1, cents, account.balance(), "", description);
		});
	}

	/** How many items of this price the balance can pay for. */
	public static int affordableQuantity(long balance, long unitPrice) {
		if (unitPrice <= 0 || balance <= 0) {
			return 0;
		}
		long affordable = balance / unitPrice;
		return (int) Math.min(affordable, MAX_QUANTITY);
	}

	/**
	 * Pays part of a purchase back when the items could not all be delivered.
	 * Recorded as a refund so the ledger never shows a charge with no reason.
	 */
	private void refund(Account account, CatalogItem item, int missing, String why) {
		try {
			long amount = Money.multiply(item.buyPrice(), missing);
			account.apply(TransactionType.CREDIT, item.id(), "Refund: " + why, missing, item.buyPrice(), amount,
				now(), this.settings.historyLimit);
			this.store.markDirty();
		} catch (RuntimeException failure) {
			LOGGER.error("Refund of {} x{} failed. The player is owed money.", missing, item.id(), failure);
		}
	}

	private TransactionResult locked(Account account, java.util.function.Supplier<TransactionResult> action) {
		synchronized (this.inFlight) {
			if (account.isBusy() || !this.inFlight.add(account.id())) {
				return TransactionResult.failure(TransactionResult.Reason.ACCOUNT_BUSY, "", "");
			}
			account.setBusy(true);
		}
		try {
			return action.get();
		} finally {
			synchronized (this.inFlight) {
				this.inFlight.remove(account.id());
				account.setBusy(false);
			}
		}
	}

	/** Saves the store if a transaction changed it and the settings ask for it. */
	public void saveAfterTransaction() {
		if (this.settings.saveImmediately) {
			this.store.saveIfDirty();
		}
	}
}
