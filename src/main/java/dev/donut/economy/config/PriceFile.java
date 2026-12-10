package dev.donut.economy.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.donut.economy.money.Money;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reads and writes {@code prices.json}.
 *
 * <p>The file is a flat map from item id to a small object:
 *
 * <pre>{@code
 * {
 *   "minecraft:obsidian": {
 *     "buyPrice": 100.00,
 *     "sellPrice": 40.00,
 *     "buyEnabled": true,
 *     "sellEnabled": true,
 *     "category": "blocks"
 *   }
 * }
 * }</pre>
 *
 * <p>The file is validated on load. A broken entry is reported by item id and
 * skipped; the rest of the catalogue still loads, because a single typo should
 * not leave a world without a shop. An entry that is broken in a way that
 * would be dangerous to guess at — a negative price, an unknown category — is
 * never repaired silently.
 *
 * <p>Writes are atomic: a temporary file is written, read back and parsed, and
 * only then moved over the real file. A crash mid-save therefore leaves the
 * previous prices intact.
 */
public final class PriceFile {
	private static final Logger LOGGER = LoggerFactory.getLogger(PriceFile.class);

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create();

	/** {@code namespace:path}, lower case letters, digits, and the usual separators. */
	private static final Pattern ITEM_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

	private PriceFile() {
	}

	public static boolean isValidItemId(String id) {
		return id != null && ITEM_ID.matcher(id).matches();
	}

	/** Converts a dollar amount from the file to cents, rejecting nonsense. */
	static long toCents(String itemId, String field, BigDecimal dollars) {
		if (dollars.signum() < 0) {
			throw new IllegalArgumentException(itemId + ": " + field + " must not be negative");
		}
		if (dollars.scale() > Money.MAX_SCALE) {
			throw new IllegalArgumentException(itemId + ": " + field + " has more than " + Money.MAX_SCALE
				+ " decimal places");
		}
		long cents;
		try {
			cents = Money.fromDollars(dollars);
		} catch (IllegalArgumentException error) {
			throw new IllegalArgumentException(itemId + ": " + field + " is too large");
		}
		if (!Money.isSane(cents)) {
			throw new IllegalArgumentException(itemId + ": " + field + " exceeds the maximum price of "
				+ Money.MAX_AMOUNT + " cents");
		}
		return cents;
	}

	/**
	 * Reads and validates a price file.
	 *
	 * @param path  the file to read
	 * @param strict when true, the first problem aborts the load instead of
	 *               skipping the entry; used when writing a generated file back
	 */
	public static LoadResult load(Path path, boolean strict) throws IOException {
		String json = Files.readString(path, StandardCharsets.UTF_8);
		return parse(json, strict);
	}

	/** Validates price JSON that has already been read into a string. */
	public static LoadResult parse(String json, boolean strict) {
		Map<String, RawPriceEntry> raw;
		try {
			raw = GSON.fromJson(json, new TypeToken<LinkedHashMap<String, RawPriceEntry>>() {
			}.getType());
		} catch (JsonParseException error) {
			return new LoadResult(Map.of(), List.of("prices.json is not valid JSON: " + error.getMessage()));
		}

		if (raw == null) {
			return new LoadResult(Map.of(), List.of("prices.json is empty"));
		}

		Map<String, PriceEntry> entries = new LinkedHashMap<>();
		List<String> problems = new ArrayList<>();

		for (Map.Entry<String, RawPriceEntry> entry : raw.entrySet()) {
			String itemId = entry.getKey() == null ? null : entry.getKey().trim();
			if (entry.getValue() == null) {
				problems.add(itemId + ": entry is null");
				if (strict) {
					return new LoadResult(Map.of(), problems);
				}
				continue;
			}
			PriceEntry.Result parsed = PriceEntry.parse(itemId, entry.getValue());
			if (parsed.ok()) {
				entries.put(parsed.entry().itemId(), parsed.entry());
			} else {
				problems.addAll(parsed.problems());
				if (strict) {
					return new LoadResult(Map.of(), problems);
				}
			}
		}

		return new LoadResult(entries, problems);
	}

	/** Serialises entries back to the on-disk format, sorted by item id. */
	public static String toJson(Collection<PriceEntry> entries) {
		Map<String, Object> sorted = new java.util.TreeMap<>();
		for (PriceEntry entry : entries) {
			Map<String, Object> fields = new LinkedHashMap<>();
			fields.put("buyPrice", dollars(entry.buyPrice()));
			fields.put("sellPrice", dollars(entry.sellPrice()));
			fields.put("buyEnabled", entry.buyEnabled());
			fields.put("sellEnabled", entry.sellEnabled());
			if (entry.allowCustomItems()) {
				fields.put("allowCustomItems", true);
			}
			fields.put("category", entry.categoryId());
			sorted.put(entry.itemId().toLowerCase(Locale.ROOT), fields);
		}
		return GSON.toJson(sorted) + System.lineSeparator();
	}

	private static BigDecimal dollars(long cents) {
		return BigDecimal.valueOf(cents, 2);
	}

	/**
	 * Writes a price file atomically, after checking that what was written
	 * parses back to the same number of entries.
	 */
	public static void save(Path path, Collection<PriceEntry> entries) throws IOException {
		AtomicFile.write(path, toJson(entries), written -> {
			LoadResult check = parse(written, true);
			if (!check.problems().isEmpty()) {
				throw new IOException("Refusing to replace prices.json: the generated file does not validate ("
					+ check.problems().get(0) + ")");
			}
		});
	}

	/** Shared helper: write text to a temporary file, validate, then move it into place. */
	public static final class AtomicFile {
		private AtomicFile() {
		}

		public interface Validator {
			void validate(String written) throws IOException;
		}

		public static void write(Path path, String content, Validator validator) throws IOException {
			Path parent = path.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
			Files.writeString(temporary, content, StandardCharsets.UTF_8);
			try {
				validator.validate(Files.readString(temporary, StandardCharsets.UTF_8));
				try {
					Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
				} catch (AtomicMoveNotSupportedException notAtomic) {
					Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
				}
			} catch (IOException | RuntimeException failure) {
				Files.deleteIfExists(temporary);
				throw failure instanceof IOException io ? io : new IOException(failure);
			}
			LOGGER.debug("Wrote {}", path);
		}
	}

	/** The outcome of a load: the accepted entries and every problem found. */
	public record LoadResult(Map<String, PriceEntry> entries, List<String> problems) {
		public boolean ok() {
			return problems.isEmpty();
		}
	}
}
