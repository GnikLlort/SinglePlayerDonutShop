package dev.donut.economy.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Integer money arithmetic.
 *
 * <p>All amounts are stored as a {@code long} number of <em>cents</em>. Nothing
 * in the mod ever holds a balance in {@code double}: floating point cannot
 * represent {@code 0.10} exactly, and an economy that loses a cent every so
 * often is not an economy. Dollars only exist at the edges — inside
 * {@code prices.json} and in the text shown to the player.
 *
 * <p>Every operation that can overflow throws instead of wrapping around.
 * A wrapped balance would be negative or absurdly large; a thrown
 * {@link ArithmeticException} is caught by the callers that move money, which
 * then refuse the transaction. Losing a transaction is recoverable, creating
 * money out of a two's-complement rollover is not.
 */
public final class Money {
	/** One hundred cents to the dollar. */
	public static final long CENTS_PER_UNIT = 100L;

	/**
	 * The largest balance the mod will ever hold: roughly $92 quadrillion.
	 *
	 * <p>It is far below {@link Long#MAX_VALUE} so that a plausible sequence of
	 * additions cannot wrap. Being far below {Long#MAX_VALUE} also leaves room
	 * for the sums the history window performs.
	 */
	public static final long MAX_AMOUNT = 9_000_000_000_000_000_00L;

	/** The most decimal places a configured price may use. */
	public static final int MAX_SCALE = 4;

	private Money() {
	}

	/** Converts a JSON dollar amount such as {@code 100.00} to cents. */
	public static long fromDollars(BigDecimal dollars) {
		BigDecimal scaled = dollars.movePointRight(2);
		if (scaled.scale() > 0) {
			scaled = scaled.setScale(0, RoundingMode.HALF_UP);
		}
		try {
			return scaled.longValueExact();
		} catch (ArithmeticException overflow) {
			throw new IllegalArgumentException("Amount is too large to represent: " + dollars, overflow);
		}
	}

	/** Adds two amounts, failing loudly on overflow. */
	public static long add(long a, long b) {
		try {
			return Math.addExact(a, b);
		} catch (ArithmeticException overflow) {
			throw new ArithmeticException("Money addition overflow: " + a + " + " + b);
		}
	}

	/** Subtracts {@code b} from {@code a}, failing loudly on overflow. */
	public static long subtract(long a, long b) {
		try {
			return Math.subtractExact(a, b);
		} catch (ArithmeticException overflow) {
			throw new ArithmeticException("Money subtraction overflow: " + a + " - " + b);
		}
	}

	/** Multiplies a unit price by a quantity, failing loudly on overflow. */
	public static long multiply(long unitPrice, long quantity) {
		try {
			return Math.multiplyExact(unitPrice, quantity);
		} catch (ArithmeticException overflow) {
			throw new ArithmeticException("Money multiplication overflow: " + unitPrice + " x " + quantity);
		}
	}

	/**
	 * True when {@code amount} is a legal balance or price: not negative and
	 * not beyond {@link #MAX_AMOUNT}.
	 */
	public static boolean isSane(long amount) {
		return amount >= 0 && amount <= MAX_AMOUNT;
	}
}
