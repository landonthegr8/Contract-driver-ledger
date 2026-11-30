package com.driverledger.core.model

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * A job the driver called off part way through.
 *
 * Two outcomes, and they differ in exactly one thing — what the platform pays:
 *
 *  - **Terminated, no pay.** Something went wrong and nothing came of it.
 *  - **Terminated with return.** The items go back to the store, which pays
 *    the base and takes the tip away.
 *
 * Both are cancellations in the arithmetic, which is already what this app
 * means by cancelled: the car really moved and whatever was paid really counts.
 * What the reason adds is the ability to ask afterwards how often it happens,
 * and on which platform — a question the money alone cannot answer, because a
 * terminated job with a base pay of zero and a returned one with a base pay of
 * zero look identical.
 */
class TerminatedTripTest {

    private val offered = Instant.parse("2026-11-30T17:00:00Z")

    private fun trip(
        status: TripStatus = TripStatus.CANCELLED,
        reason: TripEndReason? = null,
        basePay: String? = null,
        tips: String? = null,
        pickup: String? = "3.2",
        actual: String? = "4.1",
        back: String? = null,
    ) = Trip(
        id = "t1",
        serviceId = "spark",
        status = status,
        offeredAt = offered,
        offeredPay = Money.parse("22.00"),
        offeredMiles = Miles.parse("8.0"),
        acceptedAt = offered.plusSeconds(60),
        startedAt = offered.plusSeconds(120),
        completedAt = offered.plusSeconds(2_400),
        basePay = basePay?.let { Money.parse(it) },
        tips = tips?.let { Money.parse(it) },
        pickupMiles = pickup?.let { Miles.parse(it) },
        actualMiles = actual?.let { Miles.parse(it) },
        returnMiles = back?.let { Miles.parse(it) },
        endReason = reason,
    )

    @Test
    fun `an ordinary trip says nothing about ending early`() {
        val done = trip(status = TripStatus.COMPLETED, basePay = "18.00", tips = "4.00")
        assertNull(done.endReason)
        assertFalse(done.wasTerminated)
    }

    @Test
    fun `terminated with no pay earns nothing and still cost the driver the miles`() {
        val dead = trip(reason = TripEndReason.TERMINATED_NO_PAY, basePay = "0.00", tips = "0.00")

        assertTrue(dead.wasTerminated)
        assertEquals(Money.ZERO, dead.grossEarnings)
        // The point of recording it at all: the driving was real.
        assertEquals(Miles.parse("7.3"), dead.billableMiles)
        assertTrue(
            dead.status.countsInEarnings,
            "a terminated job must stay in the totals, or its miles vanish with it",
        )
    }

    @Test
    fun `terminated with a return pays the base and not the tip`() {
        val returned = trip(
            reason = TripEndReason.TERMINATED_WITH_RETURN,
            basePay = "9.50",
            tips = "0.00",
            back = "3.4",
        )
        assertEquals(Money.parse("9.50"), returned.grossEarnings)
        // The drive back to the store is driving like any other.
        assertEquals(Miles.parse("10.7"), returned.billableMiles)
    }

    @Test
    fun `the drive back to the store is counted and is unpaid`() {
        val returned = trip(
            reason = TripEndReason.TERMINATED_WITH_RETURN,
            basePay = "9.50",
            tips = "0.00",
            back = "3.4",
        )
        assertEquals(Miles.parse("6.6"), returned.unpaidMiles, "3.2 out and 3.4 back")
        assertEquals(Miles.parse("4.1"), returned.earningMiles)
    }

    @Test
    fun `the two outcomes are told apart even when both paid nothing`() {
        // The whole reason the reason is stored. A driver who got nothing
        // because they walked away and one who got nothing because the base
        // pay on a returned order was zero have had different evenings.
        val dead = trip(reason = TripEndReason.TERMINATED_NO_PAY, basePay = "0.00", tips = "0.00")
        val returned = trip(
            reason = TripEndReason.TERMINATED_WITH_RETURN,
            basePay = "0.00",
            tips = "0.00",
        )
        assertEquals(dead.grossEarnings, returned.grossEarnings)
        assertTrue(dead.endReason != returned.endReason)
    }

    @Test
    fun `a trip that was not cancelled cannot claim it ended early`() {
        listOf(TripStatus.COMPLETED, TripStatus.DECLINED, TripStatus.OFFERED, TripStatus.ACCEPTED)
            .forEach { status ->
                val refused = try {
                    trip(status = status, reason = TripEndReason.TERMINATED_NO_PAY)
                    false
                } catch (expected: IllegalArgumentException) {
                    true
                }
                assertTrue(refused, "$status must not carry an end reason")
            }
    }

    @Test
    fun `every reason reads as something a person would say`() {
        // These labels go on buttons and into a spreadsheet column.
        TripEndReason.entries.forEach { reason ->
            assertTrue(reason.label.isNotBlank(), "$reason has no label")
            assertTrue(
                !reason.label.contains('_') && reason.label.first().isUpperCase(),
                "$reason reads like code: \"${reason.label}\"",
            )
        }
        assertEquals(2, TripEndReason.entries.size, "two buttons, two reasons")
    }

    @Test
    fun `a terminated shop order keeps the time it really took`() {
        // Forty minutes in a store and then the order is pulled: that time
        // was worked whether or not anything was delivered, and the hourly
        // figure has to show it.
        val shopped = Trip(
            id = "t1",
            serviceId = "spark",
            status = TripStatus.CANCELLED,
            offeredAt = offered,
            offeredPay = Money.parse("22.00"),
            acceptedAt = offered.plusSeconds(60),
            shoppingStartedAt = offered.plusSeconds(300),
            itemCount = 31,
            completedAt = offered.plusSeconds(2_700),
            basePay = Money.parse("9.50"),
            tips = Money.ZERO,
            actualMiles = Miles.parse("4.1"),
            endReason = TripEndReason.TERMINATED_WITH_RETURN,
        )
        assertEquals(40L, shopped.activeDuration?.toMinutes())
        assertEquals(40L, shopped.shoppingDuration?.toMinutes())
        assertEquals(Money.parse("9.50"), shopped.grossEarnings)
    }
}
