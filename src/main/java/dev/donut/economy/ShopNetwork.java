package dev.donut.economy;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.config.ShopSettings;
import dev.donut.economy.data.Account;
import dev.donut.economy.economy.ShopService;
import dev.donut.economy.economy.TransactionResult;
import dev.donut.economy.game.ItemResolver;
import dev.donut.economy.game.PlayerInventoryBridge;
import dev.donut.economy.game.SoundPlayer;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.money.Money;
import dev.donut.economy.net.ShopPayloads;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Handles every shop request on the server.
 *
 * <p>This is the only place a click becomes a transaction, and it is
 * deliberately paranoid: the item id is looked up in the server's catalogue
 * (never taken as given), the quantity is clamped, the price comes from the
 * catalogue rather than the packet, and the result the client is shown is the
 * one the server actually produced.
 *
 * <p>Rapid clicking is handled twice over: the {@link ShopService} refuses to
 * start a second transaction for an account that is already inside one, and
 * the client greys its buttons out until the answer arrives. The first is the
 * guarantee, the second is just courtesy.
 */
public final class ShopNetwork {
	private static final Logger LOGGER = LoggerFactory.getLogger(ShopNetwork.class);

	private ShopNetwork() {
	}

	public static void handle(ServerPlayer player, ShopPayloads.Request request) {
		WorldEconomy economy = ServerHooks.economyOrNull();
		if (economy == null) {
			return;
		}

		ShopSettings settings = DonutEconomy.get().configManager().settings();
		CurrencyFormat currency = settings.currency();
		SoundPlayer sounds = new SoundPlayer(settings);
		ShopService service = economy.service();
		PlayerInventoryBridge inventory = new PlayerInventoryBridge(player);

		// Items held on the cursor are not in a slot; a sale must still see them.
		boolean parkCursor = request.action() == ShopPayloads.Action.SELL_ALL;
		if (parkCursor) {
			dev.donut.economy.game.MoveCursor.begin(player);
		}

		try {
			switch (request.action()) {
				case OPEN, REFRESH -> sendSnapshot(player, economy);
				case HISTORY -> sendHistory(player, economy);
				case BUY -> buy(player, economy, service, inventory, currency, sounds, request, false);
				case BUY_MAX -> buy(player, economy, service, inventory, currency, sounds, request, true);
				case SELL -> sell(player, economy, service, inventory, currency, sounds, request, false);
				case SELL_HAND -> sellHand(player, economy, service, inventory, currency, sounds, request);
				case SELL_ALL -> sellAll(player, economy, service, inventory, currency, sounds, request.confirmed());
				default -> LOGGER.debug("Ignoring unknown shop action {}", request.action());
			}
		} finally {
			if (parkCursor) {
				dev.donut.economy.game.MoveCursor.end(player);
			}
			economy.saveAfterTransaction();
		}
	}

	// ------------------------------------------------------------------
	// Buying
	// ------------------------------------------------------------------

	private static void buy(ServerPlayer player, WorldEconomy economy, ShopService service,
			PlayerInventoryBridge inventory, CurrencyFormat currency, SoundPlayer sounds,
			ShopPayloads.Request request, boolean onlyWhatFits) {
		CatalogItem item = service.catalog().get(request.itemId());
		if (item == null) {
			fail(player, economy, currency, sounds, request.itemId(), TransactionResult.Reason.NOT_CONFIGURED);
			return;
		}

		int quantity = request.quantity();
		if (quantity <= 0) {
			fail(player, economy, currency, sounds, item.id(), TransactionResult.Reason.INVALID_QUANTITY);
			return;
		}

		// Work out whether the player could physically receive this many at all.
		int space = inventory.spaceFor(item.id());
		long cost;
		try {
			cost = Money.multiply(item.buyPrice(), quantity);
		} catch (ArithmeticException overflow) {
			fail(player, economy, currency, sounds, item.id(), TransactionResult.Reason.INVALID_QUANTITY);
			return;
		}

		Account account = economy.accountFor(player);
		boolean needsConfirm = !request.confirmed()
			&& service.needsPurchaseConfirmation(cost)
			&& cost <= account.balance() && quantity <= space;
		if (needsConfirm) {
			ServerPlayNetworking.send(player, new ShopPayloads.Result("CONFIRM_BUY",
				item.id(), "Click again to confirm: " + quantity + " x " + item.displayName() + " for "
					+ currency.format(cost), quantity, cost, account.balance()));
			sounds.confirm(player);
			return;
		}

		TransactionResult result = service.buy(economy.accountIdFor(player), inventory, item.id(), quantity,
			onlyWhatFits);

		if (result.ok()) {
			sounds.purchase(player);
			String message = "Purchase successful! You bought " + result.quantity() + " " + item.displayName()
				+ " for " + currency.format(result.total()) + ".";
			player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.GREEN));
			sendResult(player, "BUY", result, currency);
			sendSnapshot(player, economy);
			return;
		}

		sounds.failure(player);
		warn(player, messageFor(result.reason(), item.displayName(), currency, result));
		sendResult(player, "BUY", result, currency);
	}

	// ------------------------------------------------------------------
	// Selling
	// ------------------------------------------------------------------

	private static void sell(ServerPlayer player, WorldEconomy economy, ShopService service,
			PlayerInventoryBridge inventory, CurrencyFormat currency, SoundPlayer sounds,
			ShopPayloads.Request request, boolean includeOffhand) {
		CatalogItem item = service.catalog().get(request.itemId());
		if (item == null) {
			fail(player, economy, currency, sounds, request.itemId(), TransactionResult.Reason.NOT_CONFIGURED);
			return;
		}
		if (request.quantity() <= 0) {
			fail(player, economy, currency, sounds, item.id(), TransactionResult.Reason.INVALID_QUANTITY);
			return;
		}

		Account account = economy.accountFor(player);
		long potential;
		try {
			potential = Money.multiply(item.sellPrice(), request.quantity());
		} catch (ArithmeticException overflow) {
			potential = 0;
		}
		if (!request.confirmed() && potential > 0 && service.needsSaleConfirmation(potential)
			&& request.quantity() <= inventory.countEligible(item.id(), item.allowCustom(), includeOffhand)) {
			ServerPlayNetworking.send(player, new ShopPayloads.Result("CONFIRM_SELL",
				item.id(), "Click again to confirm selling " + request.quantity() + " x " + item.displayName()
					+ " for " + currency.format(potential), request.quantity(), potential, account.balance()));
			sounds.confirm(player);
			return;
		}

		TransactionResult result = service.sell(economy.accountIdFor(player), inventory, item.id(),
			request.quantity(), includeOffhand);

		if (result.ok()) {
			sounds.sale(player);
			player.sendSystemMessage(Component.literal("Sale successful! You sold " + result.quantity() + " "
				+ item.displayName() + " for " + currency.format(result.total()) + ".")
				.withStyle(ChatFormatting.GREEN));
			sendResult(player, "SELL", result, currency);
			sendSnapshot(player, economy);
			return;
		}

		sounds.failure(player);
		warn(player, messageFor(result.reason(), item.displayName(), currency, result));
		sendResult(player, "SELL", result, currency);
	}

	private static void sellHand(ServerPlayer player, WorldEconomy economy, ShopService service,
			PlayerInventoryBridge inventory, CurrencyFormat currency, SoundPlayer sounds,
			ShopPayloads.Request request) {
		var held = player.getMainHandItem();
		if (held.isEmpty()) {
			warn(player, "You are not holding anything to sell.");
			sounds.failure(player);
			return;
		}
		String id = ItemResolver.idOf(held);
		CatalogItem item = service.catalog().get(id);
		if (item == null || !item.sellable()) {
			warn(player, "This item cannot be purchased or sold.");
			sounds.failure(player);
			return;
		}
		int quantity = request.quantity() > 0 ? Math.min(request.quantity(), held.getCount()) : held.getCount();
		TransactionResult result = service.sell(economy.accountIdFor(player), inventory, id, quantity, true);

		if (result.ok()) {
			sounds.sale(player);
			player.sendSystemMessage(Component.literal("Sale successful! You sold " + result.quantity() + " "
				+ item.displayName() + " for " + currency.format(result.total()) + ".")
				.withStyle(ChatFormatting.GREEN));
			sendResult(player, "SELL", result, currency);
			sendSnapshot(player, economy);
		} else {
			sounds.failure(player);
			warn(player, messageFor(result.reason(), item.displayName(), currency, result));
			sendResult(player, "SELL", result, currency);
		}
	}

	/**
	 * Sells every sellable item in the carried inventory.
	 *
	 * <p>Each item is sold through the normal sale path, so the same protection
	 * rules apply: armour is never touched, the offhand is never touched, and
	 * named or enchanted stacks are skipped unless the catalogue allows them.
	 */
	private static void sellAll(ServerPlayer player, WorldEconomy economy, ShopService service,
			PlayerInventoryBridge inventory, CurrencyFormat currency, SoundPlayer sounds, boolean confirmed) {
		List<String> ids = inventory.sellableItemIds();
		if (ids.isEmpty()) {
			warn(player, "No eligible items found.");
			sounds.failure(player);
			return;
		}

		// Price the whole sale up front. A bulk sale can be worth far more than
		// a single stack, so it gets the same confirmation threshold as any
		// other sale rather than quietly skipping it.
		int potentialItems = 0;
		long potential = 0;
		for (String id : ids) {
			CatalogItem item = service.catalog().get(id);
			if (item == null || !item.sellable()) {
				continue;
			}
			int available = inventory.countEligible(id, item.allowCustom(), false);
			if (available <= 0) {
				continue;
			}
			potentialItems += available;
			try {
				potential = Money.add(potential, Money.multiply(item.sellPrice(), available));
			} catch (ArithmeticException overflow) {
				potential = Money.MAX_AMOUNT;
			}
		}
		if (potentialItems > 0 && !confirmed && service.needsSaleConfirmation(potential)) {
			ServerPlayNetworking.send(player, new ShopPayloads.Result("CONFIRM_SELL_ALL", "",
				"Click again to confirm selling " + potentialItems + " item(s) for " + currency.format(potential)
					+ ".", potentialItems, potential, economy.accountFor(player).balance()));
			sounds.confirm(player);
			return;
		}

		int itemsSold = 0;
		long earned = 0;
		List<String> soldLines = new ArrayList<>();
		String accountId = economy.accountIdFor(player);

		for (String id : ids) {
			CatalogItem item = service.catalog().get(id);
			if (item == null || !item.sellable()) {
				continue;
			}
			int available = inventory.countEligible(id, item.allowCustom(), false);
			if (available <= 0) {
				continue;
			}
			TransactionResult result = service.sell(accountId, inventory, id, available, false);
			if (result.ok()) {
				itemsSold += result.quantity();
				earned += result.total();
				soldLines.add(result.quantity() + " x " + item.displayName() + " (" + currency.format(result.total())
					+ ")");
			}
		}

		if (itemsSold == 0) {
			warn(player, "No eligible items found.");
			sounds.failure(player);
			return;
		}

		sounds.sale(player);
		player.sendSystemMessage(Component.literal("Sale successful! You sold " + itemsSold + " item(s) for "
			+ currency.format(earned) + ".").withStyle(ChatFormatting.GREEN));
		for (String line : soldLines) {
			player.sendSystemMessage(Component.literal("  " + line).withStyle(ChatFormatting.GRAY));
		}
		sendResult(player, "SELL_ALL",
			TransactionResult.success(itemsSold, earned, economy.accountFor(player).balance(), "", ""), currency);
		sendSnapshot(player, economy);
	}

	// ------------------------------------------------------------------
	// Snapshots and messages
	// ------------------------------------------------------------------

	/** Sends the whole catalogue and account state to the player. */
	public static void sendSnapshot(ServerPlayer player, WorldEconomy economy) {
		ShopSettings settings = DonutEconomy.get().configManager().settings();
		Catalog catalog = economy.service().catalog();
		Account account = economy.accountFor(player);

		List<CatalogItem> items = new ArrayList<>(catalog.all());
		String label = economy.accountLabel(player);
		long confirm = ServerHooks.confirmThreshold();
		long daily = settings.dailyRewardEnabled ? settings.dailyRewardCents() : 0;
		boolean rewardReady = settings.dailyRewardEnabled
			&& account.lastDailyRewardDay() < player.level().getGameTime() / 24000L;

		ServerPlayNetworking.send(player, new ShopPayloads.Snapshot(items, account.balance(),
			account.totalEarned(), account.totalSpent(), account.saleCount(), account.purchaseCount(),
			account.transactionCount(), settings.currencySymbol, settings.decimalPlaces, confirm, daily,
			rewardReady, label));
	}

	private static void sendHistory(ServerPlayer player, WorldEconomy economy) {
		Account account = economy.accountFor(player);
		ServerPlayNetworking.send(player, new ShopPayloads.History(account.history(),
			economy.accountLabel(player)));
	}

	private static void sendResult(ServerPlayer player, String kind, TransactionResult result,
			CurrencyFormat currency) {
		String message = result.ok()
			? (kind.startsWith("SELL") ? "Sold " : "Bought ") + result.quantity() + " for "
				+ currency.format(result.total())
			: messageFor(result.reason(), result.displayName(), currency, result);
		ServerPlayNetworking.send(player, new ShopPayloads.Result(kind, result.itemId(), message, result.quantity(),
			result.total(), result.balanceAfter()));
	}

	private static void fail(ServerPlayer player, WorldEconomy economy, CurrencyFormat currency, SoundPlayer sounds,
			String itemId, TransactionResult.Reason reason) {
		sounds.failure(player);
		TransactionResult result = TransactionResult.failure(reason, itemId, itemId);
		warn(player, messageFor(reason, itemId, currency, result));
		ServerPlayNetworking.send(player, new ShopPayloads.Result("FAIL", itemId,
			messageFor(reason, itemId, currency, result), 0, 0, 0));
	}

	private static void warn(ServerPlayer player, String message) {
		player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.RED));
	}

	/** The one place the words shown for each failure live. */
	public static String messageFor(TransactionResult.Reason reason, String displayName, CurrencyFormat currency,
			TransactionResult result) {
		String name = displayName == null || displayName.isBlank() ? "that item" : displayName;
		return switch (reason) {
			case NOT_CONFIGURED -> "This item cannot be purchased or sold.";
			case BUY_DISABLED -> name + " is not for sale.";
			case SELL_DISABLED -> name + " cannot be sold here.";
			case INVALID_QUANTITY -> "That quantity is not valid.";
			case INSUFFICIENT_FUNDS -> "You don't have enough money for this purchase. You can afford "
				+ result.maxAffordable() + " (balance " + currency.format(result.balanceAfter()) + ").";
			case NO_INVENTORY_SPACE -> "Your inventory is full: only " + result.maxFit() + " would fit.";
			case CUSTOM_ITEM_PROTECTED -> "That item has a name, enchantment or damage and is protected.";
			case NOTHING_TO_SELL -> "No eligible items found.";
			case BALANCE_LIMIT -> "That would take the balance beyond the maximum the shop supports.";
			case ACCOUNT_BUSY -> "Please wait for the previous transaction to finish.";
			case INTERNAL_ERROR -> "The transaction failed and was reversed. Nothing was lost.";
			case NONE -> "";
		};
	}
}
