package com.driverledger.data

import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerMile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.util.UUID

/**
 * What a brand-new install starts with.
 *
 * The point is that the app is useful in the first thirty seconds, before the
 * driver has configured anything. It arrives knowing the names of the usual
 * platforms and carrying starting figures for the costs of running a car.
 *
 * Those starting cost figures are **suggestions, clearly labelled as such**,
 * and every one can be changed or deleted. They are not presented as
 * authoritative, because the real number depends on the car, and a figure
 * invented by an app and then quietly treated as fact is exactly the sort of
 * thing this app exists to stop.
 *
 * Nothing is written if the driver already has records, so an update never
 * puts back something they deleted.
 */
object SeedData {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun installIfEmpty(database: DriverLedgerDatabase) {
        scope.launch { install(database) }
    }

    suspend fun install(database: DriverLedgerDatabase) {
        if (database.services().count() == 0) {
            database.services().insertAllIgnoringExisting(
                DeliveryService.BUILT_IN_NAMES.mapIndexed { index, name ->
                    DeliveryService(
                        id = "builtin-" + name.lowercase().replace(" ", "-"),
                        name = name,
                        builtIn = true,
                    ).toEntity(sortOrder = index)
                }
            )
        }

        if (database.vehicles().count() == 0) {
            database.vehicles().upsert(
                com.driverledger.core.model.Vehicle(
                    id = UUID.randomUUID().toString(),
                    label = "My car",
                    isDefault = true,
                ).toEntity()
            )
        }

        if (database.costRules().count() == 0) {
            database.costRules().insertAllIgnoringExisting(startingCosts().map { it.toEntity() })
        }
    }

    /**
     * Starting operating costs, every one editable.
     *
     * The per-mile figures are round numbers chosen to be obviously
     * placeholders rather than precise claims. The standing charge is set to
     * zero so that it cannot inflate anyone's costs before they have told the
     * app what they actually pay.
     */
    fun startingCosts(): List<CostRule> = listOf(
        CostRule.perMile(
            id = "seed-maintenance",
            label = "Maintenance and tyres (edit me)",
            rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.08")),
        ),
        CostRule.perMile(
            id = "seed-depreciation",
            label = "Wear and depreciation (edit me)",
            rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.12")),
        ),
        CostRule.standing(
            id = "seed-insurance",
            label = "Insurance (set your own amount)",
            amount = Money.ZERO,
            period = CostPeriod.MONTH,
            allocation = FixedCostAllocation.BY_MILES,
        ),
    )
}
