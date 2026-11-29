package com.driverledger.core.importer

import com.driverledger.core.model.Ids
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * A field an imported column can be mapped onto.
 *
 * Only [SERVICE] and [OFFERED_AT] are required; everything else is optional,
 * because a driver importing a platform's own download usually gets a handful
 * of columns and nothing more.
 */
enum class TripField(val label: String, val required: Boolean = false) {
    SERVICE("Service", required = true),
    STATUS("Status"),
    OFFERED_AT("Offer time", required = true),
    ACCEPTED_AT("Accepted time"),

    /**
     * Walking into the store, on a shop-and-deliver order.
     *
     * Named to match the exported spreadsheet's column, so a driver restoring
     * their own export can see which goes where. Without these two fields an
     * export could be read back only with the shopping thrown away, which
     * makes the file a record rather than a copy.
     */
    SHOPPING_STARTED_AT("Walked into store at"),
    ITEM_COUNT("Items"),

    STARTED_AT("Start time"),
    COMPLETED_AT("Finish time"),
    OFFERED_PAY("Offered pay"),
    BASE_PAY("Base pay"),
    TIPS("Tips"),
    INCENTIVES("Incentives"),
    OFFERED_MILES("Offer-stated miles"),
    PICKUP_MILES("Miles to pickup"),
    ACTUAL_MILES("Delivery miles"),
    RETURN_MILES("Return miles"),
    NOTES("Notes"),
}

/**
 * How the columns of a particular file line up with [TripField]s.
 *
 * Contract Driver Ledger does not guess. It shows the driver the column headings it
 * found and asks them to point each one at a field, then remembers the mapping
 * for next time. No platform's file layout is assumed anywhere in this code,
 * because no platform guarantees one and a layout that changes silently would
 * corrupt a driver's records.
 */
data class ColumnMapping(
    /** Field to zero-based column index. */
    val columns: Map<TripField, Int>,
    /** The service name to use when the file has no service column. */
    val defaultService: String? = null,
    /** The status to use when the file has no status column. */
    val defaultStatus: TripStatus = TripStatus.COMPLETED,
    /** The zone that date-and-time values without an offset are read in. */
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** Required fields that are neither mapped nor supplied by a default. */
    fun missingRequired(): List<TripField> = TripField.entries.filter { field ->
        field.required &&
            !columns.containsKey(field) &&
            !(field == TripField.SERVICE && defaultService != null)
    }
}

/** Something wrong with one row. The row is skipped; the rest still import. */
data class RowProblem(val lineNumber: Int, val column: String?, val detail: String)

/**
 * The outcome of an import.
 *
 * Rows that parse and rows that do not are both returned. Nothing is written
 * to storage by this class: the app shows the driver what it found, how many
 * rows it could not read and why, and only then offers to save. An import that
 * half-succeeded without telling anyone is worse than one that failed.
 */
data class ImportResult(
    val trips: List<Trip>,
    val problems: List<RowProblem>,
    val rowsRead: Int,
) {
    val importedCount: Int get() = trips.size
    val skippedCount: Int get() = problems.map { it.lineNumber }.distinct().size
    val isClean: Boolean get() = problems.isEmpty()
}

/**
 * Reads trips out of a CSV file the driver chose.
 *
 * This is the only import path in the application, and it is entirely under
 * the driver's control: they pick the file, they map the columns, they see the
 * result before anything is saved.
 */
class TripImporter(
    private val mapping: ColumnMapping,
    /** Resolves a service name to an id, creating one if the driver allows it. */
    private val serviceIdFor: (String) -> String,
    private val vehicleId: String? = null,
    private val newId: () -> String = { Ids.newId() },
) {

    /** Reads [text], treating the first row as headings when [hasHeader]. */
    fun import(text: String, hasHeader: Boolean = true, delimiter: Char = ','): ImportResult {
        val missing = mapping.missingRequired()
        if (missing.isNotEmpty()) {
            return ImportResult(
                trips = emptyList(),
                problems = listOf(
                    RowProblem(
                        lineNumber = 0,
                        column = null,
                        detail = "These fields still need a column: " +
                            missing.joinToString { it.label } + ". Nothing was imported.",
                    )
                ),
                rowsRead = 0,
            )
        }

        val rows = try {
            Csv.parse(text, delimiter)
        } catch (malformed: Csv.MalformedCsv) {
            return ImportResult(
                trips = emptyList(),
                problems = listOf(
                    RowProblem(0, null, malformed.message ?: "The file is not readable as CSV.")
                ),
                rowsRead = 0,
            )
        }

        val body = if (hasHeader) rows.drop(1) else rows
        val trips = mutableListOf<Trip>()
        val problems = mutableListOf<RowProblem>()

        for (row in body) {
            when (val outcome = readRow(row)) {
                is RowOutcome.Parsed -> trips.add(outcome.trip)
                is RowOutcome.Failed -> problems.add(outcome.problem)
            }
        }
        return ImportResult(trips = trips, problems = problems, rowsRead = body.size)
    }

    private sealed interface RowOutcome {
        class Parsed(val trip: Trip) : RowOutcome
        class Failed(val problem: RowProblem) : RowOutcome
    }

    private fun readRow(row: Csv.Row): RowOutcome {
        fun raw(field: TripField): String? {
            val index = mapping.columns[field] ?: return null
            return row.fields.getOrNull(index)?.trim()?.ifEmpty { null }
        }

        fun fail(field: TripField, detail: String) =
            RowOutcome.Failed(RowProblem(row.lineNumber, field.label, detail))

        val serviceName = raw(TripField.SERVICE) ?: mapping.defaultService
        if (serviceName.isNullOrBlank()) {
            return fail(TripField.SERVICE, "No service on this row and no default chosen.")
        }

        val offeredAtText = raw(TripField.OFFERED_AT)
            ?: return fail(TripField.OFFERED_AT, "No offer time on this row.")
        val offeredAt = parseMoment(offeredAtText)
            ?: return fail(
                TripField.OFFERED_AT,
                "\"$offeredAtText\" is not a date and time this app can read. " +
                    "Try 2026-11-27 18:40, 11/27/2026 6:40 PM, or a full ISO 8601 timestamp.",
            )

        val status = raw(TripField.STATUS)?.let { text ->
            readStatus(text) ?: return fail(
                TripField.STATUS,
                "\"$text\" is not a status. Use offered, declined, accepted, completed or cancelled.",
            )
        } ?: mapping.defaultStatus

        val money = mutableMapOf<TripField, Money>()
        for (field in listOf(
            TripField.OFFERED_PAY, TripField.BASE_PAY, TripField.TIPS, TripField.INCENTIVES
        )) {
            val text = raw(field) ?: continue
            val amount = Money.parseOrNull(text)
                ?: return fail(field, "\"$text\" is not an amount of money.")
            if (amount.isNegative) {
                return fail(field, "\"$text\" is negative, which this field cannot be.")
            }
            money[field] = amount
        }

        val miles = mutableMapOf<TripField, Miles>()
        for (field in listOf(
            TripField.OFFERED_MILES,
            TripField.PICKUP_MILES,
            TripField.ACTUAL_MILES,
            TripField.RETURN_MILES,
        )) {
            val text = raw(field) ?: continue
            val distance = Miles.parseOrNull(text)
                ?: return fail(field, "\"$text\" is not a distance in miles.")
            if (distance.isNegative) {
                return fail(field, "\"$text\" is negative, which a distance cannot be.")
            }
            miles[field] = distance
        }

        val itemCount = raw(TripField.ITEM_COUNT)?.let { text ->
            val count = text.trim().toIntOrNull()
                ?: return fail(TripField.ITEM_COUNT, "\"$text\" is not a whole number of items.")
            if (count < 0) {
                return fail(TripField.ITEM_COUNT, "\"$text\" is negative, which a count cannot be.")
            }
            count
        }

        val times = mutableMapOf<TripField, Instant>()
        for (field in listOf(
            TripField.ACCEPTED_AT,
            TripField.SHOPPING_STARTED_AT,
            TripField.STARTED_AT,
            TripField.COMPLETED_AT,
        )) {
            val text = raw(field) ?: continue
            val moment = parseMoment(text)
                ?: return fail(field, "\"$text\" is not a date and time this app can read.")
            times[field] = moment
        }

        val notes = raw(TripField.NOTES)?.take(Trip.MAX_NOTES_LENGTH)

        return try {
            RowOutcome.Parsed(
                Trip(
                    id = newId(),
                    serviceId = serviceIdFor(serviceName),
                    status = status,
                    offeredAt = offeredAt,
                    offeredPay = money[TripField.OFFERED_PAY] ?: Money.ZERO,
                    offeredMiles = miles[TripField.OFFERED_MILES],
                    pickupMiles = miles[TripField.PICKUP_MILES],
                    returnMiles = miles[TripField.RETURN_MILES],
                    acceptedAt = times[TripField.ACCEPTED_AT],
                    shoppingStartedAt = times[TripField.SHOPPING_STARTED_AT],
                    itemCount = itemCount,
                    startedAt = times[TripField.STARTED_AT],
                    completedAt = times[TripField.COMPLETED_AT],
                    basePay = money[TripField.BASE_PAY],
                    tips = money[TripField.TIPS],
                    incentives = money[TripField.INCENTIVES],
                    actualMiles = miles[TripField.ACTUAL_MILES],
                    vehicleId = vehicleId,
                    notes = notes,
                )
            )
        } catch (invalid: IllegalArgumentException) {
            RowOutcome.Failed(
                RowProblem(row.lineNumber, null, invalid.message ?: "This row could not be read.")
            )
        }
    }

    private fun readStatus(text: String): TripStatus? =
        when (text.trim().lowercase().replace(" ", "_")) {
            "offered", "offer", "pending", "new" -> TripStatus.OFFERED
            "declined", "decline", "rejected", "passed", "no" -> TripStatus.DECLINED
            "accepted", "accept", "active", "in_progress", "started" -> TripStatus.ACCEPTED
            "completed", "complete", "delivered", "done", "finished", "paid" -> TripStatus.COMPLETED
            "cancelled", "canceled", "cancel", "unassigned" -> TripStatus.CANCELLED
            else -> null
        }

    /**
     * Reads a date and time in any of the shapes a spreadsheet or a platform
     * download is likely to use.
     *
     * Formats carrying an offset are honoured exactly. Formats without one are
     * read in the mapping's zone, which is the driver's own zone, because that
     * is what a local download means by "6:40 PM". A date on its own is read as
     * the start of that day.
     */
    internal fun parseMoment(text: String): Instant? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null

        // Shapes that carry their own offset or zone are exact; take them first.
        try {
            return Instant.parse(trimmed)
        } catch (_: DateTimeParseException) {
            // not an instant
        }
        try {
            return java.time.OffsetDateTime.parse(trimmed).toInstant()
        } catch (_: DateTimeParseException) {
            // not an offset date-time
        }
        try {
            return java.time.ZonedDateTime.parse(trimmed).toInstant()
        } catch (_: DateTimeParseException) {
            // not a zoned date-time
        }

        for (pattern in LOCAL_DATE_TIME_PATTERNS) {
            try {
                val local = LocalDateTime.parse(trimmed, pattern)
                return local.atZone(mapping.zone).toInstant()
            } catch (_: DateTimeParseException) {
                // try the next shape
            }
        }
        for (pattern in LOCAL_DATE_PATTERNS) {
            try {
                val date = LocalDate.parse(trimmed, pattern)
                return date.atStartOfDay(mapping.zone).toInstant()
            } catch (_: DateTimeParseException) {
                // try the next shape
            }
        }
        return null
    }

    private companion object {
        val LOCAL_DATE_TIME_PATTERNS: List<DateTimeFormatter> = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
            DateTimeFormatter.ofPattern("M/d/yyyy h:mm:ss a"),
            DateTimeFormatter.ofPattern("M/d/yyyy h:mm a"),
            DateTimeFormatter.ofPattern("M/d/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("M/d/yyyy HH:mm"),
            DateTimeFormatter.ofPattern("d/M/yyyy HH:mm"),
            DateTimeFormatter.ofPattern("MMM d, yyyy h:mm a"),
            DateTimeFormatter.ofPattern("MMM d yyyy h:mm a"),
        )

        val LOCAL_DATE_PATTERNS: List<DateTimeFormatter> = listOf(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("M/d/yyyy"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ofPattern("MMM d, yyyy"),
        )
    }
}
