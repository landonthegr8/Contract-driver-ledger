package com.driverledger.core.money

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * An exact amount of money.
 *
 * Money is stored as a whole number of **cents** in a [Long]. There is no
 * binary floating point anywhere in this type, so `0.1 + 0.2` problems cannot
 * occur, and a value that goes into the database comes back bit-identical.
 *
 * Rounding happens only where it is unavoidable — when a rate is multiplied by
 * a quantity, or when a total is divided — and every such place takes an
 * explicit [RoundingMode]. The default everywhere in Contract Driver Ledger is
 * [RoundingMode.HALF_UP], which is what a person doing the sum on paper would
 * do. See `docs/CALCULATIONS.md`.
 *
 * Range: about ±92,233,720,368,547,758.07. Arithmetic uses the checked
 * `Math.*Exact` helpers, so an overflow throws rather than silently wrapping.
 */
@JvmInline
value class Money private constructor(val cents: Long) : Comparable<Money> {

    val isZero: Boolean get() = cents == 0L
    val isNegative: Boolean get() = cents < 0L
    val isPositive: Boolean get() = cents > 0L

    operator fun plus(other: Money): Money = Money(Math.addExact(cents, other.cents))

    operator fun minus(other: Money): Money = Money(Math.subtractExact(cents, other.cents))

    operator fun unaryMinus(): Money = Money(Math.negateExact(cents))

    operator fun times(factor: Long): Money = Money(Math.multiplyExact(cents, factor))

    operator fun times(factor: Int): Money = times(factor.toLong())

    fun abs(): Money = if (cents < 0) Money(Math.negateExact(cents)) else this

    /**
     * Divides this amount by [divisor], rounding the result to whole cents.
     *
     * Use this for averages and per-unit figures that are only ever displayed.
     * To split an amount into parts that must add back up to the original, use
     * [allocate] instead — repeated division loses cents.
     */
    fun dividedBy(divisor: Long, rounding: RoundingMode = RoundingMode.HALF_UP): Money {
        require(divisor != 0L) { "Cannot divide money by zero" }
        return fromCentsExact(
            toBigDecimal()
                .divide(BigDecimal.valueOf(divisor), 2, rounding)
        )
    }

    /** This amount as a decimal number of currency units, for example `12.34`. */
    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(cents, 2)

    /** The ratio of this amount to [other], or `null` when [other] is zero. */
    fun ratioTo(other: Money, scale: Int = 6): BigDecimal? {
        if (other.cents == 0L) return null
        return toBigDecimal().divide(other.toBigDecimal(), scale, RoundingMode.HALF_UP)
    }

    /**
     * Splits this amount into parts in proportion to [weights], using the
     * largest-remainder method so that the parts always add back up to exactly
     * this amount — no cent is created or lost.
     *
     * Weights must not be negative. When every weight is zero the amount is
     * spread as evenly as possible instead, with the earliest parts taking the
     * leftover cents. An empty weight list returns an empty list.
     */
    fun allocate(weights: List<Long>): List<Money> {
        if (weights.isEmpty()) return emptyList()
        require(weights.none { it < 0L }) { "Allocation weights must not be negative" }

        val totalWeight = weights.fold(0L) { acc, w -> Math.addExact(acc, w) }
        if (totalWeight == 0L) return splitEvenly(weights.size)

        // Exact floor division per part, then hand out the remaining cents to
        // the parts with the largest fractional remainder. Ties go to the
        // earlier part, which keeps the result deterministic.
        val sign = if (cents < 0) -1L else 1L
        val magnitude = Math.abs(cents)

        val base = LongArray(weights.size)
        val remainders = Array(weights.size) { index ->
            val numerator = Math.multiplyExact(magnitude, weights[index])
            base[index] = numerator / totalWeight
            IndexedRemainder(index, numerator % totalWeight)
        }

        var distributed = base.fold(0L) { acc, v -> acc + v }
        var leftover = magnitude - distributed

        remainders.sortWith(
            compareByDescending<IndexedRemainder> { it.remainder }.thenBy { it.index }
        )
        var cursor = 0
        while (leftover > 0) {
            base[remainders[cursor].index]++
            leftover--
            cursor = (cursor + 1) % remainders.size
        }
        distributed = base.fold(0L) { acc, v -> acc + v }
        check(distributed == magnitude) {
            "Allocation lost money: distributed $distributed of $magnitude"
        }
        return base.map { Money(it * sign) }
    }

    /** Splits this amount into [parts] pieces that add back up to exactly this amount. */
    fun splitEvenly(parts: Int): List<Money> {
        require(parts > 0) { "Cannot split money into $parts parts" }
        val sign = if (cents < 0) -1L else 1L
        val magnitude = Math.abs(cents)
        val each = magnitude / parts
        val leftover = (magnitude % parts).toInt()
        return List(parts) { index ->
            Money((each + if (index < leftover) 1L else 0L) * sign)
        }
    }

    override fun compareTo(other: Money): Int = cents.compareTo(other.cents)

    /** `12.34`, or `-12.34`. Always two decimal places, never a currency symbol. */
    fun toPlainString(): String = toBigDecimal().toPlainString()

    override fun toString(): String = toPlainString()

    private class IndexedRemainder(val index: Int, val remainder: Long)

    companion object {
        val ZERO: Money = Money(0L)

        fun ofCents(cents: Long): Money = Money(cents)

        fun ofWholeUnits(units: Long): Money = Money(Math.multiplyExact(units, 100L))

        /**
         * Builds an amount from a decimal value such as `12.34`.
         *
         * More than two decimal places are rounded with [rounding]; pass
         * [RoundingMode.UNNECESSARY] to reject them instead.
         */
        fun fromBigDecimal(
            value: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): Money = fromCentsExact(value.setScale(2, rounding))

        /**
         * Reads an amount typed by a person.
         *
         * Accepts an optional leading or trailing sign, an optional currency
         * symbol, thousands separators, and any number of decimal places
         * (rounded to cents, half up). Blank input, several signs, several
         * decimal points and stray characters are rejected.
         *
         * @throws IllegalArgumentException with a message naming the problem.
         */
        fun parse(raw: String): Money = parseOrNull(raw)
            ?: throw IllegalArgumentException("Not an amount of money: \"$raw\"")

        /** As [parse], but returns `null` instead of throwing. */
        fun parseOrNull(raw: String): Money? {
            var text = raw.trim()
            if (text.isEmpty()) return null

            var negative = false
            // Accounting-style negatives: (12.34)
            if (text.length >= 2 && text.startsWith("(") && text.endsWith(")")) {
                negative = true
                text = text.substring(1, text.length - 1).trim()
            }
            if (text.endsWith("-")) {
                negative = !negative
                text = text.dropLast(1).trim()
            }
            text = text.removePrefix("+").trim()
            if (text.startsWith("-")) {
                negative = !negative
                text = text.drop(1).trim()
            }
            for (symbol in CURRENCY_SYMBOLS) {
                if (text.startsWith(symbol)) {
                    text = text.removePrefix(symbol).trim()
                    break
                }
            }
            text = text.replace(",", "").replace(" ", "").replace(" ", "")
            if (text.isEmpty()) return null
            if (!DECIMAL.matches(text)) return null

            val magnitude = try {
                BigDecimal(text).setScale(2, RoundingMode.HALF_UP)
            } catch (_: ArithmeticException) {
                return null
            } catch (_: NumberFormatException) {
                return null
            }
            val signed = if (negative) magnitude.negate() else magnitude
            return try {
                fromCentsExact(signed)
            } catch (_: ArithmeticException) {
                null
            }
        }

        /** Adds up any number of amounts. An empty sequence sums to [ZERO]. */
        fun sum(amounts: Iterable<Money>): Money =
            amounts.fold(ZERO) { acc, item -> acc + item }

        private val CURRENCY_SYMBOLS = listOf("$", "US$", "USD", "€", "£")
        private val DECIMAL = Regex("""\d+(\.\d+)?|\.\d+""")

        private fun fromCentsExact(scaledToCents: BigDecimal): Money =
            Money(scaledToCents.movePointRight(2).longValueExact())
    }
}

/** Adds up amounts without building an intermediate list. */
fun Iterable<Money>.sumOfMoney(): Money = Money.sum(this)
