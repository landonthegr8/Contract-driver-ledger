package com.driverledger.core.calc

import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Turns records into money.
 *
 * The calculator is a pure function of its inputs: the same trips, rules, fuel
 * models and time zone always produce byte-identical results, in the same
 * order. Nothing here reads a clock, a locale or a random number, which is
 * what makes the figures in an export reproducible and the tests meaningful.
 *
 * It works on a whole set of trips at once rather than one at a time, because
 * a standing charge has to be shared out across the trips in its period and
 * that cannot be decided by looking at one trip alone.
 */
class ProfitCalculator(
    private val rules: List<CostRule>,
    private val fuelModels: Map<String, FuelModel>,
    private val zone: ZoneId,
    /** Used for trips saved without one, usually the driver's only car. */
    private val defaultVehicleId: String? = null,
) {

    /**
     * Works out every figure for [trips].
     *
     * Deleted trips are left out, and so are their standing-charge shares, so
     * that deleting a trip gives the remaining trips their share back instead
     * of losing it. Pass `includeDeleted = true` to see what a deleted trip
     * would have been worth — which is what the undo preview does.
     *
     * Results come back in a stable order: by costing time, then by id.
     */
    fun compute(trips: List<Trip>, includeDeleted: Boolean = false): List<TripEconomics> {
        val considered = trips
            .filter { includeDeleted || !it.isDeleted }
            .sortedWith(compareBy({ costingMoment(it) }, { it.id }))

        if (considered.isEmpty()) return emptyList()

        // Pass one: everything local to a trip.
        val direct = considered.map { trip -> computeDirect(trip) }

        // Pass two: share out standing charges across each rule's periods.
        val standing = allocateStandingCharges(considered)

        return direct.map { partial ->
            val lines = standing[partial.tripId].orEmpty()
            partial.economics.copy(standingChargeLines = lines)
        }
    }

    /** Works out one trip on its own. Standing charges are not included. */
    fun computeOne(trip: Trip): TripEconomics = computeDirect(trip).economics

    /**
     * Works out what each shift cost beyond its trips: the drive home, when
     * the driver chose to count it.
     *
     * A shift with no mileage home comes back as [ShiftEconomics.none], so the
     * list always lines up with the shifts passed in.
     */
    fun computeShifts(shifts: List<Shift>): List<ShiftEconomics> =
        shifts.map { shift -> computeShift(shift) }

    private fun computeShift(shift: Shift): ShiftEconomics {
        val home = shift.homeMiles?.takeIf { it.isPositive }
        val offTrip = shift.unassignedMiles?.takeIf { it.isPositive }
        if (home == null && offTrip == null) return ShiftEconomics.none(shift.id)

        val warnings = linkedSetOf<CalculationWarning>()
        val vehicleId = shift.vehicleId ?: defaultVehicleId
        // Counted at the moment the shift ended, which is when the drive home
        // happened. A shift still running is costed at its start.
        val moment = shift.endedAt ?: shift.startedAt
        val date = Periods.dateOf(moment, zone)

        val fuelRate = if (vehicleId == null) {
            warnings.add(CalculationWarning.NO_VEHICLE)
            FuelRate.UNAVAILABLE
        } else {
            fuelModels[vehicleId]?.rateAt(moment) ?: FuelRate.UNAVAILABLE
        }
        if (fuelRate.source == FuelCostSource.UNAVAILABLE && vehicleId != null) {
            warnings.add(CalculationWarning.FUEL_COST_UNAVAILABLE)
        }

        // The same arithmetic for both kinds of mile, run twice rather than on
        // the total, so each stays a separate line. Only per-mile rules apply:
        // no trip was being done, so a per-trip cost makes no sense; the
        // shift's own duration already counts the time, so neither does a
        // per-hour one; and a standing charge is already shared across trips.
        fun linesFor(miles: Miles?): List<CostLine> {
            if (miles == null) return emptyList()
            val lines = mutableListOf<CostLine>()
            if (fuelRate.source != FuelCostSource.UNAVAILABLE) {
                lines.add(
                    CostLine(
                        label = TripEconomics.FUEL_LABEL,
                        amount = fuelRate.costPerMile.costOf(miles),
                        basis = CostBasis.PER_MILE,
                        ruleId = null,
                    )
                )
            }
            for (rule in rules.filter { it.appliesOn(date, vehicleId) }) {
                if (rule.basis != CostBasis.PER_MILE) continue
                val rate = rule.perMile ?: continue
                if (rate.isZero) continue
                lines.add(CostLine(rule.label, rate.costOf(miles), rule.basis, rule.id))
            }
            return lines.toList()
        }

        return ShiftEconomics(
            shiftId = shift.id,
            homeMiles = home,
            unassignedMiles = offTrip,
            fuelRate = fuelRate,
            homeCostLines = linesFor(home),
            unassignedCostLines = linesFor(offTrip),
            warnings = warnings,
        )
    }

    // ---- pass one -----------------------------------------------------------

    private class Partial(val tripId: String, val economics: TripEconomics)

    private fun computeDirect(trip: Trip): Partial {
        val warnings = linkedSetOf<CalculationWarning>()

        val vehicleId = trip.vehicleId ?: defaultVehicleId
        val moment = costingMoment(trip)
        val date = Periods.dateOf(moment, zone)

        val mileageSource = when {
            trip.actualMiles != null -> MileageSource.ACTUAL
            trip.offeredMiles != null -> MileageSource.OFFER_STATED
            else -> MileageSource.NONE
        }
        // Costs are worked out from every mile the trip put on the car,
        // including the unpaid drive back.
        val miles = trip.billableMiles
        val duration = trip.activeDuration
        val earns = trip.status.countsInEarnings

        // Only a trip whose figures actually matter is warned about. A
        // declined offer has no mileage and no pay by definition, and
        // telling the driver so on every one of them would bury the
        // warnings that do need acting on.
        if (earns) {
            when (mileageSource) {
                MileageSource.OFFER_STATED -> warnings.add(CalculationWarning.USING_OFFER_MILEAGE)
                MileageSource.NONE -> warnings.add(CalculationWarning.MILEAGE_MISSING)
                MileageSource.ACTUAL -> Unit
            }
        }

        if (earns && trip.basePay == null && trip.tips == null && trip.incentives == null) {
            warnings.add(CalculationWarning.EARNINGS_MISSING)
        }
        if (vehicleId == null && earns) {
            warnings.add(CalculationWarning.NO_VEHICLE)
        }

        val lines = mutableListOf<CostLine>()

        // --- fuel ---
        val fuelRate = if (!earns || vehicleId == null) {
            FuelRate.UNAVAILABLE
        } else {
            fuelModels[vehicleId]?.rateAt(moment) ?: FuelRate.UNAVAILABLE
        }
        if (earns) {
            if (fuelRate.source == FuelCostSource.UNAVAILABLE && vehicleId != null) {
                warnings.add(CalculationWarning.FUEL_COST_UNAVAILABLE)
            }
            if (miles != null && fuelRate.source != FuelCostSource.UNAVAILABLE) {
                lines.add(
                    CostLine(
                        label = TripEconomics.FUEL_LABEL,
                        amount = fuelRate.costPerMile.costOf(miles),
                        basis = CostBasis.PER_MILE,
                        ruleId = null,
                    )
                )
            }
        }

        // --- configured per-mile, per-hour and per-trip rules ---
        if (earns) {
            val inForce = rules.filter { it.appliesOn(date, vehicleId) }

            for (rule in inForce) {
                when (rule.basis) {
                    CostBasis.PER_MILE -> {
                        val rate = rule.perMile ?: continue
                        if (miles == null || rate.isZero) continue
                        lines.add(
                            CostLine(rule.label, rate.costOf(miles), rule.basis, rule.id)
                        )
                    }

                    CostBasis.PER_HOUR -> {
                        val rate = rule.perHour ?: continue
                        if (rate.isZero) continue
                        if (duration == null) {
                            warnings.add(CalculationWarning.DURATION_MISSING)
                            continue
                        }
                        lines.add(
                            CostLine(rule.label, rate.costOf(duration), rule.basis, rule.id)
                        )
                    }

                    CostBasis.PER_TRIP -> {
                        val amount = rule.perTrip ?: continue
                        if (amount.isZero) continue
                        lines.add(CostLine(rule.label, amount, rule.basis, rule.id))
                    }

                    CostBasis.FIXED_PER_PERIOD -> Unit // handled in pass two
                }
            }
        }

        val economics = TripEconomics(
            tripId = trip.id,
            serviceId = trip.serviceId,
            status = trip.status,
            offeredPay = trip.offeredPay,
            basePay = trip.basePay ?: Money.ZERO,
            tips = trip.tips ?: Money.ZERO,
            incentives = trip.incentives ?: Money.ZERO,
            grossEarnings = trip.grossEarnings,
            pickupMiles = trip.pickupMiles,
            earningMiles = trip.earningMiles,
            returnMiles = trip.returnMiles,
            unpaidMiles = trip.unpaidMiles,
            billableMiles = miles,
            mileageSource = mileageSource,
            offeredMiles = trip.offeredMiles,
            mileageVariance = trip.mileageVariance,
            duration = duration,
            fuelRate = fuelRate,
            costLines = lines.toList(),
            standingChargeLines = emptyList(),
            warnings = warnings,
        )
        return Partial(trip.id, economics)
    }

    // ---- pass two -----------------------------------------------------------

    /**
     * Shares each standing charge across the trips in each of its periods.
     *
     * The whole period's amount is shared out, not a part of it, even when the
     * period is not over. Insurance for November costs what it costs whether
     * or not the month has finished, so a trip's share settles downwards as
     * more trips are recorded. That is why the per-trip screen leads with the
     * figure that excludes standing charges.
     *
     * The split uses [Money.allocate], so the shares always add up to exactly
     * the charge: no cent is created or lost however many trips there are.
     */
    private fun allocateStandingCharges(trips: List<Trip>): Map<String, List<CostLine>> {
        val standingRules = rules.filter {
            it.active && it.basis == CostBasis.FIXED_PER_PERIOD
        }
        if (standingRules.isEmpty()) return emptyMap()

        val result = mutableMapOf<String, MutableList<CostLine>>()

        for (rule in standingRules) {
            val amount = rule.fixedAmount ?: continue
            val period = rule.period ?: continue
            if (amount.isZero) continue
            val granularity = Periods.granularityOf(period)

            val eligible = trips.filter { trip ->
                trip.status.countsInEarnings &&
                    rule.appliesOn(dateOf(trip), trip.vehicleId ?: defaultVehicleId)
            }
            if (eligible.isEmpty()) continue

            val byPeriod: Map<PeriodKey, List<Trip>> = eligible.groupBy { trip ->
                Periods.keyFor(dateOf(trip), granularity)
            }

            for ((_, inPeriod) in byPeriod) {
                val ordered = inPeriod.sortedWith(compareBy({ costingMoment(it) }, { it.id }))
                val weights = ordered.map { trip -> weightFor(trip, rule.allocation) }
                val shares = amount.allocate(weights)

                ordered.forEachIndexed { index, trip ->
                    val share = shares[index]
                    if (share.isZero) return@forEachIndexed
                    result.getOrPut(trip.id) { mutableListOf() }.add(
                        CostLine(
                            label = rule.label,
                            amount = share,
                            basis = CostBasis.FIXED_PER_PERIOD,
                            ruleId = rule.id,
                        )
                    )
                }
            }
        }
        return result
    }

    private fun weightFor(trip: Trip, allocation: FixedCostAllocation): Long =
        when (allocation) {
            FixedCostAllocation.BY_MILES -> (trip.billableMiles ?: Miles.ZERO).milliMiles.coerceAtLeast(0L)
            FixedCostAllocation.BY_TIME -> trip.activeDuration?.seconds?.coerceAtLeast(0L) ?: 0L
            FixedCostAllocation.BY_TRIP_COUNT -> 1L
        }

    private fun dateOf(trip: Trip): LocalDate = Periods.dateOf(costingMoment(trip), zone)

    /**
     * The moment a trip is counted at: when it finished if known, otherwise the
     * latest moment it is known to have existed. Using one rule everywhere is
     * what keeps a trip in the same day, week and shift in every screen and in
     * the export.
     */
    private fun costingMoment(trip: Trip): Instant =
        trip.completedAt ?: trip.startedAt ?: trip.acceptedAt ?: trip.offeredAt
}
