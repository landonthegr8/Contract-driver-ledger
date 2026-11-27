package com.driverledger.core.money

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration

/**
 * Rates are stored as a whole number of **micro-cents** per unit: one cent is
 * 1,000,000 micro-cents.
 *
 * That resolution exists because the numbers it holds are genuinely finer than
 * cents. Pump prices carry tenths of a cent ($3.459 a gallon). The IRS
 * business mileage rate and most depreciation estimates are quoted in tenths
 * of a cent a mile. Storing those as cents would round away real money on
 * every single trip; storing them as floating point would make two identical
 * exports disagree.
 */
private const val MICRO_CENTS_PER_CENT: Long = 1_000_000L

private val MICRO_CENTS_PER_CENT_BD: BigDecimal = BigDecimal.valueOf(MICRO_CENTS_PER_CENT)
private val THOUSAND: BigDecimal = BigDecimal.valueOf(1_000L)
private val SECONDS_PER_HOUR: BigDecimal = BigDecimal.valueOf(3_600L)

/**
 * Converts a micro-cent total into whole cents.
 *
 * This is the single place where sub-cent precision becomes money, and it is
 * the only rounding step in any cost calculation. Every caller passes through
 * here so that the rule is stated once and tested once.
 */
private fun microCentsToMoney(microCents: BigDecimal, rounding: RoundingMode): Money =
    Money.ofCents(
        microCents.divide(MICRO_CENTS_PER_CENT_BD, 0, rounding).longValueExact()
    )

/** An amount of money for every mile driven, such as a maintenance allowance. */
@JvmInline
value class MoneyPerMile private constructor(val microCentsPerMile: Long) : Comparable<MoneyPerMile> {

    val isZero: Boolean get() = microCentsPerMile == 0L

    operator fun plus(other: MoneyPerMile): MoneyPerMile =
        MoneyPerMile(Math.addExact(microCentsPerMile, other.microCentsPerMile))

    /**
     * The cost of driving [distance] at this rate, rounded to whole cents.
     *
     * A negative distance yields a negative cost, which is what makes an
     * "actual minus offered miles" adjustment work out correctly.
     */
    fun costOf(distance: Miles, rounding: RoundingMode = RoundingMode.HALF_UP): Money =
        microCentsToMoney(
            BigDecimal.valueOf(microCentsPerMile)
                .multiply(BigDecimal.valueOf(distance.milliMiles))
                .divide(THOUSAND),
            rounding,
        )

    /** This rate as currency units per mile, for example `0.0850`. */
    fun toBigDecimal(scale: Int = 4): BigDecimal =
        BigDecimal.valueOf(microCentsPerMile)
            .divide(MICRO_CENTS_PER_CENT_BD.multiply(BigDecimal.valueOf(100L)), scale, RoundingMode.HALF_UP)

    override fun compareTo(other: MoneyPerMile): Int =
        microCentsPerMile.compareTo(other.microCentsPerMile)

    override fun toString(): String = "${toBigDecimal()}/mi"

    companion object {
        val ZERO: MoneyPerMile = MoneyPerMile(0L)

        fun ofMicroCents(microCentsPerMile: Long): MoneyPerMile = MoneyPerMile(microCentsPerMile)

        /** From a rate written in currency units, for example `0.085` for 8.5 cents a mile. */
        fun fromBigDecimal(
            perMile: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): MoneyPerMile = MoneyPerMile(
            perMile.multiply(BigDecimal.valueOf(100L))
                .multiply(MICRO_CENTS_PER_CENT_BD)
                .setScale(0, rounding)
                .longValueExact()
        )

        fun parseOrNull(raw: String): MoneyPerMile? {
            val cleaned = raw.trim().removeSuffix("/mi").removeSuffix("/mile").trim()
            val money = Money.parseOrNull(cleaned) ?: return null
            return ofMicroCents(Math.multiplyExact(money.cents, MICRO_CENTS_PER_CENT))
        }

        /**
         * The rate implied by spending [cost] over [distance].
         *
         * Returns `null` for a zero distance: a cost per mile over no miles is
         * undefined, and inventing a number here is how a dashboard ends up
         * showing infinity.
         */
        fun from(cost: Money, distance: Miles): MoneyPerMile? {
            if (distance.milliMiles == 0L) return null
            return MoneyPerMile(
                BigDecimal.valueOf(cost.cents)
                    .multiply(MICRO_CENTS_PER_CENT_BD)
                    .multiply(THOUSAND)
                    .divide(BigDecimal.valueOf(distance.milliMiles), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            )
        }
    }
}

/** A fuel price, in money for every gallon (or litre). */
@JvmInline
value class MoneyPerGallon private constructor(val microCentsPerGallon: Long) : Comparable<MoneyPerGallon> {

    val isZero: Boolean get() = microCentsPerGallon == 0L
    val isPositive: Boolean get() = microCentsPerGallon > 0L

    /** The cost of buying [volume] at this price, rounded to whole cents. */
    fun costOf(volume: Gallons, rounding: RoundingMode = RoundingMode.HALF_UP): Money =
        microCentsToMoney(
            BigDecimal.valueOf(microCentsPerGallon)
                .multiply(BigDecimal.valueOf(volume.milliGallons))
                .divide(THOUSAND),
            rounding,
        )

    fun toBigDecimal(scale: Int = 3): BigDecimal =
        BigDecimal.valueOf(microCentsPerGallon)
            .divide(MICRO_CENTS_PER_CENT_BD.multiply(BigDecimal.valueOf(100L)), scale, RoundingMode.HALF_UP)

    override fun compareTo(other: MoneyPerGallon): Int =
        microCentsPerGallon.compareTo(other.microCentsPerGallon)

    override fun toString(): String = "${toBigDecimal()}/gal"

    companion object {
        val ZERO: MoneyPerGallon = MoneyPerGallon(0L)

        fun ofMicroCents(microCentsPerGallon: Long): MoneyPerGallon =
            MoneyPerGallon(microCentsPerGallon)

        /** From a price written in currency units, for example `3.459`. */
        fun fromBigDecimal(
            perGallon: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): MoneyPerGallon = MoneyPerGallon(
            perGallon.multiply(BigDecimal.valueOf(100L))
                .multiply(MICRO_CENTS_PER_CENT_BD)
                .setScale(0, rounding)
                .longValueExact()
        )

        fun parse(raw: String): MoneyPerGallon = parseOrNull(raw)
            ?: throw IllegalArgumentException("Not a fuel price: \"$raw\"")

        fun parseOrNull(raw: String): MoneyPerGallon? {
            var text = raw.trim().lowercase()
            for (suffix in listOf("/gallon", "/gal", "per gallon", "/litre", "/liter", "/l")) {
                if (text.endsWith(suffix)) {
                    text = text.dropLast(suffix.length).trim()
                    break
                }
            }
            text = text.removePrefix("$").trim()
            if (text.isEmpty()) return null
            val value = try {
                BigDecimal(text.replace(",", ""))
            } catch (_: NumberFormatException) {
                return null
            }
            if (value.signum() < 0) return null
            return try {
                fromBigDecimal(value)
            } catch (_: ArithmeticException) {
                null
            }
        }

        /**
         * The price implied by paying [total] for [volume].
         *
         * Returns `null` for a zero volume, which is a receipt that cannot be
         * turned into a price.
         */
        fun from(total: Money, volume: Gallons): MoneyPerGallon? {
            if (volume.milliGallons <= 0L) return null
            return MoneyPerGallon(
                BigDecimal.valueOf(total.cents)
                    .multiply(MICRO_CENTS_PER_CENT_BD)
                    .multiply(THOUSAND)
                    .divide(BigDecimal.valueOf(volume.milliGallons), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            )
        }
    }
}

/** An amount of money for every hour worked, such as a phone or insurance allowance. */
@JvmInline
value class MoneyPerHour private constructor(val microCentsPerHour: Long) : Comparable<MoneyPerHour> {

    val isZero: Boolean get() = microCentsPerHour == 0L

    /** The cost of [elapsed] at this rate, rounded to whole cents. */
    fun costOf(elapsed: Duration, rounding: RoundingMode = RoundingMode.HALF_UP): Money {
        if (elapsed.isZero || elapsed.isNegative) return Money.ZERO
        return microCentsToMoney(
            BigDecimal.valueOf(microCentsPerHour)
                .multiply(BigDecimal.valueOf(elapsed.seconds))
                .divide(SECONDS_PER_HOUR, 6, RoundingMode.HALF_UP),
            rounding,
        )
    }

    fun toBigDecimal(scale: Int = 2): BigDecimal =
        BigDecimal.valueOf(microCentsPerHour)
            .divide(MICRO_CENTS_PER_CENT_BD.multiply(BigDecimal.valueOf(100L)), scale, RoundingMode.HALF_UP)

    override fun compareTo(other: MoneyPerHour): Int =
        microCentsPerHour.compareTo(other.microCentsPerHour)

    override fun toString(): String = "${toBigDecimal()}/h"

    companion object {
        val ZERO: MoneyPerHour = MoneyPerHour(0L)

        fun ofMicroCents(microCentsPerHour: Long): MoneyPerHour = MoneyPerHour(microCentsPerHour)

        fun fromBigDecimal(
            perHour: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): MoneyPerHour = MoneyPerHour(
            perHour.multiply(BigDecimal.valueOf(100L))
                .multiply(MICRO_CENTS_PER_CENT_BD)
                .setScale(0, rounding)
                .longValueExact()
        )

        /** The hourly figure implied by earning [amount] over [elapsed]. */
        fun from(amount: Money, elapsed: Duration): MoneyPerHour? {
            if (elapsed.isZero || elapsed.isNegative) return null
            return MoneyPerHour(
                BigDecimal.valueOf(amount.cents)
                    .multiply(MICRO_CENTS_PER_CENT_BD)
                    .multiply(SECONDS_PER_HOUR)
                    .divide(BigDecimal.valueOf(elapsed.seconds), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            )
        }
    }
}

/**
 * How far a vehicle travels on one gallon, stored as thousandths of a mile per
 * gallon so that a measured 27.3456 mpg keeps its meaningful digits.
 */
@JvmInline
value class FuelEfficiency private constructor(val milliMilesPerGallon: Long) : Comparable<FuelEfficiency> {

    val isPositive: Boolean get() = milliMilesPerGallon > 0L

    fun toBigDecimal(): BigDecimal = BigDecimal.valueOf(milliMilesPerGallon, 3)

    /**
     * The fuel cost of one mile at this efficiency and [price].
     *
     * Returns `null` when the efficiency is zero or negative, which cannot
     * describe a vehicle.
     */
    fun fuelCostPerMile(price: MoneyPerGallon): MoneyPerMile? {
        if (milliMilesPerGallon <= 0L) return null
        return MoneyPerMile.ofMicroCents(
            BigDecimal.valueOf(price.microCentsPerGallon)
                .multiply(THOUSAND)
                .divide(BigDecimal.valueOf(milliMilesPerGallon), 0, RoundingMode.HALF_UP)
                .longValueExact()
        )
    }

    override fun compareTo(other: FuelEfficiency): Int =
        milliMilesPerGallon.compareTo(other.milliMilesPerGallon)

    override fun toString(): String = "${toBigDecimal()} mpg"

    companion object {
        fun ofMilliMpg(milliMilesPerGallon: Long): FuelEfficiency =
            FuelEfficiency(milliMilesPerGallon)

        fun fromBigDecimal(
            mpg: BigDecimal,
            rounding: RoundingMode = RoundingMode.HALF_UP,
        ): FuelEfficiency = FuelEfficiency(mpg.setScale(3, rounding).movePointRight(3).longValueExact())

        /**
         * The efficiency measured by covering [distance] on [volume].
         *
         * Returns `null` when either side is zero or negative, so a fill-up
         * with no distance behind it never produces a fake mpg.
         */
        fun measured(distance: Miles, volume: Gallons): FuelEfficiency? {
            if (volume.milliGallons <= 0L || distance.milliMiles <= 0L) return null
            return FuelEfficiency(
                BigDecimal.valueOf(distance.milliMiles)
                    .multiply(THOUSAND)
                    .divide(BigDecimal.valueOf(volume.milliGallons), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            )
        }
    }
}
