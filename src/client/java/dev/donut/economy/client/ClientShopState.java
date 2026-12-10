package dev.donut.economy.client;

import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.config.ShopCategory;
import dev.donut.economy.data.Transaction;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.net.ShopPayloads;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * The client's copy of what the server said.
 *
 * <p>Everything here arrived in a {@link ShopPayloads.Snapshot} or
 * {@link ShopPayloads.History}. Nothing is computed from local files, and
 * nothing here can change a price: a click sends a request and waits for the
 * server's answer.
 *
 * <p>The state is only ever written on the client thread from the networking
 * handler, which runs there.
 */
public final class ClientShopState {
	private static ClientShopState instance;

	private List<CatalogItem> items = List.of();
	private Map<ShopCategory, List<CatalogItem>> byCategory = new EnumMap<>(ShopCategory.class);
	private long balance;
	private long totalEarned;
	private long totalSpent;
	private long saleCount;
	private long purchaseCount;
	private long transactionCount;
	private CurrencyFormat currency = CurrencyFormat.DEFAULT;
	private long confirmAboveCents;
	private long dailyRewardCents;
	private boolean dailyRewardReady;
	private String accountLabel = "";
	private List<Transaction> history = List.of();
	private String lastResultKind = "";
	private String lastResultItem = "";
	private String lastResultMessage = "";
	private int lastResultQuantity;
	private long lastResultTotal;
	private long lastResultBalanceAfter;
	private long lastResultAt;
	private long lastSnapshotAt;
	private boolean awaitingReply;

	private ClientShopState() {
	}

	public static synchronized ClientShopState get() {
		if (instance == null) {
			instance = new ClientShopState();
		}
		return instance;
	}

	public void apply(ShopPayloads.Snapshot snapshot) {
		this.items = snapshot.items();
		Map<ShopCategory, List<CatalogItem>> grouped = new EnumMap<>(ShopCategory.class);
		for (ShopCategory category : ShopCategory.values()) {
			grouped.put(category, new ArrayList<>());
		}
		for (CatalogItem item : snapshot.items()) {
			grouped.get(item.category()).add(item);
		}
		for (List<CatalogItem> list : grouped.values()) {
			list.sort((left, right) -> left.displayName().compareToIgnoreCase(right.displayName()));
			Collections.unmodifiableList(list);
		}
		this.byCategory = grouped;
		this.balance = snapshot.balance();
		this.totalEarned = snapshot.totalEarned();
		this.totalSpent = snapshot.totalSpent();
		this.saleCount = snapshot.saleCount();
		this.purchaseCount = snapshot.purchaseCount();
		this.transactionCount = snapshot.transactionCount();
		this.currency = snapshot.currency();
		this.confirmAboveCents = snapshot.confirmAboveCents();
		this.dailyRewardCents = snapshot.dailyRewardCents();
		this.dailyRewardReady = snapshot.dailyRewardReady();
		this.accountLabel = snapshot.accountLabel();
		this.lastSnapshotAt = System.currentTimeMillis();
		this.awaitingReply = false;
	}

	public void apply(ShopPayloads.History payload) {
		this.history = payload.transactions();
		this.accountLabel = payload.accountLabel();
		this.awaitingReply = false;
	}

	public void apply(ShopPayloads.Result result) {
		this.lastResultKind = result.kind();
		this.lastResultItem = result.itemId();
		this.lastResultMessage = result.message();
		this.lastResultQuantity = result.quantity();
		this.lastResultTotal = result.total();
		this.lastResultBalanceAfter = result.balanceAfter();
		this.lastResultAt = System.currentTimeMillis();
		this.awaitingReply = false;
		this.balance = result.balanceAfter() > 0 ? result.balanceAfter() : this.balance;
	}

	public List<CatalogItem> items() {
		return this.items;
	}

	public List<CatalogItem> category(ShopCategory category) {
		return this.byCategory.getOrDefault(category, List.of());
	}

	public CatalogItem find(String id) {
		for (CatalogItem item : this.items) {
			if (item.id().equals(id)) {
				return item;
			}
		}
		return null;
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

	public long transactionCount() {
		return this.transactionCount;
	}

	public CurrencyFormat currency() {
		return this.currency;
	}

	public long confirmAboveCents() {
		return this.confirmAboveCents;
	}

	public long dailyRewardCents() {
		return this.dailyRewardCents;
	}

	public boolean dailyRewardReady() {
		return this.dailyRewardReady;
	}

	public String accountLabel() {
		return this.accountLabel;
	}

	public List<Transaction> history() {
		return this.history;
	}

	public String lastResultKind() {
		return this.lastResultKind;
	}

	public String lastResultItem() {
		return this.lastResultItem;
	}

	/** How many items the server asked to confirm, or 0 if it did not. */
	public int lastResultQuantity() {
		return this.lastResultQuantity;
	}

	/** The item the server asked to confirm. */
	public String lastResultItemId() {
		return this.lastResultItem;
	}

	public long lastResultTotal() {
		return this.lastResultTotal;
	}

	public long lastResultBalanceAfter() {
		return this.lastResultBalanceAfter;
	}

	/**
	 * The action the confirmation is about: a {@code CONFIRM} answer is always
	 * about a buy or a sell, never anything else.
	 */
	public ShopPayloads.Action lastResultAction() {
		if (this.lastResultKind.endsWith("SELL_ALL")) {
			return ShopPayloads.Action.SELL_ALL;
		}
		if (this.lastResultKind.endsWith("SELL")) {
			return ShopPayloads.Action.SELL;
		}
		return ShopPayloads.Action.BUY;
	}

	public String lastResultMessage() {
		return this.lastResultMessage;
	}

	public long lastResultAt() {
		return this.lastResultAt;
	}

	public boolean awaitingReply() {
		return this.awaitingReply;
	}

	public void setAwaitingReply(boolean awaiting) {
		this.awaitingReply = awaiting;
	}

	public boolean hasData() {
		return this.lastSnapshotAt > 0;
	}

	/** Clears everything when the player leaves the world so nothing leaks between worlds. */
	public void reset() {
		this.items = List.of();
		this.byCategory = new EnumMap<>(ShopCategory.class);
		this.history = List.of();
		this.balance = 0;
		this.lastResultKind = "";
		this.lastResultMessage = "";
		this.lastSnapshotAt = 0;
		this.awaitingReply = false;
	}
}
