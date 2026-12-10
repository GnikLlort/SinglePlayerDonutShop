package dev.donut.economy;

import dev.donut.economy.data.Account;
import dev.donut.economy.data.AccountStore;
import dev.donut.economy.economy.ShopService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The economy for the world that is currently loaded.
 *
 * <p>Balances are per world by default. The economy file therefore lives in
 * the world folder:
 *
 * <pre>{@code
 * <world>/donut-economy/economy.json          one balance per player
 * <world>/donut-economy/economy-<uuid>.json   one balance shared, keyed by the owner
 * }</pre>
 *
 * <p>With {@code perWorldEconomy} switched off in the settings, the file moves
 * to {@code config/donut-economy/} and every world shares it. Either way the
 * file is chosen once, when the server starts: it is never shared between two
 * worlds that are open at different times, and the mod keeps no static
 * balance that could leak from one world to the next.
 *
 * <p>Player accounts are keyed by the player's UUID. In a single-player world
 * that UUID is stable, so the balance survives restarts, crashes and reloads.
 */
public final class WorldEconomy {
	private static final Logger LOGGER = LoggerFactory.getLogger(WorldEconomy.class);

	private final AccountStore store;
	private final ShopService service;
	private final String accountKey;
	private final Path file;
	private final boolean perWorld;

	public WorldEconomy(AccountStore store, ShopService service, String accountKey, Path file, boolean perWorld) {
		this.store = store;
		this.service = service;
		this.accountKey = accountKey;
		this.file = file;
		this.perWorld = perWorld;
	}

	/**
	 * Opens the economy for a server. Called when the server starts and closed
	 * when it stops, so two sessions never share the object.
	 */
	public static WorldEconomy open(MinecraftServer server) {
		ConfigManager config = DonutEconomy.get().configManager();
		boolean perWorld = config.settings().perWorldEconomy;

		Path directory;
		if (perWorld) {
			directory = server.getWorldPath(LevelResource.ROOT).resolve("donut-economy");
		} else {
			directory = config.directory();
		}

		String accountKey = perWorld ? "world" : "global";
		Path file = directory.resolve(perWorld ? "economy.json" : "economy-global.json");

		try {
			Files.createDirectories(directory);
		} catch (IOException error) {
			LOGGER.error("Could not create {}. Balances will not survive this session.", directory, error);
		}

		AccountStore store = new AccountStore(file);
		for (String problem : store.loadProblems()) {
			LOGGER.warn("economy.json: {}", problem);
		}

		ShopService service = new ShopService(store, config.settings(),
			DonutEconomy.get().catalogManager().catalog());
		return new WorldEconomy(store, service, accountKey, file, perWorld);
	}

	public AccountStore store() {
		return this.store;
	}

	public ShopService service() {
		return this.service;
	}

	public String accountKey() {
		return this.accountKey;
	}

	public Path file() {
		return this.file;
	}

	public boolean perWorld() {
		return this.perWorld;
	}

	/**
	 * The account id for a player.
	 *
	 * <p>Per-world economies still keep one balance per player (all players in
	 * a single-player world share the same UUID, and a LAN guest gets their
	 * own). A shared global economy, by contrast, is keyed by the player too,
	 * so turning the switch on later does not merge unrelated balances.
	 */
	public String accountIdFor(ServerPlayer player) {
		UUID uuid = player.getUUID();
		return uuid.toString();
	}

	/** That player's account, created with the starting balance on first use. */
	public Account accountFor(ServerPlayer player) {
		return this.service.account(accountIdFor(player));
	}

	/** Saves right away if a transaction changed something. */
	public void saveAfterTransaction() {
		this.service.saveAfterTransaction();
	}

	/** Writes the store if it is dirty. */
	public void saveIfDirty() {
		this.store.saveIfDirty();
	}

	/** Writes the store, reporting a failure instead of throwing. */
	public void saveNow() {
		try {
			this.store.save();
		} catch (IOException error) {
			LOGGER.error("Could not save the economy file {}.", this.file, error);
		}
	}

	public void close() {
		saveIfDirty();
	}

	/** A short label for "whose money is this", shown on the account screen. */
	public String accountLabel(ServerPlayer player) {
		String name = player.getGameProfile().name();
		if (this.perWorld) {
			return "World: " + name;
		}
		return "Shared economy: " + name;
	}
}
