package com.driverledger.core.calc

import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.sumOfMoney
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** A trip and everything worked out about it. */
data class CalculatedTrip(
    val trip: Trip,
    val economics: TripEconomics,
) {
    val costingMoment: Instant
        get() = trip.completedAt ?: trip.startedAt ?: trip.acceptedAt ?: trip.offeredAt
}

/**
 * Rolls calculated trips up into totals.
 *
 * Every total is a plain sum of exact values; nothing is averaged and then
 * re-averaged, which is how rounding drift creeps into reports. Ratios are
 * worked out once, at the end, from the exact totals.
 */
object Aggregator {

    /** Totals for one shift, using the shift's own clocked time. */
    fun forShift(
        shift: Shift,
        trips: List<CalculatedTrip>,
        upTo: Instant? = null,
    ): Summary {
        val mine = trips.filter { it.trip.shiftId == shift.id }
        val clocked = shift.duration
            ?: upTo?.let { end ->
                Duration.between(shift.startedAt, end).takeIf { !it.isNegative }
            }
        return build(
            label = shift.label ?: "Shift",
            key = null,
            trips = mine,
            clockedTime = clocked,
        )
    }

    /**
     * Totals grouped by day, week, month or year, in [zone], newest first.
     *
     * Clocked time for a period is the total length of the shifts that started
     * in it. A period with no shifts recorded falls back to on-trip time, and
     * says so through [Summary.hourlyBasis].
     */
    fun byPeriod(
        trips: List<CalculatedTrip>,
        granularity: PeriodGranularity,
        zone: ZoneId,
        shifts: List<Shift> = emptyList(),
    ): List<Summary> {
        if (granularity == PeriodGranularity.ALL_TIME) {
            return listOf(overall(trips, shifts))
        }
        val grouped = trips.groupBy { calculated ->
            Periods.keyFor(Periods.dateOf(calculated.costingMoment, zone), granularity)
        }
        val shiftTimeByPeriod = shifts
            .asSequence()
            .filter { !it.isDeleted }
            .mapNotNull { shift -> shift.duration?.let { Periods.keyFor(Periods.dateOf(shift.startedAt, zone), granularity) to it } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, durations) -> durations.fold(Duration.ZERO) { acc, d -> acc.plus(d) } }

        return grouped
            .map { (key, inPeriod) ->
                build(
                    label = key.label,
                    key = key,
                    trips = inPeriod,
                    clockedTime = shiftTimeByPeriod[key],
                )
            }
            .sortedByDescending { it.key?.start }
    }

    /** One total covering everything given. */
    fun overall(
        trips: List<CalculatedTrip>,
        shifts: List<Shift> = emptyList(),
    ): Summary {
        val clocked = shifts
            .asSequence()
            .filter { !it.isDeleted }
            .mapNotNull { it.duration }
            .fold(Duration.ZERO) { acc, d -> acc.plus(d) }
        return build(
            label = Periods.ALL_TIME.label,
            key = Periods.ALL_TIME,
            trips = trips,
            clockedTime = clocked.takeIf { !it.isZero },
        )
    }

    /** Totals for each service, so a driver can see which platform pays. */
    fun byService(trips: List<CalculatedTrip>): Map<String, Summary> =
        trips.groupBy { it.trip.serviceId }
            .mapValues { (serviceId, inService) ->
                build(label = serviceId, key = null, trips = inService, clockedTime = null)
            }

    private fun build(
        label: String,
        key: PeriodKey?,
        trips: List<CalculatedTrip>,
        clockedTime: Duration?,
    ): Summary {
        val economics = trips.map { it.economics }
        val earning = trips.filter { it.trip.status.countsInEarnings }

        return Summary(
            label = label,
            key = key,
            decidedOffers = trips.count {
                it.trip.status == TripStatus.DECLINED || it.trip.status.wasAccepted
            },
            acceptedCount = trips.count { it.trip.status.wasAccepted },
            declinedCount = trips.count { it.trip.status == TripStatus.DECLINED },
            completedCount = trips.count { it.trip.status == TripStatus.COMPLETED },
            cancelledCount = trips.count { it.trip.status == TripStatus.CANCELLED },
            pendingOffers = trips.count { it.trip.status == TripStatus.OFFERED },

            offeredPay = economics.map { it.offeredPay }.sumOfMoney(),
            basePay = economics.map { it.basePay }.sumOfMoney(),
            tips = economics.map { it.tips }.sumOfMoney(),
            incentives = economics.map { it.incentives }.sumOfMoney(),
            grossEarnings = economics.map { it.grossEarnings }.sumOfMoney(),
            fuelCost = economics.map { it.fuelCost }.sumOfMoney(),
            directCosts = economics.map { it.directCosts }.sumOfMoney(),
            standingCharges = economics.map { it.standingCharges }.sumOfMoney(),

            actualMiles = Miles.sum(earning.mapNotNull { it.trip.actualMiles }),
            offerStatedMiles = Miles.sum(earning.mapNotNull { it.trip.offeredMiles }),
            onTripTime = earning.mapNotNull { it.economics.duration }
                .fold(Duration.ZERO) { acc, d -> acc.plus(d) },
            clockedTime = clockedTime,

            warnings = economics.flatMap { it.warnings }.toSet(),
        )
    }

    /** Convenience: the money a set of trips brought in, ignoring costs. */
    fun grossOf(trips: List<CalculatedTrip>): Money =
        trips.map { it.economics.grossEarnings }.sumOfMoney()
}
