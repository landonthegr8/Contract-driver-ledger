package com.driverledger.core.model

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The timestamp a form has to invent, and the crash it used to cause.
 *
 * The trip form fills in the start of the delivery leg itself, because no
 * driver is going to type it while holding somebody's dinner. Before the
 * shopping fields existed it always used the moment the offer arrived, which
 * was harmless. The moment a shop-and-deliver order could be recorded, that
 * value became an impossible one — a delivery beginning before the shopping it
 * came out of — and [Trip] refused it by throwing, inside a button's click
 * handler, which closed the form and threw away everything typed into it.
 *
 * Every case below ends in a [Trip] that is actually constructed, because the
 * only assertion worth making is that the model accepts the answer.
 */
class TripTimesTest {

    private val offered = Instant.parse("2026-11-28T17:00:00Z")

    /** Builds the trip, proving the model accepts what [TripTimes] decided. */
    private fun build(
        shoppingStartedAt: Instant? = null,
        leftStoreAt: Instant? = null,
        existingStartedAt: Instant? = null,
        completedAt: Instant? = offered.plusSeconds(3_600),
        status: TripStatus = TripStatus.COMPLETED,
    ): Trip {
        val startedAt = TripTimes.deliveryStart(
            offeredAt = offered,
            wasAccepted = status.wasAccepted,
            existingStartedAt = existingStartedAt,
            leftStoreAt = leftStoreAt,
            shoppingStartedAt = shoppingStartedAt,
        )
        return Trip(
            id = "t1",
            serviceId = "svc",
            status = status,
            offeredAt = offered,
            offeredPay = Money.parse("19.50"),
            acceptedAt = offered.takeIf { status.wasAccepted },
            shoppingStartedAt = shoppingStartedAt,
            startedAt = startedAt,
            completedAt = completedAt,
            actualMiles = Miles.parse("6.2"),
        )
    }

    @Test
    fun `an ordinary delivery still starts when the offer arrived`() {
        val trip = build()
        assertEquals(offered, trip.startedAt)
    }

    @Test
    fun `a declined offer gets no start at all`() {
        val trip = build(status = TripStatus.DECLINED, completedAt = null)
        assertNull(trip.startedAt)
    }

    @Test
    fun `leaving the store is the start of the delivery when it was recorded`() {
        val leftStore = offered.plusSeconds(2_400)
        val trip = build(
            shoppingStartedAt = offered.plusSeconds(300),
            leftStoreAt = leftStore,
        )
        assertEquals(leftStore, trip.startedAt)
        assertEquals(2_100L, trip.shoppingDuration?.seconds, "35 minutes in the store")
    }

    @Test
    fun `a shop order with no leaving time has no delivery start, and does not throw`() {
        // This is the case that used to crash. The offer arrived at 17:00 and
        // the driver walked into the store at 17:05, so 17:00 cannot be when
        // the delivery began.
        val trip = build(shoppingStartedAt = offered.plusSeconds(300))
        assertNull(trip.startedAt, "an unknown start must stay unknown")
        assertEquals(
            3_300L,
            trip.shoppingDuration?.seconds,
            "the shopping runs to the end of the trip when nothing else is known",
        )
        assertEquals(3_300L, trip.activeDuration?.seconds)
    }

    @Test
    fun `a stored start from before the shopping is dropped rather than kept`() {
        // An ordinary delivery saved earlier, then edited into a shop order.
        // The stored start was never a time anybody typed; keeping it would
        // make the record impossible.
        val trip = build(
            shoppingStartedAt = offered.plusSeconds(600),
            existingStartedAt = offered,
        )
        assertNull(trip.startedAt)
    }

    @Test
    fun `a stored start after the shopping is kept`() {
        val started = offered.plusSeconds(1_800)
        val trip = build(
            shoppingStartedAt = offered.plusSeconds(600),
            existingStartedAt = started,
        )
        assertEquals(started, trip.startedAt)
    }

    @Test
    fun `leaving the store wins over anything already stored`() {
        val leftStore = offered.plusSeconds(2_000)
        val trip = build(
            shoppingStartedAt = offered.plusSeconds(600),
            existingStartedAt = offered.plusSeconds(1_200),
            leftStoreAt = leftStore,
        )
        assertEquals(leftStore, trip.startedAt)
    }

    @Test
    fun `every ordering a driver could type is accepted by the model`() {
        // A sweep rather than one case, because the point is that nothing here
        // can throw. Each combination is built; a refusal fails the test.
        val times = listOf<Instant?>(
            null,
            offered,
            offered.plusSeconds(60),
            offered.plusSeconds(1_800),
            offered.plusSeconds(3_600),
        )
        var built = 0
        for (shopping in times) {
            for (leftStore in times) {
                // A form will not let these through, but the rule must not
                // depend on that.
                if (shopping != null && leftStore != null && leftStore.isBefore(shopping)) continue
                for (existing in times) {
                    val completed = offered.plusSeconds(7_200)
                    build(
                        shoppingStartedAt = shopping,
                        leftStoreAt = leftStore,
                        existingStartedAt = existing,
                        completedAt = completed,
                    )
                    built++
                }
            }
        }
        // Five values for each of the three, so 125 combinations, less the six
        // where the store was left before it was walked into: of the four
        // non-null times, six ordered pairs run backwards, and each is skipped
        // once per value of the stored start. 125 - 30 = 95.
        assertEquals(95, built, "the sweep should have built every allowed combination")
    }
}
