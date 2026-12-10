package dev.donut.economy.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.donut.economy.config.PriceFile;
import dev.donut.economy.money.Money;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code economy.json}: every account for one world (or, when per-world
 * economies are switched off, every account on the installation).
 *
 * <p>The file is read once when the server starts and held in memory. Writes
 * happen after transactions (or on a timer, depending on
 * {@code saveImmediately}) and always go through the atomic writer, so a crash
 * during a save leaves the previous file valid.
 *
 * <p>Corrupt data is not silently thrown away: the file is moved aside with a
 * {@code .corrupt-<timestamp>} suffix so the money is not destroyed, and a
 * fresh store is started. The log says where the old file went.
 */
public final class AccountStore {
	private static final Logger LOGGER = LoggerFactory.getLogger(AccountStore.class);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private final Path file;
	private final Map<String, Account> accounts = new LinkedHashMap<>();
	private final List<String> loadProblems = new ArrayList<>();
	private boolean dirty;

	public AccountStore(Path file) {
		this.file = file;
		load();
	}

	public Path file() {
		return this.file;
	}

	public List<String> loadProblems() {
		return List.copyOf(this.loadProblems);
	}

	/** The account for {@code id}, created with the starting balance if absent. */
	public synchronized Account account(String id, long startingCents, long now, int historyLimit) {
		Account existing = this.accounts.get(id);
		if (existing != null) {
			return existing;
		}
		if (!Account.isValidId(id)) {
			throw new IllegalArgumentException("Invalid account id: " + id);
		}
		Account account = new Account(id);
		account.openWith(startingCents, now, historyLimit);
		this.accounts.put(id, account);
		this.dirty = true;
		return account;
	}

	/** Read-only lookup; {@code null} when the account has never been created. */
	public synchronized Account find(String id) {
		return this.accounts.get(id);
	}

	public synchronized Collection<Account> all() {
		return List.copyOf(this.accounts.values());
	}

	public synchronized int size() {
		return this.accounts.size();
	}

	/** Marks the store as needing a write. */
	public synchronized void markDirty() {
		this.dirty = true;
	}

	public synchronized boolean isDirty() {
		return this.dirty;
	}

	/** Writes the store if anything changed. Returns whether a write happened. */
	public synchronized boolean saveIfDirty() {
		if (!this.dirty) {
			return false;
		}
		try {
			save();
			this.dirty = false;
			return true;
		} catch (IOException error) {
			LOGGER.error("Could not write the economy file {}. Balances are still held in memory and will be "
				+ "retried on the next save.", this.file, error);
			return false;
		}
	}

	/** Writes the store unconditionally. */
	public synchronized void save() throws IOException {
		PriceFile.AtomicFile.write(this.file, toJson(), written -> {
			OnDisk onDisk = GSON.fromJson(written, OnDisk.class);
			if (onDisk == null || onDisk.accounts == null) {
				throw new IOException("generated economy.json did not read back");
			}
			for (StoredAccount stored : onDisk.accounts) {
				if (stored == null || stored.id == null || stored.balance < 0) {
					throw new IOException("generated economy.json contains an invalid account");
				}
			}
		});
	}

	private String toJson() {
		OnDisk onDisk = new OnDisk();
		onDisk.version = 1;
		onDisk.accounts = new ArrayList<>();
		for (Account account : this.accounts.values()) {
			StoredAccount stored = new StoredAccount();
			stored.id = account.id();
			stored.balance = account.balance();
			stored.totalEarned = account.totalEarned();
			stored.totalSpent = account.totalSpent();
			stored.saleCount = account.saleCount();
			stored.purchaseCount = account.purchaseCount();
			stored.creditCount = account.creditCount();
			stored.debitCount = account.debitCount();
			stored.createdAt = account.createdAt();
			stored.lastDailyRewardDay = account.lastDailyRewardDay();
			// Oldest first on disk reads better when a human opens the file.
			List<Transaction> history = new ArrayList<>(account.history());
			java.util.Collections.reverse(history);
			stored.history = history;
			onDisk.accounts.add(stored);
		}
		return GSON.toJson(onDisk) + System.lineSeparator();
	}

	private void load() {
		if (!Files.exists(this.file)) {
			return;
		}

		String json;
		try {
			json = Files.readString(this.file, StandardCharsets.UTF_8);
		} catch (IOException error) {
			LOGGER.error("Could not read {}. A new economy starts in this session.", this.file, error);
			this.loadProblems.add("could not read economy.json: " + error.getMessage());
			return;
		}

		OnDisk onDisk;
		try {
			onDisk = GSON.fromJson(json, OnDisk.class);
		} catch (JsonParseException error) {
			onDisk = null;
			this.loadProblems.add("economy.json is not valid JSON: " + error.getMessage());
		}

		if (onDisk == null || onDisk.accounts == null) {
			moveAside();
			if (this.loadProblems.isEmpty()) {
				this.loadProblems.add("economy.json was empty");
			}
			return;
		}

		for (StoredAccount stored : onDisk.accounts) {
			if (stored == null || !Account.isValidId(stored.id)) {
				this.loadProblems.add("skipped an account with an invalid id");
				continue;
			}
			if (stored.balance < 0 || !Money.isSane(stored.balance)) {
				this.loadProblems.add("account " + stored.id + " had an impossible balance; it was clamped");
				stored.balance = Math.max(0, Math.min(stored.balance, Money.MAX_AMOUNT));
			}

			Account account = new Account(stored.id);
			List<Transaction> history = new ArrayList<>();
			if (stored.history != null) {
				for (Transaction transaction : stored.history) {
					if (transaction == null || transaction.total() < 0 || transaction.balanceAfter() < 0) {
						this.loadProblems.add("account " + stored.id + " had an invalid history entry; it was dropped");
						continue;
					}
					history.add(transaction);
				}
			}
			account.restore(stored.balance, stored.totalEarned, stored.totalSpent, stored.saleCount,
				stored.purchaseCount, stored.creditCount, stored.debitCount, stored.createdAt,
				stored.lastDailyRewardDay, history);
			account.rebuildFromHistory();
			this.accounts.put(stored.id, account);
		}

		LOGGER.info("Loaded {} account(s) from {}", this.accounts.size(), this.file);
		for (String problem : this.loadProblems) {
			LOGGER.warn("economy.json: {}", problem);
		}
	}

	private void moveAside() {
		try {
			Path aside = this.file.resolveSibling(this.file.getFileName() + ".corrupt-" + System.currentTimeMillis());
			Files.move(this.file, aside);
			LOGGER.error("The economy file was unreadable; it has been kept as {} and a fresh economy was started.",
				aside);
		} catch (IOException error) {
			LOGGER.error("The economy file was unreadable and could not be moved aside.", error);
		}
	}

	/** Wipes every account. Used by {@code /economy reset}. */
	public synchronized void clear() {
		this.accounts.clear();
		this.dirty = true;
	}

	private static final class OnDisk {
		int version;
		List<StoredAccount> accounts;
	}

	private static final class StoredAccount {
		String id;
		long balance;
		long totalEarned;
		long totalSpent;
		long saleCount;
		long purchaseCount;
		long creditCount;
		long debitCount;
		long createdAt;
		long lastDailyRewardDay;
		List<Transaction> history;
	}
}
