package dev.donut.economy;

import dev.donut.economy.config.DatabaseDefaults;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the Donut Economy mod.
 *
 * <p>Initialisation is deliberately small: it creates the directory that holds
 * the configuration, and wires the parts that have to exist before a server
 * starts (the catalogue manager and the network channel). Everything that
 * depends on a running world — the accounts, the economy file for that world,
 * the shop service — is created when the integrated or dedicated server starts
 * and thrown away when it stops. That is what keeps two worlds from sharing a
 * balance.
 */
public final class DonutEconomy implements ModInitializer {
	public static final String MOD_ID = "donut_economy";
	public static final Logger LOGGER = LoggerFactory.getLogger("DonutEconomy");

	private static DonutEconomy instance;

	private ConfigManager configManager;
	private CatalogManager catalogManager;

	@Override
	public void onInitialize() {
		instance = this;

		this.configManager = new ConfigManager(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID));
		this.configManager.initialise();

		// Only the price FILE is read here. Joining prices with real items needs
		// Minecraft's item registry to have bound its components, which has not
		// happened yet during the main entrypoint; CatalogManager.ensureLoaded()
		// finishes the job when a client or server starts.
		this.catalogManager = new CatalogManager(this.configManager);
		this.configManager.validatePriceFile();

		ServerHooks.register();
		LOGGER.info("Donut Economy {} loaded. The catalogue is built when a world starts.", buildIdentity());
	}

	/**
	 * The version string as reported by the mod container, commit included.
	 * Printed at startup so a log always says which build it came from — the
	 * difference between "the fix did not work" and "the fix is not installed"
	 * is otherwise invisible.
	 */
	public static String buildIdentity() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(container -> container.getMetadata().getVersion().getFriendlyString())
			.orElse("(unknown version)");
	}

	public static DonutEconomy get() {
		DonutEconomy local = instance;
		if (local == null) {
			throw new IllegalStateException("Donut Economy has not initialised yet");
		}
		return local;
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public ConfigManager configManager() {
		return this.configManager;
	}

	public CatalogManager catalogManager() {
		return this.catalogManager;
	}

	/** The preset named in the settings, for logging and commands. */
	public DatabaseDefaults.Preset preset() {
		return DatabaseDefaults.Preset.byKey(this.configManager.settings().pricePreset);
	}
}
