package com.driverledger.core.export

import com.driverledger.core.calc.CalculatedTrip
import com.driverledger.core.calc.FuelCostSource
import com.driverledger.core.calc.Ledger
import com.driverledger.core.calc.PeriodGranularity
import com.driverledger.core.calc.Summary
import com.driverledger.core.calc.displayMpg
import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostRule
import com.driverledger.core.money.Money
import com.driverledger.core.track.DriveLeg
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Turns a calculated [Ledger] into a workbook.
 *
 * Every figure here comes from the ledger. Nothing is recalculated for the
 * export, so a number in the spreadsheet cannot drift from the number on the
 * dashboard — they are the same value, formatted twice.
 *
 * Both the recorded values and the derived ones are exported, side by side.
 * That is deliberate: a driver who later disagrees with the app's arithmetic,
 * or an accountant who wants to redo it, has every input in the file.
 */
object LedgerWorkbook {

    /** Column widths that make the sheets readable without dragging anything. */
    private const val NARROW = 11
    private const val NORMAL = 14
    private const val WIDE = 22
    private const val VERY_WIDE = 40

    /**
     * @param measuredLegs which of each trip's drives the phone measured
     *   rather than the driver typing, keyed by trip id. Empty by default,
     *   because this is the one thing in the workbook that cannot be worked
     *   out from the ledger: it comes from the storage layer, which is the only
     *   place that remembers where a figure came from.
     */
    fun build(
        ledger: Ledger,
        generatedAt: Instant = Instant.now(),
        measuredLegs: Map<String, Set<DriveLeg>> = emptyMap(),
    ): Workbook {
        val zone = ledger.zone
        return Workbook(
            sheets = listOfNotNull(
                tripsSheet(ledger, zone, measuredLegs),
                fuelSheet(ledger, zone),
                shiftsSheet(ledger),
                summarySheet("Daily", ledger.byPeriod(PeriodGranularity.DAY)),
                summarySheet("Weekly", ledger.byPeriod(PeriodGranularity.WEEK)),
                summarySheet("Monthly", ledger.byPeriod(PeriodGranularity.MONTH)),
                serviceSheet(ledger),
                costRulesSheet(ledger),
                vehiclesSheet(ledger),
                methodSheet(ledger, generatedAt, zone),
            )
        )
    }

    // ---- trips --------------------------------------------------------------

    private val TRIP_COLUMNS = listOf(
        Column("Trip id", WIDE),
        Column("Service", NORMAL),
        Column("Status", NARROW),
        Column("How it ended", WIDE),
        Column("Offered at", WIDE),
        Column("Offered at (UTC, ISO 8601)", WIDE),
        Column("Accepted at", WIDE),
        Column("Started at", WIDE),
        Column("Completed at", WIDE),
        Column("Walked into store at", WIDE),
        Column("Minutes in store", NORMAL),
        Column("Items", NARROW),
        Column("Seconds per item", NORMAL),
        Column("Pay per item", NORMAL),
        Column("Offered pay", NORMAL),
        Column("Base pay", NORMAL),
        Column("Tips", NARROW),
        Column("Incentives", NORMAL),
        Column("Gross earnings", NORMAL),
        Column("Pay vs offer", NORMAL),
        Column("Offer-stated miles", NORMAL),
        Column("Offer-stated minutes", NORMAL),
        Column("Minutes over the offer's claim", NORMAL),
        Column("Hourly the offer implied", NORMAL),
        Column("Hourly it really paid", NORMAL),
        Column("Miles to pickup (unpaid)", NORMAL),
        Column("Paid-leg miles", NORMAL),
        Column("Return miles (unpaid)", NORMAL),
        Column("Miles over offer", NORMAL),
        Column("All miles driven", NORMAL),
        Column("Unpaid share of miles", NORMAL),
        Column("Mileage source", NORMAL),
        Column("Mileage measured by phone", WIDE),
        Column("Minutes on trip", NORMAL),
        Column("Vehicle", NORMAL),
        Column("Fuel cost", NORMAL),
        Column("Fuel $/mile", NORMAL),
        Column("Fuel basis", WIDE),
        Column("Measured mpg used", NORMAL),
        Column("Other direct costs", NORMAL),
        Column("Direct costs total", NORMAL),
        Column("Standing charge share", NORMAL),
        Column("Total overhead", NORMAL),
        Column("Net before standing", NORMAL),
        Column("Net profit", NORMAL),
        Column("Net margin", NARROW),
        Column("Net $/mile", NORMAL),
        Column("Net $/hour", NORMAL),
        Column("Shift id", WIDE),
        Column("Notes", VERY_WIDE),
        Column("Warnings", VERY_WIDE),
    )

    private fun tripsSheet(
        ledger: Ledger,
        zone: ZoneId,
        measuredLegs: Map<String, Set<DriveLeg>>,
    ): Sheet {
        val rows = ledger.trips.map { calculated ->
            tripRow(ledger, calculated, zone, measuredLegs[calculated.trip.id].orEmpty())
        }
        return Sheet(name = "Trips", columns = TRIP_COLUMNS, rows = rows)
    }

    private fun tripRow(
        ledger: Ledger,
        calculated: CalculatedTrip,
        zone: ZoneId,
        measured: Set<DriveLeg>,
    ): List<Cell> {
        val trip = calculated.trip
        val economics = calculated.economics
        val otherDirect = economics.costLines
            .filter { it.ruleId != null }
            .fold(Money.ZERO) { acc, line -> acc + line.amount }

        return listOf(
            Cell.text(trip.id),
            Cell.text(ledger.serviceName(trip.serviceId)),
            Cell.text(trip.status.name),
            // Blank unless the driver called the job off part way
            // through, which is a different thing from a cancellation
            // that came from the other end.
            Cell.text(trip.endReason?.label),
            Cell.dateTime(local(trip.offeredAt, zone)),
            Cell.text(trip.offeredAt.toString()),
            Cell.dateTime(local(trip.acceptedAt, zone)),
            Cell.dateTime(local(trip.startedAt, zone)),
            Cell.dateTime(local(trip.completedAt, zone)),
            // Shopping. Blank throughout on an ordinary delivery, which is
            // what "there was no shopping" has to look like -- a zero here
            // would read as "went in and came straight out".
            Cell.dateTime(local(trip.shoppingStartedAt, zone)),
            Cell.integer(trip.shoppingDuration?.toMinutes()?.toInt()),
            Cell.integer(trip.itemCount),
            Cell.decimal(
                trip.secondsPerItem?.let { BigDecimal.valueOf(it).setScale(1, RoundingMode.HALF_UP) },
                CellStyle.DECIMAL_3,
            ),
            Cell.money(trip.payPerItem),
            Cell.money(trip.offeredPay),
            Cell.money(trip.basePay),
            Cell.money(trip.tips),
            Cell.money(trip.incentives),
            Cell.money(economics.grossEarnings),
            Cell.money(economics.payVersusOffer),
            Cell.miles(trip.offeredMiles),
            // What the platform claimed about time, and what came of it. The
            // app has always checked the distance claim; this is the other
            // half, and on a batched route it is the half that hurts.
            Cell.integer(trip.offeredDuration?.toMinutes()?.toInt()),
            Cell.integer(trip.durationVariance?.toMinutes()?.toInt()),
            Cell.decimal(trip.impliedHourly?.toBigDecimal(2), CellStyle.MONEY),
            Cell.decimal(trip.actualHourly?.toBigDecimal(2), CellStyle.MONEY),
            Cell.miles(trip.pickupMiles),
            Cell.miles(trip.actualMiles),
            Cell.miles(trip.returnMiles),
            Cell.miles(economics.mileageVariance),
            Cell.miles(economics.billableMiles),
            Cell.percent(economics.unpaidMileageShare),
            Cell.text(economics.mileageSource.name),
            // Which of these mileage figures a machine measured. Blank means
            // the driver typed all of them, which is not a complaint: a typed
            // figure read off a dashboard is often the better one.
            Cell.text(
                DriveLeg.entries
                    .filter { it in measured }
                    .joinToString("; ") { it.exportLabel }
                    .ifEmpty { null }
            ),
            Cell.integer(economics.duration?.toMinutes()?.toInt()),
            Cell.text(ledger.vehicleLabel(trip.vehicleId)),
            Cell.money(economics.fuelCost),
            if (economics.fuelRate.source == FuelCostSource.UNAVAILABLE) {
                Cell.Blank
            } else {
                Cell.decimal(economics.fuelRate.costPerMile.toBigDecimal(4), CellStyle.RATE_PER_MILE)
            },
            Cell.text(fuelBasisLabel(economics.fuelRate.source)),
            Cell.decimal(economics.fuelRate.efficiency?.displayMpg(2), CellStyle.DECIMAL_3),
            Cell.money(otherDirect),
            Cell.money(economics.directCosts),
            Cell.money(economics.standingCharges),
            Cell.money(economics.totalOverhead),
            Cell.money(economics.netProfitBeforeStandingCharges),
            Cell.money(economics.netProfit),
            Cell.percent(economics.netMargin),
            Cell.decimal(economics.netPerMile?.toBigDecimal(4), CellStyle.RATE_PER_MILE),
            Cell.decimal(economics.netPerHour?.toBigDecimal(2), CellStyle.MONEY),
            Cell.text(trip.shiftId),
            Cell.text(trip.notes),
            Cell.text(economics.warnings.joinToString(" ") { it.message }.ifEmpty { null }),
        )
    }

    private fun fuelBasisLabel(source: FuelCostSource): String = when (source) {
        FuelCostSource.MEASURED_INTERVAL -> "Measured between two fill-ups"
        FuelCostSource.ROLLING_AVERAGE -> "Vehicle rolling average"
        FuelCostSource.STATED_EFFICIENCY -> "Efficiency you entered"
        FuelCostSource.UNAVAILABLE -> "Not enough information"
    }

    // ---- fuel ---------------------------------------------------------------

    private val FUEL_COLUMNS = listOf(
        Column("Purchase id", WIDE),
        Column("Vehicle", NORMAL),
        Column("Purchased at", WIDE),
        Column("Purchased at (UTC, ISO 8601)", WIDE),
        Column("Price per unit", NORMAL),
        Column("Quantity", NARROW),
        Column("Receipt total entered", NORMAL),
        Column("Total used", NORMAL),
        Column("Odometer", NORMAL),
        Column("Filled tank", NARROW),
        Column("Payment label", WIDE),
        Column("Miles since last fill", NORMAL),
        Column("Measured mpg", NORMAL),
        Column("Fuel $/mile", NORMAL),
        Column("Why no mileage", VERY_WIDE),
        Column("Notes", VERY_WIDE),
    )

    private fun fuelSheet(ledger: Ledger, zone: ZoneId): Sheet {
        val intervalsByEnd = ledger.fuelModels.values
            .flatMap { it.intervals }
            .associateBy { it.toPurchaseId }

        // Why a receipt produced no economy figure. The app has always worked
        // this out and never shown it to anybody, which left a driver with
        // three fill-ups and no mpg no way at all to find out why.
        val skippedById = ledger.fuelModels.values
            .flatMap { it.skipped }
            .associate { it.purchaseId to it.message }

        val rows = ledger.fuelPurchases
            .sortedByDescending { it.purchasedAt }
            .map { purchase ->
                val interval = intervalsByEnd[purchase.id]
                listOf(
                    Cell.text(purchase.id),
                    Cell.text(ledger.vehicleLabel(purchase.vehicleId)),
                    Cell.dateTime(local(purchase.purchasedAt, zone)),
                    Cell.text(purchase.purchasedAt.toString()),
                    Cell.decimal(purchase.pricePerUnit.toBigDecimal(3), CellStyle.RATE_PER_GALLON),
                    Cell.gallons(purchase.volume),
                    Cell.money(purchase.recordedTotal),
                    Cell.money(purchase.total),
                    Cell.miles(purchase.odometer),
                    Cell.Flag(purchase.filledTank),
                    Cell.text(purchase.cleanPaymentLabel),
                    Cell.miles(interval?.distance),
                    Cell.decimal(interval?.efficiency?.displayMpg(2), CellStyle.DECIMAL_3),
                    Cell.decimal(interval?.costPerMile?.toBigDecimal(4), CellStyle.RATE_PER_MILE),
                    Cell.text(skippedById[purchase.id]),
                    Cell.text(purchase.notes),
                )
            }
        return Sheet(name = "Fuel", columns = FUEL_COLUMNS, rows = rows)
    }

    // ---- shifts and summaries ----------------------------------------------

    private val SUMMARY_COLUMNS = listOf(
        Column("Period", WIDE),
        Column("Accepted", NARROW),
        Column("Declined", NARROW),
        Column("Completed", NARROW),
        Column("Cancelled", NARROW),
        Column("Acceptance rate", NORMAL),
        Column("Offered pay", NORMAL),
        Column("Base pay", NORMAL),
        Column("Tips", NARROW),
        Column("Incentives", NORMAL),
        Column("Gross earnings", NORMAL),
        Column("Fuel cost", NORMAL),
        Column("Direct costs", NORMAL),
        Column("Standing charges", NORMAL),
        Column("Cost of driving home", NORMAL),
        Column("Cost of off-trip driving", NORMAL),
        Column("Total overhead", NORMAL),
        Column("Net profit", NORMAL),
        Column("Net margin", NARROW),
        Column("Miles to pickups (unpaid)", NORMAL),
        Column("Paid-leg miles", NORMAL),
        Column("Return miles (unpaid)", NORMAL),
        Column("Miles home (unpaid)", NORMAL),
        Column("Off-trip miles (unpaid)", NORMAL),
        Column("All miles driven", NORMAL),
        Column("Unpaid share of miles", NORMAL),
        Column("Offer-stated miles", NORMAL),
        Column("Miles over offer", NORMAL),
        Column("Hours counted", NORMAL),
        Column("Hours basis", NORMAL),
        Column("Net $/hour", NORMAL),
        Column("Net $/mile", NORMAL),
        Column("Net per trip", NORMAL),
    )

    private fun summaryRow(summary: Summary, label: String = summary.label): List<Cell> = listOf(
        Cell.text(label),
        Cell.integer(summary.acceptedCount),
        Cell.integer(summary.declinedCount),
        Cell.integer(summary.completedCount),
        Cell.integer(summary.cancelledCount),
        Cell.percent(summary.acceptanceRate),
        Cell.money(summary.offeredPay),
        Cell.money(summary.basePay),
        Cell.money(summary.tips),
        Cell.money(summary.incentives),
        Cell.money(summary.grossEarnings),
        Cell.money(summary.fuelCost),
        Cell.money(summary.directCosts),
        Cell.money(summary.standingCharges),
        Cell.money(summary.commuteCosts),
        Cell.money(summary.offTripCosts),
        Cell.money(summary.totalOverhead),
        Cell.money(summary.netProfit),
        Cell.percent(summary.netMargin),
        Cell.miles(summary.pickupMiles),
        Cell.miles(summary.actualMiles),
        Cell.miles(summary.returnMiles),
        Cell.miles(summary.commuteMiles),
        Cell.miles(summary.offTripMiles),
        Cell.miles(summary.totalMiles),
        Cell.percent(summary.unpaidMileageShare),
        Cell.miles(summary.offerStatedMiles),
        Cell.miles(summary.mileageVariance),
        Cell.decimal(
            summary.hourlyWindow?.let { window ->
                java.math.BigDecimal.valueOf(window.seconds)
                    .divide(java.math.BigDecimal.valueOf(3_600L), 2, java.math.RoundingMode.HALF_UP)
            },
            CellStyle.DECIMAL_3,
        ),
        Cell.text(summary.hourlyBasis.name),
        Cell.decimal(summary.netPerHour?.toBigDecimal(2), CellStyle.MONEY),
        Cell.decimal(summary.netPerMile?.toBigDecimal(4), CellStyle.RATE_PER_MILE),
        Cell.money(summary.netPerTrip),
    )

    private fun summarySheet(name: String, summaries: List<Summary>): Sheet =
        Sheet(name = name, columns = SUMMARY_COLUMNS, rows = summaries.map { summaryRow(it) })

    private fun shiftsSheet(ledger: Ledger): Sheet {
        val columns = listOf(
            Column("Shift id", WIDE),
            Column("Started", WIDE),
            Column("Ended", WIDE),
            Column("Miles home as recorded", NORMAL),
            Column("Off-trip miles as recorded", NORMAL),
        ) + SUMMARY_COLUMNS
        val zone = ledger.zone
        val rows = ledger.shiftSummaries().map { (shift, summary) ->
            listOf(
                Cell.text(shift.id),
                Cell.dateTime(local(shift.startedAt, zone)),
                Cell.dateTime(local(shift.endedAt, zone)),
                // Blank, not zero: blank means the driver chose not to count it.
                Cell.miles(shift.homeMiles),
                // Blank here means none were recorded, which is different from
                // a shift on which none were driven.
                Cell.miles(shift.unassignedMiles),
            ) + summaryRow(summary, shift.label ?: "Shift")
        }
        return Sheet(name = "Shifts", columns = columns, rows = rows)
    }

    private fun serviceSheet(ledger: Ledger): Sheet {
        val rows = ledger.byService()
            .entries
            .sortedByDescending { it.value.netProfit.cents }
            .map { (serviceId, summary) -> summaryRow(summary, ledger.serviceName(serviceId)) }
        return Sheet(name = "By service", columns = SUMMARY_COLUMNS, rows = rows)
    }

    // ---- configuration ------------------------------------------------------

    private fun costRulesSheet(ledger: Ledger): Sheet {
        val columns = listOf(
            Column("Rule id", WIDE),
            Column("Label", WIDE),
            Column("Charged", NORMAL),
            Column("Amount", NORMAL),
            Column("Period", NARROW),
            Column("Shared out by", NORMAL),
            Column("In force from", NORMAL),
            Column("In force to", NORMAL),
            Column("Vehicle", NORMAL),
            Column("Active", NARROW),
        )
        val rows = ledger.costRules.map { rule ->
            listOf(
                Cell.text(rule.id),
                Cell.text(rule.label),
                Cell.text(basisLabel(rule)),
                amountCell(rule),
                Cell.text(rule.period?.name),
                Cell.text(if (rule.basis == CostBasis.FIXED_PER_PERIOD) rule.allocation.name else null),
                Cell.text(rule.effectiveFrom?.toString()),
                Cell.text(rule.effectiveTo?.toString()),
                Cell.text(ledger.vehicleLabel(rule.vehicleId) ?: "All vehicles"),
                Cell.Flag(rule.active),
            )
        }
        return Sheet(name = "Operating costs", columns = columns, rows = rows)
    }

    private fun basisLabel(rule: CostRule): String = when (rule.basis) {
        CostBasis.PER_MILE -> "For every mile"
        CostBasis.PER_HOUR -> "For every hour"
        CostBasis.PER_TRIP -> "For every trip"
        CostBasis.FIXED_PER_PERIOD -> "Standing charge"
    }

    private fun amountCell(rule: CostRule): Cell = when (rule.basis) {
        CostBasis.PER_MILE ->
            Cell.decimal(rule.perMile?.toBigDecimal(4), CellStyle.RATE_PER_MILE)
        CostBasis.PER_HOUR ->
            Cell.decimal(rule.perHour?.toBigDecimal(2), CellStyle.MONEY)
        CostBasis.PER_TRIP -> Cell.money(rule.perTrip)
        CostBasis.FIXED_PER_PERIOD -> Cell.money(rule.fixedAmount)
    }

    private fun vehiclesSheet(ledger: Ledger): Sheet {
        val columns = listOf(
            Column("Vehicle id", WIDE),
            Column("Label", NORMAL),
            Column("Fuel unit", NORMAL),
            Column("Efficiency you entered", NORMAL),
            Column("Measured rolling mpg", NORMAL),
            Column("Tank holds", NORMAL),
            Column("Usable fill-up intervals", NORMAL),
            Column("Fill-ups that did not count", NORMAL),
            Column("Default", NARROW),
            Column("Active", NARROW),
        )
        val rows = ledger.vehicles.map { vehicle ->
            val model = ledger.fuelModels[vehicle.id]
            listOf(
                Cell.text(vehicle.id),
                Cell.text(vehicle.label),
                Cell.text(vehicle.fuelUnit.label),
                Cell.decimal(vehicle.nominalEfficiency?.displayMpg(2), CellStyle.DECIMAL_3),
                Cell.decimal(model?.rollingEfficiency?.displayMpg(2), CellStyle.DECIMAL_3),
                Cell.gallons(vehicle.tankSize),
                Cell.integer(model?.intervals?.size ?: 0),
                Cell.integer(model?.skipped?.size ?: 0),
                Cell.Flag(vehicle.isDefault),
                Cell.Flag(vehicle.active),
            )
        }
        return Sheet(name = "Vehicles", columns = columns, rows = rows)
    }

    // ---- the method ---------------------------------------------------------

    /**
     * A sheet explaining, in the file itself, how every figure was produced.
     *
     * This exists because an export outlives the app that made it. A year
     * later, looking at a spreadsheet on a laptop, the driver should not have
     * to remember what "standing charge share" meant.
     */
    private fun methodSheet(ledger: Ledger, generatedAt: Instant, zone: ZoneId): Sheet {
        val columns = listOf(Column("Item", WIDE), Column("How it was worked out", 90))
        val overall = ledger.overall()
        val notes = listOf(
            "Exported" to local(generatedAt, zone).toString() + " (" + zone.id + ")",
            "Time zone" to "All dates and times are local to " + zone.id +
                ". The ISO 8601 columns are the same moments in UTC, exact to the second.",
            "Money" to "Held as whole cents, never as a decimal fraction. Rounding happens " +
                "only when a rate is multiplied by a quantity, and always half up.",
            "Mileage" to "Held to thousandths of a mile.",
            "Paid-leg miles" to "The driving done to earn the pay: to the pickup and on " +
                "to the customer. When it was not recorded, the mileage the platform stated " +
                "in the offer is used instead and the Mileage source column says OFFER_STATED.",
            "Miles to pickup" to "The unpaid drive to the store: from wherever you were " +
                "to the food. An offer quotes the distance it is about to send you, not the " +
                "distance you must cover to reach the pickup, so these miles are invisible on " +
                "every platform and are costed here like any other.",
            "Miles home" to "The drive home at the end of a shift, counted only where the " +
                "driver chose to record it. Whether commuting home is business mileage is a " +
                "judgement for the driver, and a night that ended with errands rather than a " +
                "direct run home is deliberately left blank rather than guessed at. Where it " +
                "is recorded it is costed at the fuel rate and the per-mile rules; per-trip, " +
                "per-hour and standing charges do not apply, because no trip was being done " +
                "and the clock had stopped.",
            "Cost of driving home" to "Belongs to the shift, not to any one trip, so it is " +
                "never shared across the trips. A period's net profit is therefore the sum of " +
                "its trips' net profits LESS this figure and the one below.",
            "How it ended" to "Blank for a job that ran normally. Otherwise it says " +
                "which way the driver called it off: terminated for nothing, where the " +
                "items usually stay in the car, or terminated with a return, which pays " +
                "the base, takes the tip, and costs an unpaid drive back to the store.",
            "Hourly the offer implied" to "The platform's own two numbers divided by " +
                "each other: the pay it advertised over the time it claimed the job would " +
                "take. No platform shows this figure, and it is the one a driver is really " +
                "being offered.",
            "Hourly it really paid" to "What the job actually paid for every hour it " +
                "actually took, gross, before any cost. Compare it with the figure above: " +
                "the gap is the difference between the offer and the work.",
            "Cost of off-trip driving" to "Miles driven while logged on that no trip " +
                "accounted for: the run out to where the work is, repositioning between jobs, " +
                "and cruising while waiting for an offer. Costed at fuel and per-mile rules " +
                "only, like the drive home, and kept separate from it because whether the " +
                "drive home counts is a judgement the driver makes and this is not.",
            "Return miles" to "The unpaid drive after a delivery — back to a store, back to a " +
                "waiting zone, or home at the end of the night. No platform counts these and " +
                "no offer mentions them, but the fuel and the wear are real, so they are " +
                "costed exactly like the paid miles.",
            "All miles driven" to "Every leg added up: to the pickup, the delivery, away " +
                "again, and home at the end where that was counted. This is the figure every " +
                "fuel cost, every per-mile cost and every per-mile rate in this file is worked " +
                "out from, and the figure that should match an odometer.",
            "Unpaid share of miles" to "The two unpaid legs as a share of all miles driven. " +
                "A high figure means much of the fuel went on miles nobody paid for.",
            "Miles over offer" to "Paid-leg miles less the miles the offer claimed. Return " +
                "miles are deliberately left out of this comparison, because the offer never " +
                "claimed to cover them.",
            "Fuel cost per mile" to "Worked out in this order, and the Fuel basis column says " +
                "which was used: (1) measured between the two fill-ups that bracket the trip, " +
                "as the distance between their odometer readings divided by the fuel bought at " +
                "the end of it; (2) the vehicle's rolling average, being total measured miles " +
                "over total measured fuel, priced at the latest pump price at or before the " +
                "trip; (3) the efficiency you entered for the vehicle, at that same price; " +
                "(4) nothing at all, in which case fuel cost is left out and the trip carries a " +
                "warning. A fill-up is only used for measurement when both it and the one " +
                "before it filled the tank right up.",
            "Rolling average mpg" to "Total miles divided by total gallons, not the average of " +
                "the per-tank figures. Averaging mpg figures over-weights short tanks.",
            "Direct costs" to "Fuel, plus every per-mile, per-hour and per-trip operating cost " +
                "in force on the day of the trip for that vehicle.",
            "Standing charge share" to "A standing charge such as insurance is shared across " +
                "the trips in its own period, by miles, by time or by trip count as configured. " +
                "The whole period's amount is shared out even when the period has not finished, " +
                "so a share settles downwards as more trips are recorded. The shares always add " +
                "up to exactly the charge.",
            "Net before standing" to "Gross earnings less direct costs. This figure depends only " +
                "on the trip itself and never changes.",
            "Net profit" to "Gross earnings less direct costs and less the standing charge share.",
            "Which trips count" to "COMPLETED and CANCELLED trips contribute earnings, mileage " +
                "and costs; a cancelled order is often part-paid and its miles were really " +
                "driven. OFFERED and DECLINED records contribute nothing but are counted in the " +
                "acceptance rate. ACCEPTED trips are still in progress.",
            "Acceptance rate" to "Accepted offers divided by offers you decided on. Offers " +
                "recorded but not yet acted on are left out of both sides.",
            "Hours counted" to "Recorded shift time when shifts exist, which includes waiting " +
                "time; otherwise the time spent on trips. The Hours basis column says which.",
            "Deleted records" to "Left out of every figure here. Deleting a record gives its " +
                "share of any standing charge back to the remaining trips.",
            "Totals in this file" to "Across everything exported: gross " +
                overall.grossEarnings.toPlainString() + ", overhead " +
                overall.totalOverhead.toPlainString() + ", net " +
                overall.netProfit.toPlainString() + ", over " +
                overall.actualMiles.toPlainString() + " recorded miles.",
            "Integrations" to "None. Contract Driver Ledger has no network access and never contacts a " +
                "delivery platform. Every figure here comes from what was entered on the phone " +
                "or imported from a file you chose.",
        )
        return Sheet(
            name = "How numbers were worked out",
            columns = columns,
            rows = notes.map { (item, detail) -> listOf(Cell.text(item), Cell.text(detail)) },
            autoFilter = false,
        )
    }

    private fun local(moment: Instant?, zone: ZoneId): LocalDateTime? =
        moment?.atZone(zone)?.toLocalDateTime()
}
