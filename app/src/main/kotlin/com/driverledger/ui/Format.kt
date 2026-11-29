package com.driverledger.ui

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Turns exact values into text a person reads.
 *
 * Formatting happens only here, and only at the very edge of the app. Nothing
 * upstream has ever seen a rounded number, so what is shown on screen and what
 * is written to the spreadsheet come from the same exact value.
 *
 * Money is always shown with both decimal places, because "9.1" in a column of
 * earnings is ambiguous and "9.10" is not. A figure that could not be worked
 * out is shown as a dash, never as zero.
 */
object Format {

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a")
    private val DAY_AND_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a")
    private val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
    private val DATE_FIELD: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** `$9.12`, or `-$1.05` with the sign in front of the symbol. */
    fun money(amount: Money?): String {
        if (amount == null) return Strings.NOT_KNOWN
        val magnitude = amount.abs().toBigDecimal().toPlainString()
        return if (amount.isNegative) "-$$magnitude" else "$$magnitude"
    }

    /** Money without the sign, for places where a label already carries it. */
    fun moneyMagnitude(amount: Money?): String =
        if (amount == null) Strings.NOT_KNOWN else "$" + amount.abs().toBigDecimal().toPlainString()

    /** `5.8 mi`, trimming trailing zeros so `5.800` reads as `5.8`. */
    fun miles(distance: Miles?): String {
        if (distance == null) return Strings.NOT_KNOWN
        return trim(distance.toBigDecimal()) + " mi"
    }

    fun milesPlain(distance: Miles?): String {
        if (distance == null) return Strings.NOT_KNOWN
        return trim(distance.toBigDecimal())
    }

    /** `$9.12/h` */
    fun perHour(rate: MoneyPerHour?): String {
        if (rate == null) return Strings.NOT_KNOWN
        return "$" + rate.toBigDecimal(2).toPlainString() + "/h"
    }

    /** `$0.1686/mi`, kept to four places because the digits matter here. */
    fun perMile(rate: MoneyPerMile?): String {
        if (rate == null) return Strings.NOT_KNOWN
        return "$" + rate.toBigDecimal(4).toPlainString() + "/mi"
    }

    /** `$3.459/gal` */
    fun perGallon(rate: com.driverledger.core.money.MoneyPerGallon?): String {
        if (rate == null) return Strings.NOT_KNOWN
        return "$" + rate.toBigDecimal(3).toPlainString() + "/gal"
    }

    /**
     * `13.2 gal`, or `48 L` for a vehicle set up in litres.
     *
     * The unit comes from the vehicle rather than from the value, because the
     * arithmetic is identical either way and only the label differs — which is
     * exactly why the label has to be taken from somewhere deliberate rather
     * than assumed.
     */
    fun volume(
        quantity: com.driverledger.core.money.Gallons?,
        unit: com.driverledger.core.model.FuelUnit,
    ): String {
        if (quantity == null) return Strings.NOT_KNOWN
        return trim(quantity.toBigDecimal()) + " " + unit.shortLabel
    }

    /** `31.2 mpg` */
    fun mpg(efficiency: com.driverledger.core.money.FuelEfficiency?): String {
        if (efficiency == null) return Strings.NOT_KNOWN
        return efficiency.toBigDecimal().setScale(1, RoundingMode.HALF_UP).toPlainString() + " mpg"
    }

    /** `12%`, from a fraction between 0 and 1. */
    fun percent(fraction: BigDecimal?): String {
        if (fraction == null) return Strings.NOT_KNOWN
        return fraction.multiply(BigDecimal.valueOf(100))
            .setScale(0, RoundingMode.HALF_UP)
            .toPlainString() + "%"
    }

    /** `4h 45m`, or `22m` under an hour. Never `0h 22m`. */
    fun duration(elapsed: Duration?): String {
        if (elapsed == null) return Strings.NOT_KNOWN
        val total = elapsed.seconds.coerceAtLeast(0L)
        val hours = total / 3_600
        val minutes = (total % 3_600) / 60
        return when {
            hours == 0L -> "${minutes}m"
            minutes == 0L -> "${hours}h"
            else -> "${hours}h ${minutes}m"
        }
    }

    fun time(moment: Instant?, zone: ZoneId): String =
        moment?.atZone(zone)?.format(TIME) ?: Strings.NOT_KNOWN

    fun dayAndTime(moment: Instant?, zone: ZoneId): String =
        moment?.atZone(zone)?.format(DAY_AND_TIME) ?: Strings.NOT_KNOWN

    fun day(date: LocalDate?): String = date?.format(DAY) ?: Strings.NOT_KNOWN

    /** The shape the date-and-time text fields use, both reading and writing. */
    fun dateField(moment: Instant?, zone: ZoneId): String =
        moment?.atZone(zone)?.format(DATE_FIELD) ?: ""

    fun parseDateField(text: String, zone: ZoneId): Instant? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return try {
            LocalDateTime.parse(trimmed, DATE_FIELD).atZone(zone).toInstant()
        } catch (_: java.time.format.DateTimeParseException) {
            null
        }
    }

    /** `5.800` becomes `5.8`; `6.000` becomes `6`. */
    private fun trim(value: BigDecimal): String {
        val stripped = value.stripTrailingZeros()
        return if (stripped.scale() < 0) {
            stripped.setScale(0).toPlainString()
        } else {
            stripped.toPlainString()
        }
    }
}
