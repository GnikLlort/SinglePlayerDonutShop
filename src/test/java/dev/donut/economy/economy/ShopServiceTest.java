package dev.donut.economy.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.ItemMeta;
import dev.donut.economy.config.PriceEntry;
import dev.donut.economy.config.ShopCategory;
import dev.donut.economy.config.ShopSettings;
import dev.donut.economy.data.Account;
import dev.donut.economy.data.AccountStore;
import dev.donut.economy.money.Money;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The shop rules, exercised through the real {@link ShopService} with a
 * {@link FakeInventory} standing in for Minecraft's inventory.
 */
class ShopServiceTest {
	private static final String DIAMOND = "minecraft:diamond";
	private static final String STONE = "minecraft:stone";
	private static final String SWORD = "minecraft:diamond_sword";
	private static final String SPAWNER = "minecraft:spawner";

	@TempDir
	Path temp;

	private ShopSettings settings;
	private ShopService service;
	private FakeInventory inventory;
	private String accountId;

	@BeforeEach
	void setUp() {
		this.settings = new ShopSettings();
		this.settings.startingBalance = "1000.00";
		this.settings.confirmAboveDollars = 500.0;
		this.settings.confirmSalesAboveDollars = 0.0;
		this.settings.historyLimit = 50;

		this.inventory = new FakeInventory();
		this.service = new ShopService(new AccountStore(this.temp.resolve("economy.json")), this.settings,
			catalog());
		this.accountId = "player-one";
	}

	private static Catalog catalog() {
		List<PriceEntry> entries = List.of(
			entry(DIAMOND, ShopCategory.ORES, "9.00", "6.00", true, true),
			entry(STONE, ShopCategory.BLOCKS, "0.50", "0.20", true, true),
			entry(SWORD, ShopCategory.COMBAT, "250.00", "0.00", true, false),
			entry(SPAWNER, ShopCategory.MISC, "0.00", "0.00", false, false)
		);
		return Catalog.of(entries, List.of(), "test", id -> new ItemMeta(64, id));
	}

	private static PriceEntry entry(String id, ShopCategory category, String buy, String sell, boolean buyEnabled,
			boolean sellEnabled) {
		return new PriceEntry(id, category.key(), cents(buy), cents(sell), buyEnabled, sellEnabled, false);
	}

	private static long cents(String dollars) {
		return Money.fromDollars(new BigDecimal(dollars));
	}

	@Test
	@DisplayName("a new account starts with the configured balance")
	void startingBalance() {
		Account account = this.service.account(this.accountId);

		assertEquals(cents("1000.00"), account.balance());
		assertEquals(0, account.purchaseCount());
		assertTrue(account.history().size() == 1, "the starting balance is recorded once");
	}

	@Test
	@DisplayName("buying deducts exactly price times quantity and delivers the items")
	void buyHappyPath() {
		TransactionResult result = this.service.buy(this.accountId, this.inventory, DIAMOND, 8, false);

		assertTrue(result.ok(), result.reason().name());
		assertEquals(8, result.quantity());
		assertEquals(cents("72.00"), result.total());
		assertEquals(cents("928.00"), result.balanceAfter());
		assertEquals(8, this.inventory.held(DIAMOND));
		assertEquals(result.balanceAfter(), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("buying more than the player can afford is refused and changes nothing")
	void buyTooExpensive() {
		TransactionResult result = this.service.buy(this.accountId, this.inventory, SWORD, 5, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.INSUFFICIENT_FUNDS, result.reason());
		assertEquals(4, result.maxAffordable(), "1000.00 at 250.00 each buys four");
		assertEquals(cents("1000.00"), this.service.account(this.accountId).balance());
		assertEquals(0, this.inventory.held(SWORD));
	}

	@Test
	@DisplayName("a full inventory refuses the purchase instead of taking the money")
	void buyWithNoRoom() {
		this.inventory.room(DIAMOND, 0);

		TransactionResult result = this.service.buy(this.accountId, this.inventory, DIAMOND, 4, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.NO_INVENTORY_SPACE, result.reason());
		assertEquals(cents("1000.00"), this.service.account(this.accountId).balance());
		assertEquals(0, this.inventory.held(DIAMOND));
	}

	@Test
	@DisplayName("asking for a part that fits buys only what fits")
	void buyPartial() {
		this.inventory.room(DIAMOND, 3);

		TransactionResult result = this.service.buy(this.accountId, this.inventory, DIAMOND, 16, true);

		assertTrue(result.ok(), result.reason().name());
		assertEquals(3, result.quantity(), "only three fitted");
		assertEquals(cents("27.00"), result.total(), "the player pays for three, not sixteen");
		assertEquals(cents("973.00"), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("a delivery that falls short is refunded to the cent")
	void buyRefundsWhenDeliveryFallsShort() {
		// Room for five, but the inventory will only hand back three.
		LyingInventory lying = new LyingInventory(5, 3);

		TransactionResult result = this.service.buy(this.accountId, lying, DIAMOND, 5, false);

		assertTrue(result.ok());
		assertEquals(3, result.quantity());
		assertEquals(cents("27.00"), result.total());
		assertEquals(cents("973.00"), this.service.account(this.accountId).balance(),
			"the two items that never arrived are refunded");
	}

	@Test
	@DisplayName("buying something the shop does not sell is refused")
	void buyUnknownItem() {
		TransactionResult result = this.service.buy(this.accountId, this.inventory, "minecraft:bedrock", 1, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.NOT_CONFIGURED, result.reason());
	}

	@Test
	@DisplayName("buying an item that is listed but disabled is refused")
	void buyDisabledItem() {
		TransactionResult result = this.service.buy(this.accountId, this.inventory, SPAWNER, 1, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.BUY_DISABLED, result.reason());
	}

	@Test
	@DisplayName("nonsense quantities are refused before any arithmetic")
	void buyNonsenseQuantity() {
		for (int quantity : new int[] {0, -1, ShopService.MAX_QUANTITY + 1}) {
			TransactionResult result = this.service.buy(this.accountId, this.inventory, DIAMOND, quantity, false);
			assertFalse(result.ok(), "quantity " + quantity);
			assertEquals(TransactionResult.Reason.INVALID_QUANTITY, result.reason());
		}
		assertEquals(cents("1000.00"), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("selling credits the sale price for exactly what left the inventory")
	void sellHappyPath() {
		this.inventory.with(DIAMOND, 10);

		TransactionResult result = this.service.sell(this.accountId, this.inventory, DIAMOND, 10, false);

		assertTrue(result.ok(), result.reason().name());
		assertEquals(10, result.quantity());
		assertEquals(cents("60.00"), result.total());
		assertEquals(cents("1060.00"), result.balanceAfter());
		assertEquals(0, this.inventory.held(DIAMOND));
	}

	@Test
	@DisplayName("selling more than is carried sells what is there")
	void sellWhatIsThere() {
		this.inventory.with(DIAMOND, 4);

		TransactionResult result = this.service.sell(this.accountId, this.inventory, DIAMOND, 64, false);

		assertTrue(result.ok());
		assertEquals(4, result.quantity());
		assertEquals(cents("24.00"), result.total());
	}

	@Test
	@DisplayName("selling something you do not have pays nothing")
	void sellNothing() {
		TransactionResult result = this.service.sell(this.accountId, this.inventory, DIAMOND, 5, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.NOTHING_TO_SELL, result.reason());
		assertEquals(cents("1000.00"), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("a second sale of the same items cannot pay twice")
	void sellTwice() {
		this.inventory.with(DIAMOND, 3);

		TransactionResult first = this.service.sell(this.accountId, this.inventory, DIAMOND, 3, false);
		TransactionResult second = this.service.sell(this.accountId, this.inventory, DIAMOND, 3, false);

		assertTrue(first.ok());
		assertFalse(second.ok());
		assertEquals(TransactionResult.Reason.NOTHING_TO_SELL, second.reason());
		assertEquals(cents("1018.00"), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("items that cannot be sold are refused")
	void sellDisabledItem() {
		this.inventory.with(SWORD, 1);

		TransactionResult result = this.service.sell(this.accountId, this.inventory, SWORD, 1, false);

		assertFalse(result.ok());
		assertEquals(TransactionResult.Reason.SELL_DISABLED, result.reason());
		assertEquals(1, this.inventory.held(SWORD), "the sword stays where it is");
	}

	@Test
	@DisplayName("confirmations are asked for only above the configured threshold")
	void confirmationThreshold() {
		assertFalse(this.service.needsPurchaseConfirmation(cents("499.99")));
		assertTrue(this.service.needsPurchaseConfirmation(cents("500.00")));
		assertFalse(this.service.needsSaleConfirmation(cents("1.00")),
			"a zero threshold means never ask about sales");
	}

	@Test
	@DisplayName("the history records each transaction newest first and is capped")
	void historyIsRecordedAndCapped() {
		this.inventory.with(DIAMOND, 60);
		this.service.buy(this.accountId, this.inventory, STONE, 2, false);
		this.service.sell(this.accountId, this.inventory, DIAMOND, 1, false);

		Account account = this.service.account(this.accountId);
		assertEquals(3, account.history().size(), "starting balance, purchase, sale");
		assertEquals("minecraft:diamond", account.history().get(0).itemId(), "newest first");
		assertEquals("minecraft:stone", account.history().get(1).itemId());

		for (int index = 0; index < 120; index++) {
			this.service.buy(this.accountId, this.inventory, STONE, 1, false);
		}
		assertEquals(this.settings.historyLimit, this.service.account(this.accountId).history().size(),
			"history is trimmed to the configured limit");
	}

	@Test
	@DisplayName("money added and taken by commands is recorded and cannot go negative")
	void creditAndDebit() {
		assertTrue(this.service.credit(this.accountId, cents("250.00"), "reward").ok());
		assertEquals(cents("1250.00"), this.service.account(this.accountId).balance());

		TransactionResult tooMuch = this.service.debit(this.accountId, cents("9999.00"), "fine");
		assertFalse(tooMuch.ok());
		assertEquals(cents("1250.00"), this.service.account(this.accountId).balance());

		assertTrue(this.service.debit(this.accountId, cents("250.00"), "fine").ok());
		assertEquals(cents("1000.00"), this.service.account(this.accountId).balance());
	}

	@Test
	@DisplayName("the balance survives a save and a reload")
	void persistsAcrossReload() {
		this.service.buy(this.accountId, this.inventory, DIAMOND, 2, false);
		long expected = this.service.account(this.accountId).balance();
		this.service.store().saveIfDirty();

		AccountStore reloaded = new AccountStore(this.temp.resolve("economy.json"));
		ShopService second = new ShopService(reloaded, this.settings, catalog());
		// The reloaded store starts empty until the account is asked for.


		Account restored = second.account(this.accountId);
		assertEquals(expected, restored.balance());
		assertEquals(1, restored.purchaseCount(), "the purchase survived the round trip");
		assertEquals(cents("982.00"), expected, "two diamonds at 9.00 each");
	}

	@Test
	@DisplayName("a second transaction on the same account cannot start while one is running")
	void reentrantClicks() {
		this.inventory.with(DIAMOND, 8);
		TransactionResult[] inner = new TransactionResult[1];

		// Start a sale, and from inside its guarded body try to start another.
		TransactionResult outer = this.service.guarded(this.service.account(this.accountId), () -> {
			inner[0] = this.service.sell(this.accountId, this.inventory, DIAMOND, 4, false);
			return this.service.sellLocked(this.accountId, this.inventory, DIAMOND, 4, false);
		});

		assertTrue(outer.ok(), "the outer sale went through");
		assertFalse(inner[0].ok(), "the inner sale was refused");
		assertEquals(TransactionResult.Reason.ACCOUNT_BUSY, inner[0].reason());
		assertEquals(4, this.inventory.held(DIAMOND), "only one sale removed items");
		assertEquals(cents("1024.00"), this.service.account(this.accountId).balance());
	}

	// --- helpers ---------------------------------------------------------

	/** Claims room it does not have, to check the refund path. */
	private static final class LyingInventory implements InventoryBridge {
		private final int claimedRoom;
		private int actualDelivered;
		private int held;

		LyingInventory(int claimedRoom, int actualDelivered) {
			this.claimedRoom = claimedRoom;
			this.actualDelivered = actualDelivered;
		}

		@Override
		public int spaceFor(String itemId) {
			return this.claimedRoom;
		}

		@Override
		public int removeEligible(String itemId, int quantity, boolean allowCustom) {
			return 0;
		}

		@Override
		public int add(String itemId, int quantity) {
			int added = Math.min(this.actualDelivered, quantity);
			this.held += added;
			this.actualDelivered -= added;
			return added;
		}

		@Override
		public int countEligible(String itemId, boolean allowCustom, boolean includeOffhand) {
			return 0;
		}
	}

}
