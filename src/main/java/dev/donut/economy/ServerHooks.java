package dev.donut.economy;

import dev.donut.economy.data.Account;
import dev.donut.economy.economy.TransactionResult;
import dev.donut.economy.money.Money;
import dev.donut.economy.net.ShopPayloads;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wires the economy into a running server.
 *
 * <p>Lifecycle:
 *
 * <ul>
 *   <li><b>server starting</b> — open this world's economy file;</li>
 *   <li><b>player joins</b> — create or load their account, pay the daily
 *       reward if it is due;</li>
 *   <li><b>every 30 seconds</b> — save if something changed, so a crash costs
 *       at most half a minute of history;</li>
 *   <li><b>server stopping</b> — save, and drop the in-memory state so the next
 *       world starts clean.</li>
 * </ul>
 *
 * <p>There is no per-tick work: the tick handler only adds 1 to a counter and
 * acts once every 600 ticks.
 */
public final class ServerHooks {
	private static final Logger LOGGER = LoggerFactory.getLogger(ServerHooks.class);

	/** 30 seconds at 20 ticks per second. */
	private static final int AUTOSAVE_TICKS = 600;

	private static WorldEconomy economy;
	private static int ticks;
	private static boolean registered;

	private ServerHooks() {
	}

	/** The economy of the running server, or {@code null} outside a world. */
	public static WorldEconomy economy() {
		WorldEconomy local = economy;
		if (local == null) {
			throw new IllegalStateException("The economy is not open; no server is running");
		}
		return local;
	}

	public static WorldEconomy economyOrNull() {
		return economy;
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;

		// Without this no /shop, /sell, /balance or /economy command exists at
		// all; it is a separate call from the network registration below.
		dev.donut.economy.command.ShopCommands.register();

		PayloadTypeRegistry.serverboundPlay().register(ShopPayloads.Request.TYPE, ShopPayloads.Request.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopPayloads.Snapshot.TYPE, ShopPayloads.Snapshot.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopPayloads.Result.TYPE, ShopPayloads.Result.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ShopPayloads.History.TYPE, ShopPayloads.History.CODEC);

		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			try {
				// Item components are bound by now, so the catalogue can finally
				// be joined with real items.
				try {
					DonutEconomy.get().catalogManager().ensureLoaded();
				} catch (RuntimeException catalogueFailure) {
					LOGGER.error("The shop catalogue could not be built; the shop will be unavailable this "
						+ "session.", catalogueFailure);
				}
				economy = WorldEconomy.open(server);
				economy.service().setCatalog(DonutEconomy.get().catalogManager().catalog());
				DonutEconomy.get().configManager().validatePriceFile();
				LOGGER.info("Opened the economy at {} ({} mode).", economy.file(),
					economy.perWorld() ? "per-world" : "shared");
			} catch (RuntimeException error) {
				economy = null;
				LOGGER.error("Could not open the economy. The shop will not be available in this session.", error);
			}
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (economy != null) {
				economy.close();
				economy = null;
			}
		});

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.player;
			if (economy == null) {
				return;
			}
			try {
				Account account = economy.accountFor(player);
				onJoin(player, account);
			} catch (RuntimeException error) {
				LOGGER.error("Could not prepare the economy account for {}", player.getUUID(), error);
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (economy != null) {
				economy.saveIfDirty();
			}
		});

		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (economy == null) {
				return;
			}
			if (++ticks >= AUTOSAVE_TICKS) {
				ticks = 0;
				economy.saveIfDirty();
			}
		});

		ServerPlayNetworking.registerGlobalReceiver(ShopPayloads.Request.TYPE,
			(payload, context) -> ShopNetwork.handle(context.player(), payload));

		LOGGER.info("Registered the shop channel and server hooks.");
	}

	private static void onJoin(ServerPlayer player, Account account) {
		var settings = DonutEconomy.get().configManager().settings();
		if (!settings.dailyRewardEnabled) {
			return;
		}

		long today = player.level().getGameTime() / 24000L;
		if (account.lastDailyRewardDay() >= today && account.lastDailyRewardDay() != 0) {
			return;
		}

		long reward = settings.dailyRewardCents();
		if (reward <= 0) {
			return;
		}

		TransactionResult result = economy.service().credit(economy.accountIdFor(player), reward, "Daily reward");
		if (result.ok()) {
			account.setLastDailyRewardDay(today);
			economy.saveIfDirty();
			player.sendSystemMessage(Component.literal("Daily reward: " + settings.currency().format(reward)
				+ " (" + settings.currency().format(account.balance()) + ")").withStyle(ChatFormatting.GREEN));
		}
	}

	/** Saves, used on shutdown and by admin commands. */
	public static void flush() {
		if (economy != null) {
			economy.saveIfDirty();
		}
	}

	/** The daily-reward threshold as a raw amount, for the snapshot. */
	public static long confirmThreshold() {
		var settings = DonutEconomy.get().configManager().settings();
		return settings.confirmAboveDollars > 0
			? Money.fromDollars(java.math.BigDecimal.valueOf(settings.confirmAboveDollars))
			: 0;
	}


}
