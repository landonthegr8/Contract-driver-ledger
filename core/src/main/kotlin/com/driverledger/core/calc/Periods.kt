package com.driverledger.core.calc

import com.driverledger.core.model.CostPeriod
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

/** How far totals are grouped. */
enum class PeriodGranularity { DAY, WEEK, MONTH, YEAR, ALL_TIME }

/**
 * One grouping bucket: a stable id, the dates it covers and a label to show.
 *
 * Buckets are worked out in a named time zone, never in UTC. A trip finished at
 * 00:30 on Saturday belongs to Friday night's takings for a driver in Denver
 * and to Saturday's for a driver in Berlin, and only the zone can decide that.
 * Weeks start on Monday, following ISO-8601, which is also how most delivery
 * platforms draw their pay weeks.
 */
data class PeriodKey(
    val granularity: PeriodGranularity,
    val id: String,
    val start: LocalDate,
    /** The first day *after* this period. */
    val endExclusive: LocalDate,
    val label: String,
) : Comparable<PeriodKey> {
    override fun compareTo(other: PeriodKey): Int = start.compareTo(other.start)
}

object Periods {

    private val DAY_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
    private val MONTH_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val SHORT_DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")

    /** The local date a moment falls on, in [zone]. */
    fun dateOf(moment: Instant, zone: ZoneId): LocalDate =
        moment.atZone(zone).toLocalDate()

    /** The bucket [date] belongs to at [granularity]. */
    fun keyFor(date: LocalDate, granularity: PeriodGranularity): PeriodKey = when (granularity) {
        PeriodGranularity.DAY -> PeriodKey(
            granularity = granularity,
            id = date.toString(),
            start = date,
            endExclusive = date.plusDays(1),
            label = date.format(DAY_LABEL),
        )

        PeriodGranularity.WEEK -> {
            val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val sunday = monday.plusDays(6)
            PeriodKey(
                granularity = granularity,
                id = "W-$monday",
                start = monday,
                endExclusive = monday.plusDays(7),
                label = "Week of ${monday.format(SHORT_DAY)} to ${sunday.format(SHORT_DAY)} ${sunday.year}",
            )
        }

        PeriodGranularity.MONTH -> {
            val month = YearMonth.from(date)
            PeriodKey(
                granularity = granularity,
                id = month.toString(),
                start = month.atDay(1),
                endExclusive = month.plusMonths(1).atDay(1),
                label = month.atDay(1).format(MONTH_LABEL),
            )
        }

        PeriodGranularity.YEAR -> PeriodKey(
            granularity = granularity,
            id = date.year.toString(),
            start = LocalDate.of(date.year, 1, 1),
            endExclusive = LocalDate.of(date.year + 1, 1, 1),
            label = date.year.toString(),
        )

        PeriodGranularity.ALL_TIME -> ALL_TIME
    }

    val ALL_TIME: PeriodKey = PeriodKey(
        granularity = PeriodGranularity.ALL_TIME,
        id = "all",
        start = LocalDate.MIN,
        endExclusive = LocalDate.MAX,
        label = "All time",
    )

    /** The grouping a standing charge's period corresponds to. */
    fun granularityOf(period: CostPeriod): PeriodGranularity = when (period) {
        CostPeriod.DAY -> PeriodGranularity.DAY
        CostPeriod.WEEK -> PeriodGranularity.WEEK
        CostPeriod.MONTH -> PeriodGranularity.MONTH
        CostPeriod.YEAR -> PeriodGranularity.YEAR
    }
}
