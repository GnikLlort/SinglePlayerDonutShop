package dev.donut.economy.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.donut.economy.CatalogManager;
import dev.donut.economy.ConfigManager;
import dev.donut.economy.DonutEconomy;
import dev.donut.economy.ServerHooks;
import dev.donut.economy.WorldEconomy;
import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.catalog.CatalogItem;
import dev.donut.economy.config.DatabaseDefaults;
import dev.donut.economy.config.ShopSettings;
import dev.donut.economy.data.Account;
import dev.donut.economy.data.Transaction;
import dev.donut.economy.economy.ShopService;
import dev.donut.economy.economy.TransactionResult;
import dev.donut.economy.game.PlayerInventoryBridge;
import dev.donut.economy.money.CurrencyFormat;
import dev.donut.economy.money.Money;
import dev.donut.economy.net.ShopPayloads;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * Every command the mod registers.
 *
 * <p>Player commands ({@code /shop}, {@code /sell}, {@code /balance},
 * {@code /bal}, {@code /economy info}) are open to everyone. The commands that
 * change prices or money ({@code /shop reload}, {@code /shop preset},
 * {@code /economy give}, {@code /economy reset}) are restricted to whoever
 * owns the server, which in a single-player world means the host.
 *
 * <p>Where a command has a GUI, it opens the screen through
 * {@link ShopScreens#open} (a client-side screen driven by the server snapshot)
 * rather than a server-side container: there is no menu to desynchronise and
 * no slot a click could duplicate items through. Commands without a player
 * (a command block, the console) print the same information as text.
 */
public final class ShopCommands {
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
		.withZone(ZoneId.systemDefault());

	private ShopCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			dispatcher.register(shopCommand());
			dispatcher.register(sellCommand());
			dispatcher.register(literal("balance").executes(ShopCommands::balance));
			dispatcher.register(literal("bal").executes(ShopCommands::balance));
			dispatcher.register(economyCommand());
		});
	}

	private static LiteralArgumentBuilder<CommandSourceStack> literal(String name) {
		return Commands.literal(name);
	}

	// ==================================================================
	// /shop
	// ==================================================================

	private static LiteralArgumentBuilder<CommandSourceStack> shopCommand() {
		return literal("shop")
			.executes(context -> openShop(context.getSource()))
			.then(literal("categories").executes(ShopCommands::listCategories))
			.then(literal("search")
				.then(Commands.argument("query", StringArgumentType.greedyString())
					.executes(ShopCommands::search)))
			.then(literal("history").executes(ShopCommands::history))
			.then(literal("balance").executes(ShopCommands::balance))
			.then(literal("list").executes(ShopCommands::listCatalogue))
			.then(literal("reload")
				.requires(ShopCommands::isOwner)
				.executes(ShopCommands::reload))
			.then(literal("preset")
				.requires(ShopCommands::isOwner)
				.executes(ShopCommands::showPresets)
				.then(Commands.argument("name", StringArgumentType.word())
					.suggests(suggestPresets())
					.executes(ShopCommands::applyPreset)));
	}

	private static int openShop(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendSuccess(() -> Component.literal("The shop is a screen; run this in-game."), false);
			return 0;
		}
		ShopScreens.open(player, ShopScreens.Page.MAIN);
		return 1;
	}

	private static int listCategories(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}
		Catalog catalog = economy.service().catalog();
		source.sendSuccess(() -> Component.literal(header("Shop categories")), false);
		for (dev.donut.economy.config.ShopCategory category : dev.donut.economy.config.ShopCategory.values()) {
			int size = catalog.categorySize(category);
			source.sendSuccess(() -> Component.literal("  " + category.displayName() + " (" + category.key() + "): "
				+ size + " items"), false);
		}
		return 1;
	}

	private static int search(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}
		String query = StringArgumentType.getString(context, "query");
		ServerPlayer player = source.getPlayer();
		if (player != null) {
			// In game, the screen shows the same results with prices and buy
			// buttons; the chat listing is for the console and command blocks.
			ShopScreens.openSearch(player, query);
			return 1;
		}
		CurrencyFormat currency = currency();
		List<CatalogItem> results = economy.service().catalog().search(query, 20);
		if (results.isEmpty()) {
			source.sendSuccess(() -> Component.literal("No items matched \"" + query + "\"."), false);
			return 0;
		}
		source.sendSuccess(() -> Component.literal(header("Search: " + query)), false);
		for (CatalogItem item : results) {
			source.sendSuccess(() -> Component.literal("  " + item.displayName() + " — buy "
				+ (item.purchasable() ? currency.format(item.buyPrice()) : "n/a") + ", sell "
				+ (item.sellable() ? currency.format(item.sellPrice()) : "n/a")), false);
		}
		return results.size();
	}

	private static int history(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			return printHistoryText(source);
		}
		ShopScreens.open(player, ShopScreens.Page.HISTORY);
		return 1;
	}

	private static int printHistoryText(CommandSourceStack source) {
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendSuccess(() -> Component.literal("History is per player; run this in-game."), false);
			return 0;
		}
		Account account = economy.accountFor(player);
		CurrencyFormat currency = currency();
		source.sendSuccess(() -> Component.literal(header("Transaction history")), false);
		List<Transaction> transactions = account.history();
		if (transactions.isEmpty()) {
			source.sendSuccess(() -> Component.literal("  No transactions yet."), false);
			return 0;
		}
		int shown = 0;
		for (Transaction transaction : transactions) {
			if (shown++ >= 10) {
				break;
			}
			source.sendSuccess(() -> Component.literal("  " + TIME.format(Instant.ofEpochMilli(transaction.time()))
				+ "  " + transaction.type().name().toLowerCase(Locale.ROOT) + "  " + transaction.quantity() + " x "
				+ (transaction.displayName().isEmpty() ? "money" : transaction.displayName()) + "  "
				+ currency.format(transaction.total())), false);
		}
		return shown;
	}

	private static int listCatalogue(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}
		Catalog catalog = economy.service().catalog();
		source.sendSuccess(() -> Component.literal(header("Catalogue (" + catalog.size() + " entries)")), false);
		for (dev.donut.economy.config.ShopCategory category : dev.donut.economy.config.ShopCategory.values()) {
			StringBuilder line = new StringBuilder("  " + category.displayName() + ": ");
			List<CatalogItem> items = catalog.category(category);
			for (int i = 0; i < items.size(); i++) {
				if (i > 0) {
					line.append(", ");
				}
				line.append(items.get(i).id().replace("minecraft:", ""));
			}
			if (items.isEmpty()) {
				line.append("(empty)");
			}
			source.sendSuccess(() -> Component.literal(line.toString()), false);
		}
		return catalog.size();
	}

	private static int reload(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		CatalogManager manager = DonutEconomy.get().catalogManager();
		int problems = manager.reload(true);
		WorldEconomy economy = ServerHooks.economyOrNull();
		if (economy != null) {
			economy.service().setCatalog(manager.catalog());
		}
		Catalog catalog = manager.catalog();
		if (problems == 0) {
			source.sendSuccess(() -> Component.literal("Reloaded prices.json: " + catalog.size()
				+ " entries, no problems.").withStyle(ChatFormatting.GREEN), true);
		} else {
			source.sendSuccess(() -> Component.literal("Reloaded prices.json with " + problems
				+ " problem(s); see the log for details.").withStyle(ChatFormatting.YELLOW), true);
		}
		return catalog.size();
	}

	private static int showPresets(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		source.sendSuccess(() -> Component.literal("Presets: " + DatabaseDefaults.Preset.keys()
			+ " (current: " + DonutEconomy.get().configManager().settings().pricePreset + ")"), false);
		return 1;
	}

	private static int applyPreset(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		String name = StringArgumentType.getString(context, "name");
		DatabaseDefaults.Preset preset = null;
		for (DatabaseDefaults.Preset candidate : DatabaseDefaults.Preset.values()) {
			if (candidate.key().equalsIgnoreCase(name)) {
				preset = candidate;
			}
		}
		if (preset == null) {
			source.sendFailure(Component.literal("Unknown preset \"" + name + "\". Available: "
				+ DatabaseDefaults.Preset.keys()));
			return 0;
		}

		final DatabaseDefaults.Preset chosen = preset;
		int problems = DonutEconomy.get().catalogManager().applyPreset(chosen);
		WorldEconomy economy = ServerHooks.economyOrNull();
		if (economy != null) {
			economy.service().setCatalog(DonutEconomy.get().catalogManager().catalog());
		}
		if (problems < 0) {
			source.sendFailure(Component.literal("Could not write prices.json."));
			return 0;
		}
		source.sendSuccess(() -> Component.literal("Applied the " + chosen.key()
			+ " price preset to prices.json.").withStyle(ChatFormatting.GREEN), true);
		return 1;
	}

	// ==================================================================
	// /sell
	// ==================================================================

	private static LiteralArgumentBuilder<CommandSourceStack> sellCommand() {
		return literal("sell")
			.executes(context -> openSell(context.getSource()))
			.then(literal("hand").executes(ShopCommands::sellHand))
			.then(literal("all").executes(ShopCommands::previewSellAll))
			.then(literal("confirm").executes(ShopCommands::confirmSellAll))
			.then(literal("inventory").executes(context -> openSell(context.getSource())));
	}

	private static int openSell(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendSuccess(() -> Component.literal("The sell screen is a screen; run this in-game."), false);
			return 0;
		}
		ShopScreens.open(player, ShopScreens.Page.SELL);
		return 1;
	}

	private static int sellHand(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player can sell what they are holding."));
			return 0;
		}
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}

		var held = player.getMainHandItem();
		if (held.isEmpty()) {
			source.sendFailure(Component.literal("You are not holding anything."));
			return 0;
		}
		String id = dev.donut.economy.game.ItemResolver.idOf(held);
		TransactionResult result = economy.service().sell(economy.accountIdFor(player),
			new PlayerInventoryBridge(player), id, held.getCount(), true);
		return reportSale(source, result, economy, player);
	}

	/**
	 * {@code /sell all} shows the total before anything is taken.
	 *
	 * <p>The preview is built from what is actually sellable right now, so the
	 * numbers the player agrees to are the numbers that get paid.
	 */
	private static int previewSellAll(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player has an inventory to sell."));
			return 0;
		}
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}

		PlayerInventoryBridge inventory = new PlayerInventoryBridge(player);
		dev.donut.economy.game.MoveCursor.begin(player);
		try {
			return showSellAllPreview(source, inventory, economy, player);
		} finally {
			dev.donut.economy.game.MoveCursor.end(player);
		}
	}

	private static int showSellAllPreview(CommandSourceStack source, PlayerInventoryBridge inventory,
			WorldEconomy economy, ServerPlayer player) {
		CurrencyFormat currency = currency();
		Catalog catalog = economy.service().catalog();
		List<String> lines = new ArrayList<>();
		int totalItems = 0;
		long totalValue = 0;

		for (String id : inventory.sellableItemIds()) {
			CatalogItem item = catalog.get(id);
			if (item == null || !item.sellable()) {
				continue;
			}
			int available = inventory.countEligible(id, item.allowCustom(), false);
			if (available <= 0) {
				continue;
			}
			long value = Money.multiply(item.sellPrice(), available);
			lines.add("  " + available + " x " + item.displayName() + " — " + currency.format(value));
			totalItems += available;
			totalValue += value;
		}

		if (totalItems == 0) {
			source.sendSuccess(() -> Component.literal("No eligible items found."), false);
			return 0;
		}

		source.sendSuccess(() -> Component.literal(header("Sell all preview")), false);
		for (String line : lines) {
			source.sendSuccess(() -> Component.literal(line), false);
		}
		final int count = totalItems;
		final long value = totalValue;
		source.sendSuccess(() -> Component.literal("Total: " + count + " item(s) for " + currency.format(value))
			.withStyle(ChatFormatting.GOLD), false);
		source.sendSuccess(() -> Component.literal("Run /sell confirm to complete the sale, or /sell to pick items "
			+ "one at a time.").withStyle(ChatFormatting.GRAY), false);
		return totalItems;
	}

	private static int confirmSellAll(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendFailure(Component.literal("Only a player has an inventory to sell."));
			return 0;
		}
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}

		// Perform the sale through the same handler the GUI uses, so the preview
		// and the real thing cannot drift apart.
		dev.donut.economy.ShopNetwork.handle(player, ShopPayloads.request(ShopPayloads.Action.SELL_ALL));
		return 1;
	}

	private static int reportSale(CommandSourceStack source, TransactionResult result, WorldEconomy economy,
			ServerPlayer player) {
		CurrencyFormat currency = currency();
		if (result.ok()) {
			source.sendSuccess(() -> Component.literal("Sale successful! You sold " + result.quantity() + " "
				+ result.displayName() + " for " + currency.format(result.total()) + "."), false);
			dev.donut.economy.ShopNetwork.handle(player,ShopPayloads.request(ShopPayloads.Action.OPEN));
			return result.quantity();
		}
		String message = dev.donut.economy.ShopNetwork.messageFor(result.reason(), result.displayName(), currency,
			result);
		source.sendFailure(Component.literal(message));
		return 0;
	}

	// ==================================================================
	// /balance
	// ==================================================================

	private static int balance(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayer();
		if (player == null) {
			source.sendSuccess(() -> Component.literal("Balances are per player; run this in-game."), false);
			return 0;
		}
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}

		CurrencyFormat currency = currency();
		Account account = economy.accountFor(player);
		source.sendSuccess(() -> Component.literal(header("Account")), false);
		source.sendSuccess(() -> Component.literal("Balance: " + currency.format(account.balance()))
			.withStyle(ChatFormatting.GREEN), false);
		source.sendSuccess(() -> Component.literal("Earned: " + currency.format(account.totalEarned())
			+ "   Spent: " + currency.format(account.totalSpent())), false);
		source.sendSuccess(() -> Component.literal("Sales: " + account.saleCount() + "   Purchases: "
			+ account.purchaseCount() + "   Transactions: " + account.transactionCount()), false);
		return 1;
	}

	// ==================================================================
	// /economy
	// ==================================================================

	private static LiteralArgumentBuilder<CommandSourceStack> economyCommand() {
		return literal("economy")
			.executes(ShopCommands::economyInfo)
			.then(literal("info").executes(ShopCommands::economyInfo))
			.then(literal("give")
				.requires(ShopCommands::isOwner)
				.then(Commands.argument("amount", StringArgumentType.word())
					.then(Commands.argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
						.executes(ShopCommands::give))))
			.then(literal("take")
				.requires(ShopCommands::isOwner)
				.then(Commands.argument("amount", StringArgumentType.word())
					.then(Commands.argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
						.executes(ShopCommands::take))))
			.then(literal("reset")
				.requires(ShopCommands::isOwner)
				.executes(ShopCommands::reset));
	}

	private static int economyInfo(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ConfigManager config = DonutEconomy.get().configManager();
		ShopSettings settings = config.settings();
		Catalog catalog = DonutEconomy.get().catalogManager().catalog();
		WorldEconomy economy = ServerHooks.economyOrNull();
		CurrencyFormat currency = settings.currency();

		source.sendSuccess(() -> Component.literal(header("Donut Economy")), false);
		source.sendSuccess(() -> Component.literal("Currency: " + currency.symbol() + "   Starting balance: "
			+ currency.format(settings.startingBalanceCents())), false);
		source.sendSuccess(() -> Component.literal("Preset: " + settings.pricePreset + "   Catalogue: "
			+ catalog.size() + " entries (" + catalog.purchasableCount() + " purchasable)"), false);
		source.sendSuccess(() -> Component.literal("Config: " + config.directory()), false);
		if (economy != null) {
			source.sendSuccess(() -> Component.literal("Economy file: " + economy.file() + "   Accounts: "
				+ economy.store().size()), false);
		}
		if (!catalog.loadProblems().isEmpty()) {
			source.sendSuccess(() -> Component.literal(catalog.loadProblems().size()
				+ " problem(s) in prices.json; run /shop reload after fixing them."), false);
		}
		return 1;
	}

	private static int give(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		return transfer(context, true);
	}

	private static int take(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		return transfer(context, false);
	}

	private static int transfer(CommandContext<CommandSourceStack> context, boolean give)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}

		String raw = StringArgumentType.getString(context, "amount");
		long cents;
		try {
			cents = Money.fromDollars(new java.math.BigDecimal(raw));
		} catch (IllegalArgumentException error) {
			source.sendFailure(Component.literal("\"" + raw + "\" is not an amount of money."));
			return 0;
		}
		if (cents <= 0) {
			source.sendFailure(Component.literal("The amount must be greater than zero."));
			return 0;
		}

		int changed = 0;
		CurrencyFormat currency = currency();
		for (ServerPlayer target : net.minecraft.commands.arguments.EntityArgument.getPlayers(context, "targets")) {
			TransactionResult result = give
				? economy.service().credit(economy.accountIdFor(target), cents, "Command: give")
				: economy.service().debit(economy.accountIdFor(target), cents, "Command: take");
			if (result.ok()) {
				changed++;
				target.sendSystemMessage(Component.literal((give ? "Received " : "Lost ") + currency.format(cents)
					+ " (" + currency.format(result.balanceAfter()) + ")").withStyle(ChatFormatting.GOLD));
			} else {
				source.sendFailure(Component.literal(target.getGameProfile().name() + ": "
					+ dev.donut.economy.ShopNetwork.messageFor(result.reason(), "", currency, result)));
			}
		}

		final int count = changed;
		source.sendSuccess(() -> Component.literal((give ? "Gave " : "Took ") + currency.format(cents)
			+ (give ? " to " : " from ") + count + " player(s)."), true);
		economy.saveIfDirty();
		return changed;
	}

	private static int reset(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		WorldEconomy economy = requireEconomy(source);
		if (economy == null) {
			return 0;
		}
		economy.store().clear();
		economy.saveNow();
		source.sendSuccess(() -> Component.literal("Every account has been deleted; new balances start from "
			+ currency().format(DonutEconomy.get().configManager().settings().startingBalanceCents()) + ".")
			.withStyle(ChatFormatting.RED), true);
		return 1;
	}

	// ==================================================================
	// Helpers
	// ==================================================================

	private static boolean isOwner(CommandSourceStack source) {
		// Owner-level commands: on the integrated server this is the host, on a
		// dedicated server it is anyone with the moderator permission.
		if (source.getServer() != null && !source.getServer().isDedicatedServer()) {
			return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)
				|| source.getPlayer() != null;
		}
		return source.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
	}

	private static WorldEconomy requireEconomy(CommandSourceStack source) {
		WorldEconomy economy = ServerHooks.economyOrNull();
		if (economy == null) {
			source.sendFailure(Component.literal("The economy is not open yet; try again once the world has loaded."));
		}
		return economy;
	}

	static CurrencyFormat currency() {
		return DonutEconomy.get().configManager().currency();
	}

	private static String header(String text) {
		return "--- " + text + " ---";
	}

	private static SuggestionProvider<CommandSourceStack> suggestPresets() {
		return (context, builder) -> SharedSuggestionProvider.suggest(
			java.util.Arrays.stream(DatabaseDefaults.Preset.values()).map(DatabaseDefaults.Preset::key).toList(),
			builder);
	}

	/** Item ids, for commands that could take one later. */
	static SuggestionProvider<CommandSourceStack> suggestItems() {
		return (context, builder) -> {
			Catalog catalog = DonutEconomy.get().catalogManager().catalog();
			return SharedSuggestionProvider.suggest(catalog.all().stream().map(CatalogItem::id).toList(), builder);
		};
	}
}
