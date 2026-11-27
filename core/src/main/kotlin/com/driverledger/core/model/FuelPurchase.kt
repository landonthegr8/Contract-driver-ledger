package com.driverledger.core.model

import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.validation.PaymentLabel
import java.time.Instant

/**
 * One visit to a pump.
 *
 * Price, quantity and odometer are all recorded, which is what lets the app
 * work out real fuel economy instead of trusting a number off a sticker. The
 * receipt total is stored as entered when the driver has it, because pumps
 * round their own way and a reconciled total should match the paper.
 *
 * [paymentMethodLabel] is a name the driver picks. It is validated by
 * [PaymentLabel] and can never hold a card number.
 */
data class FuelPurchase(
    val id: String,
    val vehicleId: String,
    val purchasedAt: Instant,

    /** Price shown on the pump, carrying tenths of a cent. */
    val pricePerUnit: MoneyPerGallon,

    /** Quantity put in the tank. */
    val volume: Gallons,

    /** Odometer at the pump. The key to measuring real fuel economy. */
    val odometer: Miles,

    /**
     * The receipt total, when the driver entered it. When null, the total is
     * price times quantity, rounded to cents.
     */
    val recordedTotal: Money? = null,

    val paymentMethodLabel: String? = null,

    /** True when the driver filled the tank right up. */
    val filledTank: Boolean = true,

    val notes: String? = null,
    val deletedAt: Instant? = null,
    val createdAt: Instant = purchasedAt,
    val updatedAt: Instant = purchasedAt,
) {
    init {
        require(id.isNotBlank()) { "A fuel purchase needs an id" }
        require(vehicleId.isNotBlank()) { "A fuel purchase needs a vehicle" }
        require(volume.isPositive) { "A fuel purchase needs a quantity greater than zero" }
        require(pricePerUnit.isPositive) { "A fuel purchase needs a price greater than zero" }
        require(!odometer.isNegative) { "An odometer reading cannot be negative" }
        require(recordedTotal == null || recordedTotal.cents >= 0L) {
            "A receipt total cannot be negative"
        }
        require(notes == null || notes.length <= Trip.MAX_NOTES_LENGTH) {
            "A note must be ${Trip.MAX_NOTES_LENGTH} characters or fewer"
        }
        // Refuses a label that looks like a card number. Throws with a message
        // written for the driver.
        PaymentLabel.cleanOrThrow(paymentMethodLabel)
    }

    val isDeleted: Boolean get() = deletedAt != null

    /**
     * What this fill-up cost: the receipt total when the driver entered one,
     * otherwise price times quantity rounded to the nearest cent.
     */
    val total: Money
        get() = recordedTotal ?: pricePerUnit.costOf(volume)

    /** The label as it should be stored: cleaned, or null when blank. */
    val cleanPaymentLabel: String?
        get() = PaymentLabel.cleanOrThrow(paymentMethodLabel)
}
