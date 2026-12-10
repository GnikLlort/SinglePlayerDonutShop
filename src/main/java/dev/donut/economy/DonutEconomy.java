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

		this.catalogManager = new CatalogManager(this.configManager);
		this.catalogManager.reload();

		LOGGER.info("Donut Economy: loading the shop commands and network channel...");
		ServerHooks.register();
		LOGGER.info("Donut Economy ready: {} catalogue entries, {} problem(s) in the price file.",
			this.catalogManager.catalog().size(), this.catalogManager.catalog().loadProblems().size());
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
