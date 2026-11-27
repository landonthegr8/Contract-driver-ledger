package com.driverledger.core.export

import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.math.BigDecimal
import java.time.LocalDateTime

/**
 * How a value should be shown in a spreadsheet.
 *
 * The style is chosen per cell rather than per column so that a column of
 * money can still hold a dash where a figure could not be worked out, instead
 * of a misleading 0.00.
 */
enum class CellStyle {
    GENERAL,
    TEXT,
    MONEY,
    MILES,
    GALLONS,
    RATE_PER_MILE,
    RATE_PER_GALLON,
    DATE_TIME,
    DATE,
    PERCENT,
    INTEGER,
    DECIMAL_3,
    HEADER,
}

/** One spreadsheet cell. */
sealed interface Cell {
    val style: CellStyle

    data object Blank : Cell {
        override val style: CellStyle get() = CellStyle.GENERAL
    }

    data class Text(val value: String, override val style: CellStyle = CellStyle.TEXT) : Cell

    data class Number(
        val value: BigDecimal,
        override val style: CellStyle = CellStyle.GENERAL,
    ) : Cell

    data class DateTime(
        val value: LocalDateTime,
        override val style: CellStyle = CellStyle.DATE_TIME,
    ) : Cell

    data class Flag(val value: Boolean) : Cell {
        override val style: CellStyle get() = CellStyle.TEXT
    }

    companion object {
        /** An amount of money, as an exact decimal number. */
        fun money(amount: Money?): Cell =
            amount?.let { Number(it.toBigDecimal(), CellStyle.MONEY) } ?: Blank

        fun miles(distance: Miles?): Cell =
            distance?.let { Number(it.toBigDecimal(), CellStyle.MILES) } ?: Blank

        fun gallons(volume: Gallons?): Cell =
            volume?.let { Number(it.toBigDecimal(), CellStyle.GALLONS) } ?: Blank

        fun integer(value: Int?): Cell =
            value?.let { Number(BigDecimal.valueOf(it.toLong()), CellStyle.INTEGER) } ?: Blank

        fun decimal(value: BigDecimal?, style: CellStyle = CellStyle.DECIMAL_3): Cell =
            value?.let { Number(it, style) } ?: Blank

        /** A share from 0 to 1, shown as a percentage. */
        fun percent(value: BigDecimal?): Cell =
            value?.let { Number(it, CellStyle.PERCENT) } ?: Blank

        fun text(value: String?): Cell =
            if (value.isNullOrEmpty()) Blank else Text(value)

        fun dateTime(value: LocalDateTime?): Cell =
            value?.let { DateTime(it) } ?: Blank
    }
}

/** A column heading and how wide it should open. */
data class Column(val title: String, val width: Int = 14)

/** One worksheet. */
data class Sheet(
    val name: String,
    val columns: List<Column>,
    val rows: List<List<Cell>>,
    /** Keeps the heading row visible while scrolling. */
    val freezeHeader: Boolean = true,
    /** Adds Excel's filter arrows to the heading row. */
    val autoFilter: Boolean = true,
) {
    init {
        require(name.isNotBlank()) { "A sheet needs a name" }
        require(name.length <= MAX_NAME_LENGTH) {
            "A sheet name must be $MAX_NAME_LENGTH characters or fewer: \"$name\""
        }
        require(FORBIDDEN.none { name.contains(it) }) {
            "A sheet name cannot contain any of ${FORBIDDEN.joinToString(" ")}: \"$name\""
        }
        rows.forEachIndexed { index, row ->
            require(row.size <= columns.size) {
                "Row ${index + 1} of sheet \"$name\" has ${row.size} cells " +
                    "but the sheet has ${columns.size} columns"
            }
        }
    }

    companion object {
        const val MAX_NAME_LENGTH: Int = 31
        private val FORBIDDEN = listOf("/", "\\", "?", "*", "[", "]", ":")
    }
}

/** A whole workbook, ready to be written. */
data class Workbook(val sheets: List<Sheet>) {
    init {
        require(sheets.isNotEmpty()) { "A workbook needs at least one sheet" }
        val duplicates = sheets.groupBy { it.name.lowercase() }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) {
            "Two sheets cannot share a name: ${duplicates.joinToString()}"
        }
    }
}
