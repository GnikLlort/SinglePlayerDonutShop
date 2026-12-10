package dev.donut.economy;

import dev.donut.economy.config.DatabaseDefaults;
import dev.donut.economy.config.PriceEntry;
import dev.donut.economy.config.PriceFile;
import dev.donut.economy.config.ShopSettings;
import dev.donut.economy.money.CurrencyFormat;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Owns the files under {@code config/donut-economy/}.
 *
 * <p>Three files live here:
 *
 * <ul>
 *   <li>{@code prices.json} — the catalogue. Created from the selected preset
 *       on first run; reloadable at any time.</li>
 *   <li>{@code settings.json} — everything else (starting balance, currency,
 *       thresholds, sound switches). Created on first run.</li>
 *   <li>{@code presets/} — example price files, one per preset, written
 *       alongside so a player can compare or copy values around.</li>
 * </ul>
 *
 * <p>The economy data itself is not here: balances belong to a world and live
 * in the world folder. See {@link WorldEconomy}.
 */
public final class ConfigManager {
	private final Path directory;
	private ShopSettings settings;
	private final List<String> problems = new ArrayList<>();
	private List<String> priceProblems = List.of();

	public ConfigManager(Path directory) {
		this.directory = directory;
	}

	public Path directory() {
		return this.directory;
	}

	public Path pricesPath() {
		return this.directory.resolve("prices.json");
	}

	public Path settingsPath() {
		return this.directory.resolve("settings.json");
	}

	public Path presetsDirectory() {
		return this.directory.resolve("presets");
	}

	public ShopSettings settings() {
		return this.settings;
	}

	public List<String> problems() {
		return List.copyOf(this.problems);
	}

	public CurrencyFormat currency() {
		return this.settings.currency();
	}

	/** Creates the directory and whatever files are missing. */
	public void initialise() {
		try {
			Files.createDirectories(this.directory);
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not create {}. The shop will use built-in defaults.", this.directory,
				error);
			this.problems.add("could not create the config directory: " + error.getMessage());
			this.settings = ShopSettings.defaults();
			return;
		}

		try {
			this.settings = ShopSettings.load(settingsPath());
			this.problems.addAll(this.settings.loadProblems);
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not read settings.json; defaults are in use.", error);
			this.problems.add("could not read settings.json: " + error.getMessage());
			this.settings = ShopSettings.defaults();
		}

		if (!Files.exists(pricesPath())) {
			writePrices(DatabaseDefaults.Preset.byKey(this.settings.pricePreset));
		}

		writeExamplePresets();

		for (String problem : this.problems) {
			DonutEconomy.LOGGER.warn("Configuration: {}", problem);
		}
	}

	/**
	 * Reads {@code prices.json} and records any problems, without needing
	 * Minecraft. Safe to call from the mod entrypoint: it only touches the file
	 * system, never the item registry.
	 *
	 * @return the number of problems found
	 */
	public int validatePriceFile() {
		PriceFile.LoadResult loaded = loadPrices();
		this.priceProblems = List.copyOf(loaded.problems());
		for (String problem : loaded.problems()) {
			DonutEconomy.LOGGER.warn("prices.json: {}", problem);
		}
		return loaded.problems().size();
	}

	/** Problems found the last time the price file was read. */
	public List<String> priceProblems() {
		return this.priceProblems;
	}

	/** Writes {@code prices.json} from a preset, replacing the current file. */
	public boolean writePrices(DatabaseDefaults.Preset preset) {
		List<PriceEntry> entries = DatabaseDefaults.catalogue(preset);
		return writePrices(entries);
	}

	public boolean writePrices(List<PriceEntry> entries) {
		try {
			PriceFile.save(pricesPath(), entries);
			return true;
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not write prices.json.", error);
			return false;
		}
	}

	/** Reads {@code prices.json}, or seeds it from the preset when missing. */
	public PriceFile.LoadResult loadPrices() {
		if (!Files.exists(pricesPath())) {
			writePrices(DatabaseDefaults.Preset.byKey(this.settings.pricePreset));
		}
		try {
			return PriceFile.load(pricesPath(), false);
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not read prices.json.", error);
			return new PriceFile.LoadResult(java.util.Map.of(),
				List.of("could not read prices.json: " + error.getMessage()));
		}
	}

	/** Re-reads settings.json, keeping the previous values if the file is unreadable. */
	public boolean reloadSettings() {
		try {
			ShopSettings reloaded = ShopSettings.load(settingsPath());
			this.settings = reloaded;
			return true;
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not reload settings.json; keeping the values already in use.", error);
			return false;
		}
	}

	public boolean saveSettings() {
		try {
			ShopSettings.save(settingsPath(), this.settings);
			return true;
		} catch (IOException error) {
			DonutEconomy.LOGGER.error("Could not write settings.json.", error);
			return false;
		}
	}

	/** Writes one example file per preset, for reference and copying. */
	private void writeExamplePresets() {
		Path directory = presetsDirectory();
		try {
			Files.createDirectories(directory);
			for (DatabaseDefaults.Preset preset : DatabaseDefaults.Preset.values()) {
				Path file = directory.resolve(preset.key() + ".json");
				PriceFile.save(file, DatabaseDefaults.catalogue(preset));
			}
		} catch (IOException error) {
			DonutEconomy.LOGGER.warn("Could not write the example presets to {}.", directory, error);
		}
	}
}
