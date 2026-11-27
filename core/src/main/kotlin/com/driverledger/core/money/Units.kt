package com.driverledger.core.money

import java.math.BigDecimal
import java.math.RoundingMode

/** How many thousandths make one whole unit. */
private const val MILLI: Long = 1_000L

private val MILLI_BD: BigDecimal = BigDecimal.valueOf(MILLI)

private val NUMBER = Regex("""\d+(\.\d+)?|\.\d+""")

/**
 * A distance, stored as a whole number of **thousandths of a mile**.
 *
 * Thousandths are finer than any odometer or delivery app reports (both show
 * tenths at best), so nothing a driver can type is ever rounded away. Distances
 * may be negative only as the result of a subtraction, which is how an
 * "actual minus offered" difference is represented.
 */
@JvmInline
value class Miles private constructor(val milliMiles: Long) : Comparable<Miles> {

    val isZero: Boolean get() = milliMiles == 0L
    val isNegative: Boolean get() = milliMiles < 0L
    val isPositive: Boolean get() = milliMiles > 0L

    operator fun plus(other: Miles): Miles = Miles(Math.addExact(milliMiles, other.milliMiles))

    operator fun minus(other: Miles): Miles = Miles(Math.subtractExact(milliMiles, other.milliMiles))

    operator fun unaryMinus(): Miles = Miles(Math.negateExact(milliMiles))

    fun abs(): Miles = if (milliMiles < 0) Miles(Math.negateExact(milliMiles)) else this

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(milliMiles, 3)

    override fun compareTo(other: Miles): Int = milliMiles.compareTo(other.milliMiles)

    /** `12.300`. Always three decimal places. */
    fun toPlainString(): String = toBigDecimal().toPlainString()

    override fun toString(): String = toPlainString()

    companion object {
        val ZERO: Miles = Miles(0L)

        fun ofMilliMiles(milliMiles: Long): Miles = Miles(milliMiles)

        fun ofWholeMiles(miles: Long): Miles = Miles(Math.multiplyExact(miles, MILLI))

        fun fromBigDecimal(
            value: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): Miles = Miles(value.setScale(3, rounding).movePointRight(3).longValueExact())

        fun parse(raw: String): Miles = parseOrNull(raw)
            ?: throw IllegalArgumentException("Not a distance in miles: \"$raw\"")

        fun parseOrNull(raw: String): Miles? =
            parseThousandths(raw, suffixes = listOf("miles", "mile", "mi"))?.let(::Miles)

        fun sum(distances: Iterable<Miles>): Miles =
            distances.fold(ZERO) { acc, item -> acc + item }

        /**
         * The distance between two odometer readings.
         *
         * Returns `null` when the later reading is smaller than the earlier
         * one, which means the readings are out of order or one was mistyped.
         * An odometer never runs backwards, so this is never silently treated
         * as a negative distance.
         */
        fun between(earlier: Miles, later: Miles): Miles? =
            if (later.milliMiles < earlier.milliMiles) null else later - earlier
    }
}

/**
 * A volume of fuel, stored as a whole number of **thousandths of a gallon**.
 *
 * Pumps report hundredths; thousandths leave room for unit conversion without
 * accumulating error. The same type is used for litres when the user's vehicle
 * is configured in litres — only the label changes, never the arithmetic.
 */
@JvmInline
value class Gallons private constructor(val milliGallons: Long) : Comparable<Gallons> {

    val isZero: Boolean get() = milliGallons == 0L
    val isPositive: Boolean get() = milliGallons > 0L

    operator fun plus(other: Gallons): Gallons =
        Gallons(Math.addExact(milliGallons, other.milliGallons))

    operator fun minus(other: Gallons): Gallons =
        Gallons(Math.subtractExact(milliGallons, other.milliGallons))

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(milliGallons, 3)

    override fun compareTo(other: Gallons): Int = milliGallons.compareTo(other.milliGallons)

    fun toPlainString(): String = toBigDecimal().toPlainString()

    override fun toString(): String = toPlainString()

    companion object {
        val ZERO: Gallons = Gallons(0L)

        fun ofMilliGallons(milliGallons: Long): Gallons = Gallons(milliGallons)

        fun fromBigDecimal(
            value: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): Gallons = Gallons(value.setScale(3, rounding).movePointRight(3).longValueExact())

        fun parse(raw: String): Gallons = parseOrNull(raw)
            ?: throw IllegalArgumentException("Not a quantity of fuel: \"$raw\"")

        fun parseOrNull(raw: String): Gallons? =
            parseThousandths(raw, suffixes = listOf("gallons", "gallon", "gal", "litres", "liters", "l"))
                ?.let(::Gallons)

        fun sum(volumes: Iterable<Gallons>): Gallons =
            volumes.fold(ZERO) { acc, item -> acc + item }
    }
}

/**
 * Shared reader for the quantity types: trims, drops a unit suffix, removes
 * thousands separators, and rounds to thousandths half up. Returns `null` for
 * anything it does not fully understand, so a caller never has to guess
 * whether a value was partially parsed.
 */
private fun parseThousandths(raw: String, suffixes: List<String>): Long? {
    var text = raw.trim().lowercase()
    if (text.isEmpty()) return null

    var negative = false
    if (text.startsWith("-")) {
        negative = true
        text = text.drop(1).trim()
    }
    text = text.removePrefix("+").trim()

    for (suffix in suffixes.sortedByDescending { it.length }) {
        if (text.endsWith(suffix)) {
            text = text.dropLast(suffix.length).trim()
            break
        }
    }
    text = text.replace(",", "").replace(" ", "").replace(" ", "")
    if (text.isEmpty() || !NUMBER.matches(text)) return null

    return try {
        val scaled = BigDecimal(text).setScale(3, RoundingMode.HALF_UP).multiply(MILLI_BD)
        val value = scaled.longValueExact()
        if (negative) Math.negateExact(value) else value
    } catch (_: ArithmeticException) {
        null
    } catch (_: NumberFormatException) {
        null
    }
}
