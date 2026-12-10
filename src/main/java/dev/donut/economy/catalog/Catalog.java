package dev.donut.economy.catalog;

import dev.donut.economy.config.PriceEntry;
import dev.donut.economy.config.ShopCategory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The loaded shop: prices from {@code prices.json} joined with per-item data.
 *
 * <p>Queries are cheap. Entries are indexed by category once, at load time,
 * and search works on a pre-computed lower-case name plus the item id, so the
 * GUI never sorts or parses anything while a player is looking at it.
 *
 * <p>The catalogue is immutable. A reload builds a new one and swaps it in
 * whole, so a half-loaded file can never be observed.
 */
public final class Catalog {
	/** One entry per item, in file order. */
	private final Map<String, CatalogItem> byId;
	private final Map<ShopCategory, List<CatalogItem>> byCategory;
	private final List<String> loadProblems;
	private final String sourcePreset;
	private final long loadedAt;

	private Catalog(Map<String, CatalogItem> byId, List<String> loadProblems, String sourcePreset) {
		this.byId = Collections.unmodifiableMap(byId);
		this.loadProblems = List.copyOf(loadProblems);
		this.sourcePreset = sourcePreset;
		this.loadedAt = System.currentTimeMillis();

		Map<ShopCategory, List<CatalogItem>> grouped = new EnumMap<>(ShopCategory.class);
		for (ShopCategory category : ShopCategory.values()) {
			grouped.put(category, new ArrayList<>());
		}
		for (CatalogItem item : byId.values()) {
			grouped.get(item.category()).add(item);
		}
		for (List<CatalogItem> items : grouped.values()) {
			items.sort((left, right) -> left.displayName().compareToIgnoreCase(right.displayName()));
		}
		this.byCategory = Collections.unmodifiableMap(grouped);
	}

	/** An empty catalogue, used before the first load and after a failed one. */
	public static Catalog empty() {
		return new Catalog(new LinkedHashMap<>(), List.of("the catalogue has not been loaded yet"), "none");
	}

	public static Catalog of(Collection<PriceEntry> entries, List<String> problems, String preset,
			ItemMetadata metadata) {
		Map<String, CatalogItem> byId = new LinkedHashMap<>();
		List<String> allProblems = new ArrayList<>(problems);

		for (PriceEntry entry : entries) {
			ItemMeta meta = metadata.lookup(entry.itemId());
			if (meta == null) {
				String hint = dev.donut.economy.config.DatabaseDefaults.explanationFor(entry.itemId());
				allProblems.add(entry.itemId() + ": no such item in this version of Minecraft"
					+ (hint == null ? "" : " (" + hint + ")") + "; the entry was skipped");
				continue;
			}
			ShopCategory category = ShopCategory.byKey(entry.categoryId());
			if (category == null) {
				allProblems.add(entry.itemId() + ": unknown category \"" + entry.categoryId() + "\"");
				continue;
			}
			if (!entry.purchasable() && !entry.sellable()) {
				// Still listed: an item that is neither bought nor sold can be shown
				// greyed out so players know it exists in the catalogue.
				allProblems.add(entry.itemId() + ": neither buying nor selling is enabled for it");
			}
			byId.put(entry.itemId(), new CatalogItem(entry.itemId(), meta.stackSize(), category, entry.buyPrice(),
				entry.sellPrice(), entry.buyEnabled(), entry.sellEnabled(), entry.allowCustomItems(),
				meta.displayName()));
		}

		return new Catalog(byId, allProblems, preset);
	}

	public CatalogItem get(String itemId) {
		return itemId == null ? null : this.byId.get(itemId);
	}

	public Collection<CatalogItem> all() {
		return this.byId.values();
	}

	public int size() {
		return this.byId.size();
	}

	public List<CatalogItem> category(ShopCategory category) {
		return this.byCategory.getOrDefault(category, List.of());
	}

	public int categorySize(ShopCategory category) {
		return category(category).size();
	}

	public List<String> loadProblems() {
		return this.loadProblems;
	}

	public String sourcePreset() {
		return this.sourcePreset;
	}

	public long loadedAt() {
		return this.loadedAt;
	}

	/** How many entries can currently be bought. */
	public int purchasableCount() {
		int count = 0;
		for (CatalogItem item : this.byId.values()) {
			if (item.purchasable()) {
				count++;
			}
		}
		return count;
	}

	/**
	 * Search across item names, item ids and category names.
	 *
	 * <p>Matching is case-insensitive and substring-based, so {@code "stone"}
	 * finds stone, deepslate-adjacent blocks whose name contains "stone", and
	 * every block because the category is called "Blocks" only when the query
	 * actually names the category. Results keep catalogue order (category, then
	 * name) so paging through them is stable.
	 *
	 * @param limit the most results to return, or 0 for no limit
	 */
	public List<CatalogItem> search(String query, int limit) {
		if (query == null || query.isBlank()) {
			return List.of();
		}
		String needle = query.trim().toLowerCase(Locale.ROOT).replace('_', ' ');

		List<ShopCategory> matchingCategories = new ArrayList<>();
		for (ShopCategory category : ShopCategory.values()) {
			String name = category.displayName().toLowerCase(Locale.ROOT);
			if (name.contains(needle) || category.key().contains(needle)) {
				matchingCategories.add(category);
			}
		}

		List<CatalogItem> results = new ArrayList<>();
		for (ShopCategory category : ShopCategory.values()) {
			for (CatalogItem item : category(category)) {
				if (matches(item, needle) || matchingCategories.contains(item.category())) {
					results.add(item);
					if (limit > 0 && results.size() >= limit) {
						return results;
					}
				}
			}
		}
		return results;
	}

	private static boolean matches(CatalogItem item, String needle) {
		String name = item.displayName().toLowerCase(Locale.ROOT);
		if (name.contains(needle)) {
			return true;
		}
		String id = item.id().toLowerCase(Locale.ROOT);
		return id.contains(needle) || id.replace('_', ' ').contains(needle);
	}

	/** Item data the catalogue needs from the game. */
	public interface ItemMetadata {
		/** Stack size and display name for an item id, or {@code null} if the item does not exist. */
		ItemMeta lookup(String itemId);
	}
}
