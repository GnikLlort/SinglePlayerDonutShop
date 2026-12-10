package dev.donut.economy;

import dev.donut.economy.catalog.Catalog;
import dev.donut.economy.config.DatabaseDefaults;
import dev.donut.economy.config.PriceEntry;
import dev.donut.economy.config.PriceFile;
import dev.donut.economy.game.ItemResolver;
import java.util.List;
import java.util.Map;

/**
 * Holds the current catalogue and knows how to replace it.
 *
 * <p>Reloading builds a complete new {@link Catalog} and swaps it in with one
 * assignment, so nothing ever observes a half-read price file. The catalogue
 * is read on the server thread and read on the client thread (to draw the
 * shop), hence {@code volatile}.
 */
public final class CatalogManager {
	private final ConfigManager config;
	private final ItemResolver resolver = new ItemResolver();
	private volatile Catalog catalog;

	public CatalogManager(ConfigManager config) {
		this.config = config;
		this.catalog = Catalog.empty();
	}

	public Catalog catalog() {
		return this.catalog;
	}

	/**
	 * Builds the catalogue for the first time, once the game has finished
	 * registering item components.
	 *
	 * <p>Doing this in the mod's entrypoint would mean reading item data while
	 * Minecraft is still binding registry components, which throws
	 * "Components not bound yet" on any item lookup. Item components are bound
	 * before the client or server starts, so this is called from there.
	 *
	 * @return true when a catalogue was built by this call
	 */
	public synchronized boolean ensureLoaded() {
		if (this.catalog.size() > 0) {
			return false;
		}
		reload(true);
		return true;
	}

	/** Whether a real catalogue has been built yet. */
	public boolean isLoaded() {
		return this.catalog.size() > 0;
	}

	/**
	 * Re-reads {@code prices.json} and rebuilds the catalogue.
	 *
	 * @param fallbackToPreset when the file cannot be read at all, rebuild from
	 *                         the preset in settings rather than leaving an
	 *                         empty shop
	 * @return the number of problems found (0 means a clean load)
	 */
	public int reload(boolean fallbackToPreset) {
		PriceFile.LoadResult loaded = this.config.loadPrices();

		if (loaded.entries().isEmpty() && fallbackToPreset) {
			DonutEconomy.LOGGER.warn("prices.json produced no usable entries; rebuilding it from the {} preset.",
				this.config.settings().pricePreset);
			List<PriceEntry> entries = DatabaseDefaults.catalogue(
				DatabaseDefaults.Preset.byKey(this.config.settings().pricePreset));
			loaded = new PriceFile.LoadResult(byId(entries), loaded.problems());
		}

		Catalog built = Catalog.of(loaded.entries().values(), loaded.problems(),
			this.config.settings().pricePreset, this.resolver);
		this.catalog = built;

		for (String problem : built.loadProblems()) {
			DonutEconomy.LOGGER.warn("prices.json: {}", problem);
		}
		return built.loadProblems().size();
	}

	public int reload() {
		return reload(true);
	}

	private static Map<String, PriceEntry> byId(List<PriceEntry> entries) {
		Map<String, PriceEntry> map = new java.util.LinkedHashMap<>();
		for (PriceEntry entry : entries) {
			map.put(entry.itemId(), entry);
		}
		return map;
	}

	/**
	 * Replaces {@code prices.json} with one of the shipped presets and reloads.
	 * Returns the number of problems found.
	 */
	public int applyPreset(DatabaseDefaults.Preset preset) {
		if (!this.config.writePrices(preset)) {
			return -1;
		}
		this.config.settings().pricePreset = preset.key();
		this.config.saveSettings();
		return reload(false);
	}
}
