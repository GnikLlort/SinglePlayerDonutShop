package dev.donut.economy.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code settings.json}: everything about the shop that is not a price.
 *
 * <p>The class is a plain data holder. Fields are public because that is what
 * Gson reads and writes; the accessors below add the clamping and defaults
 * that keep a hand-edited file from breaking the shop. Out-of-range numbers
 * are corrected and reported, never trusted.
 */
public final class ShopSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** Format version, so a future field change can be migrated. */
	public int configVersion = 1;

	/** Dollars (with decimals) given to a player who has no account yet. */
	public String startingBalance = "10000.00";

	/** The price preset used to seed a new {@code prices.json}. */
	public String pricePreset = "historical";

	/** Symbol shown in front of every amount. */
	public String currencySymbol = "$";

	/** Decimal places shown in prices and balances. */
	public int decimalPlaces = 2;

	/** Keep a separate balance for every world instead of one per player. */
	public boolean perWorldEconomy = true;

	/** Transactions kept on disk per account; older ones are dropped. */
	public int historyLimit = 200;

	/** Purchases that cost at least this many dollars ask for confirmation. */
	public double confirmAboveDollars = 1000.0;

	/** Sales worth at least this many dollars ask for confirmation. */
	public double confirmSalesAboveDollars = 5000.0;

	/** Play a sound on a successful purchase. */
	public boolean soundPurchases = true;

	/** Play a sound on a successful sale. */
	public boolean soundSales = true;

	/** Play a sound when a transaction is refused. */
	public boolean soundFailures = true;

	/** Play a click on navigation. */
	public boolean soundNavigation = true;

	/** Overall volume for shop sounds, 0.0 to 1.0. */
	public double soundVolume = 0.6;

	/** Save the economy file after every transaction rather than on a timer. */
	public boolean saveImmediately = true;

	/** Give a daily login reward. */
	public boolean dailyRewardEnabled = false;

	/** Dollars paid by the daily login reward. */
	public String dailyRewardAmount = "500.00";

	/** Record every problem found while loading in the log. */
	public boolean verboseLogging = false;

	/** Problems found while the file was read; not written back. */
	public transient List<String> loadProblems = new ArrayList<>();

	public static ShopSettings defaults() {
		return new ShopSettings();
	}

	/** Reads settings, repairing anything out of range and noting what was repaired. */
	public static ShopSettings load(Path path) throws IOException {
		if (!Files.exists(path)) {
			ShopSettings fresh = new ShopSettings();
			save(path, fresh);
			return fresh;
		}

		String json = Files.readString(path, StandardCharsets.UTF_8);
		return parse(json);
	}

	public static ShopSettings parse(String json) {
		ShopSettings settings;
		try {
			settings = GSON.fromJson(json, ShopSettings.class);
		} catch (JsonParseException error) {
			ShopSettings fallback = new ShopSettings();
			fallback.loadProblems.add("settings.json is not valid JSON (" + error.getMessage()
				+ "); the built-in defaults are in use for this session");
			return fallback;
		}
		if (settings == null) {
			settings = new ShopSettings();
		}
		settings.normalise();
		return settings;
	}

	public static void save(Path path, ShopSettings settings) throws IOException {
		settings.normalise();
		String json = GSON.toJson(settings);
		PriceFile.AtomicFile.write(path, json, written -> {
			if (GSON.fromJson(written, ShopSettings.class) == null) {
				throw new IOException("generated settings.json did not read back");
			}
		});
	}

	/** Clamps every field into a range the shop can rely on. */
	public void normalise() {
		List<String> problems = new ArrayList<>();

		if (this.decimalPlaces < 0 || this.decimalPlaces > 4) {
			problems.add("decimalPlaces must be between 0 and 4; using 2");
			this.decimalPlaces = 2;
		}
		if (this.historyLimit < 0 || this.historyLimit > 5000) {
			problems.add("historyLimit must be between 0 and 5000; using 200");
			this.historyLimit = 200;
		}
		if (this.soundVolume < 0.0 || this.soundVolume > 1.0) {
			problems.add("soundVolume must be between 0.0 and 1.0; using 0.6");
			this.soundVolume = 0.6;
		}
		if (this.confirmAboveDollars < 0) {
			problems.add("confirmAboveDollars must not be negative; using 0");
			this.confirmAboveDollars = 0;
		}
		if (this.confirmSalesAboveDollars < 0) {
			problems.add("confirmSalesAboveDollars must not be negative; using 0");
			this.confirmSalesAboveDollars = 0;
		}
		if (this.currencySymbol == null || this.currencySymbol.isBlank() || this.currencySymbol.length() > 4) {
			problems.add("currencySymbol must be 1 to 4 characters; using $");
			this.currencySymbol = "$";
		}
		if (!isPositiveAmount(this.startingBalance)) {
			problems.add("startingBalance must be a non-negative number; using 10000.00");
			this.startingBalance = "10000.00";
		}
		if (!isPositiveAmount(this.dailyRewardAmount)) {
			problems.add("dailyRewardAmount must be a non-negative number; using 500.00");
			this.dailyRewardAmount = "500.00";
		}
		boolean knownPreset = false;
		for (DatabaseDefaults.Preset preset : DatabaseDefaults.Preset.values()) {
			if (preset.key().equalsIgnoreCase(this.pricePreset == null ? "" : this.pricePreset)) {
				knownPreset = true;
				this.pricePreset = preset.key();
			}
		}
		if (!knownPreset) {
			problems.add("pricePreset \"" + this.pricePreset + "\" is unknown; using historical");
			this.pricePreset = DatabaseDefaults.Preset.HISTORICAL.key();
		}

		if (!problems.isEmpty()) {
			if (this.loadProblems == null) {
				this.loadProblems = new ArrayList<>();
			}
			this.loadProblems.addAll(problems);
		}
	}

	private static boolean isPositiveAmount(String text) {
		if (text == null) {
			return false;
		}
		try {
			return new java.math.BigDecimal(text.trim()).signum() >= 0;
		} catch (NumberFormatException error) {
			return false;
		}
	}

	/** The starting balance in cents. */
	public long startingBalanceCents() {
		return dev.donut.economy.money.Money.fromDollars(new java.math.BigDecimal(this.startingBalance));
	}

	/** The daily reward in cents. */
	public long dailyRewardCents() {
		return dev.donut.economy.money.Money.fromDollars(new java.math.BigDecimal(this.dailyRewardAmount));
	}

	public dev.donut.economy.money.CurrencyFormat currency() {
		return new dev.donut.economy.money.CurrencyFormat(this.currencySymbol, this.decimalPlaces);
	}
}
