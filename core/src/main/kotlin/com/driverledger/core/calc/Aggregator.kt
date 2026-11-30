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
        shiftEconomics: ShiftEconomics? = null,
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
            shiftEconomics = listOfNotNull(shiftEconomics),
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
        shifts: List<CalculatedShift> = emptyList(),
    ): List<Summary> {
        if (granularity == PeriodGranularity.ALL_TIME) {
            return listOf(overall(trips, shifts))
        }
        val grouped = trips.groupBy { calculated ->
            Periods.keyFor(Periods.dateOf(calculated.costingMoment, zone), granularity)
        }
        // Shifts are bucketed by the day they STARTED, so a shift that runs
        // past midnight stays whole rather than being split across two days.
        val liveShifts = shifts.filter { !it.shift.isDeleted }
        val shiftsByPeriod = liveShifts.groupBy { calculated ->
            Periods.keyFor(Periods.dateOf(calculated.shift.startedAt, zone), granularity)
        }
        val shiftTimeByPeriod = shiftsByPeriod.mapValues { (_, inPeriod) ->
            inPeriod.mapNotNull { it.shift.duration }
                .fold(Duration.ZERO) { acc, d -> acc.plus(d) }
                .takeIf { !it.isZero }
        }

        // A period can have shifts but no trips, or trips but no shifts, and
        // both still have figures worth showing.
        val keys = grouped.keys + shiftsByPeriod.keys
        return keys
            .map { key ->
                build(
                    label = key.label,
                    key = key,
                    trips = grouped[key].orEmpty(),
                    clockedTime = shiftTimeByPeriod[key],
                    shiftEconomics = shiftsByPeriod[key].orEmpty().map { it.economics },
                )
            }
            .sortedByDescending { it.key?.start }
    }

    /** One total covering everything given. */
    fun overall(
        trips: List<CalculatedTrip>,
        shifts: List<CalculatedShift> = emptyList(),
    ): Summary {
        val live = shifts.filter { !it.shift.isDeleted }
        val clocked = live
            .asSequence()
            .mapNotNull { it.shift.duration }
            .fold(Duration.ZERO) { acc, d -> acc.plus(d) }
        return build(
            label = Periods.ALL_TIME.label,
            key = Periods.ALL_TIME,
            trips = trips,
            clockedTime = clocked.takeIf { !it.isZero },
            shiftEconomics = live.map { it.economics },
        )
    }

    /** Totals for each service, so a driver can see which platform pays. */
    fun byService(trips: List<CalculatedTrip>): Map<String, Summary> =
        trips.groupBy { it.trip.serviceId }
            .mapValues { (serviceId, inService) ->
                // No shift figures here: a drive home belongs to a night, not
                // to one of the platforms worked that night.
                build(label = serviceId, key = null, trips = inService, clockedTime = null)
            }

    private fun build(
        label: String,
        key: PeriodKey?,
        trips: List<CalculatedTrip>,
        clockedTime: Duration?,
        shiftEconomics: List<ShiftEconomics> = emptyList(),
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
            commuteCosts = shiftEconomics.map { it.commuteCost }.sumOfMoney(),
            offTripCosts = shiftEconomics.map { it.offTripCost }.sumOfMoney(),

            pickupMiles = Miles.sum(earning.mapNotNull { it.trip.pickupMiles }),
            actualMiles = Miles.sum(earning.mapNotNull { it.trip.actualMiles }),
            returnMiles = Miles.sum(earning.mapNotNull { it.trip.returnMiles }),
            commuteMiles = Miles.sum(shiftEconomics.mapNotNull { it.homeMiles }),
            offTripMiles = Miles.sum(shiftEconomics.mapNotNull { it.unassignedMiles }),
            offerStatedMiles = Miles.sum(earning.mapNotNull { it.trip.offeredMiles }),
            onTripTime = earning.mapNotNull { it.economics.duration }
                .fold(Duration.ZERO) { acc, d -> acc.plus(d) },
            clockedTime = clockedTime,

            warnings = (economics.flatMap { it.warnings } +
                shiftEconomics.flatMap { it.warnings }).toSet(),
        )
    }

    /** Convenience: the money a set of trips brought in, ignoring costs. */
    fun grossOf(trips: List<CalculatedTrip>): Money =
        trips.map { it.economics.grossEarnings }.sumOfMoney()
}
