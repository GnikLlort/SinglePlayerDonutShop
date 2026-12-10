package dev.donut.economy.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Turns an amount in cents into the text shown to players.
 *
 * <p>The symbol and the number of decimal places come from
 * {@code settings.json}, so a pack can say {@code £} or {@code 12.5} instead
 * of {@code $} and {@code 12.50}. Amounts keep thousands separators because
 * balances reach the millions quickly and {@code 1234567} is unreadable.
 */
public record CurrencyFormat(String symbol, int decimals) {
	public static final CurrencyFormat DEFAULT = new CurrencyFormat("$", 2);

	public CurrencyFormat {
		if (symbol == null || symbol.isBlank()) {
			symbol = "$";
		}
		symbol = symbol.trim();
		if (decimals < 0) {
			decimals = 0;
		}
		if (decimals > Money.MAX_SCALE) {
			decimals = Money.MAX_SCALE;
		}
	}

	/** {@code $6,400.00}, {@code -$1.50}, or {@code $0} with no decimals. */
	public String format(long cents) {
		boolean negative = cents < 0;
		long absolute = negative ? -cents : cents;

		StringBuilder out = new StringBuilder(24);
		if (negative) {
			out.append('-');
		}
		out.append(this.symbol);

		if (decimals == 0) {
			out.append(groupThousands(absolute / Money.CENTS_PER_UNIT));
			return out.toString();
		}

		BigDecimal value = BigDecimal.valueOf(absolute, 2).setScale(decimals, RoundingMode.HALF_UP);
		String plain = value.toPlainString();
		int dot = plain.indexOf('.');
		String whole = dot < 0 ? plain : plain.substring(0, dot);
		String fraction = dot < 0 ? "" : plain.substring(dot + 1);
		out.append(groupThousands(Long.parseLong(whole)));
		if (!fraction.isEmpty()) {
			out.append('.').append(fraction);
		}
		return out.toString();
	}

	/** {@code $6,400.00} exactly, with no sign, for absolute values. */
	public String formatUnsigned(long cents) {
		return format(cents < 0 ? -cents : cents);
	}

	private static String groupThousands(long value) {
		String digits = Long.toString(value);
		int length = digits.length();
		StringBuilder out = new StringBuilder(length + length / 3);
		for (int i = 0; i < length; i++) {
			if (i > 0 && (length - i) % 3 == 0) {
				out.append(',');
			}
			out.append(digits.charAt(i));
		}
		return out.toString();
	}
}
