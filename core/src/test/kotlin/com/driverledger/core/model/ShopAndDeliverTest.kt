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
 * Shop-and-deliver orders.
 *
 * On Spark and DoorDash these arrive in the same queue as ordinary deliveries
 * and pay one figure for both halves of the work, so an offer that reads well
 * can turn into forty minutes in an aisle. Before these fields existed there
 * was nowhere to record that, which meant the shopping either vanished from
 * the hourly figure or sat inside it unlabelled.
 */
class ShopAndDeliverTest {

    private val accepted = Instant.parse("2026-11-28T17:00:00Z")

    private fun trip(
        shoppingStartedAt: Instant? = null,
        itemCount: Int? = null,
        startedAt: Instant? = null,
        completedAt: Instant? = null,
        status: TripStatus = TripStatus.COMPLETED,
        basePay: String = "18.00",
        tips: String = "6.00",
    ) = Trip(
        id = "t1",
        serviceId = "spark",
        status = status,
        offeredAt = accepted.minusSeconds(60),
        offeredPay = Money.parse("24.00"),
        offeredMiles = Miles.parse("7.0"),
        acceptedAt = accepted,
        shoppingStartedAt = shoppingStartedAt,
        itemCount = itemCount,
        startedAt = startedAt,
        completedAt = completedAt,
        basePay = Money.parse(basePay),
        tips = Money.parse(tips),
        actualMiles = Miles.parse("7.4"),
    )

    @Test
    fun `an ordinary delivery is unchanged and is not a shop order`() {
        val plain = trip(
            startedAt = accepted.plusSeconds(600),
            completedAt = accepted.plusSeconds(1_800),
        )
        assertFalse(plain.isShopAndDeliver)
        assertNull(plain.shoppingDuration)
        assertNull(plain.secondsPerItem)
        assertNull(plain.payPerItem)
        // Started 10 minutes after accepting, finished 30 minutes after: 20 min.
        assertEquals(1_200L, plain.activeDuration?.seconds)
    }

    @Test
    fun `shopping time is counted as working time`() {
        // Accepted at 17:00, in the store at 17:06, left at 17:41, delivered
        // at 17:55. The shop took 35 minutes of the 49-minute job.
        val shop = trip(
            shoppingStartedAt = accepted.plusSeconds(360),
            itemCount = 42,
            startedAt = accepted.plusSeconds(2_460),
            completedAt = accepted.plusSeconds(3_300),
        )
        assertTrue(shop.isShopAndDeliver)
        assertEquals(2_100L, shop.shoppingDuration?.seconds, "35 minutes shopping")
        assertEquals(
            2_940L,
            shop.activeDuration?.seconds,
            "the job must be measured from walking into the store, not from leaving it",
        )
    }

    @Test
    fun `measuring from the store door is what stops the hourly figure being flattered`() {
        val shoppingStarted = accepted.plusSeconds(360)
        val leftStore = accepted.plusSeconds(2_460)
        val delivered = accepted.plusSeconds(3_300)

        val shop = trip(
            shoppingStartedAt = shoppingStarted,
            itemCount = 42,
            startedAt = leftStore,
            completedAt = delivered,
        )
        val sameJobWithoutTheShoppingRecorded = trip(
            startedAt = leftStore,
            completedAt = delivered,
        )

        // The identical work, with and without the shopping written down. The
        // second reads as 14 minutes and would make $24 look like $100/hour.
        assertEquals(840L, sameJobWithoutTheShoppingRecorded.activeDuration?.seconds)
        assertTrue(
            shop.activeDuration!!.seconds > sameJobWithoutTheShoppingRecorded.activeDuration!!.seconds * 3,
            "recording the shopping must make the job more than three times longer here",
        )
    }

    @Test
    fun `seconds per item and pay per item come out of it`() {
        val shop = trip(
            shoppingStartedAt = accepted.plusSeconds(360),
            itemCount = 42,
            startedAt = accepted.plusSeconds(2_460),
            completedAt = accepted.plusSeconds(3_300),
        )
        // 2100 seconds over 42 items is 50 seconds an item.
        assertEquals(50.0, shop.secondsPerItem)
        // 2400 cents across 42 items is 57.14, so 57 to the nearest cent. Not
        // 58: that is what the first share of an exact allocation would be,
        // and an average that rounds everything up is not an average.
        assertEquals(Money.ofCents(57), shop.payPerItem)
    }

    @Test
    fun `shopping with no end yet runs to the end of the trip`() {
        // The driver never marked leaving the store, only delivering.
        val shop = trip(
            shoppingStartedAt = accepted.plusSeconds(360),
            itemCount = 10,
            completedAt = accepted.plusSeconds(3_300),
        )
        assertEquals(2_940L, shop.shoppingDuration?.seconds)
        assertEquals(2_940L, shop.activeDuration?.seconds)
    }

    @Test
    fun `an item count with no shopping time still marks it a shop order`() {
        val shop = trip(
            itemCount = 12,
            startedAt = accepted.plusSeconds(600),
            completedAt = accepted.plusSeconds(1_800),
        )
        assertTrue(shop.isShopAndDeliver)
        assertNull(shop.shoppingDuration, "no start means no measured shopping")
        assertNull(shop.secondsPerItem)
        assertTrue(shop.payPerItem != null, "pay per item needs only the count")
    }

    @Test
    fun `a declined offer reports no pay per item, whatever is in the fields`() {
        val declined = trip(
            itemCount = 30,
            status = TripStatus.DECLINED,
            completedAt = null,
        )
        assertNull(declined.payPerItem)
    }

    @Test
    fun `zero items never divides by zero`() {
        val shop = trip(
            shoppingStartedAt = accepted.plusSeconds(360),
            itemCount = 0,
            startedAt = accepted.plusSeconds(2_460),
            completedAt = accepted.plusSeconds(3_300),
        )
        assertNull(shop.secondsPerItem)
        assertNull(shop.payPerItem)
    }

    @Test
    fun `impossible shopping is refused rather than stored`() {
        val cases: List<Pair<String, () -> Trip>> = listOf(
            "a negative item count" to {
                trip(itemCount = -1)
            },
            "shopping before the offer was accepted" to {
                trip(shoppingStartedAt = accepted.minusSeconds(120))
            },
            "delivering before the shopping started" to {
                trip(
                    shoppingStartedAt = accepted.plusSeconds(600),
                    startedAt = accepted.plusSeconds(300),
                )
            },
            "finishing before the shopping started" to {
                trip(
                    shoppingStartedAt = accepted.plusSeconds(600),
                    completedAt = accepted.plusSeconds(300),
                )
            },
        )
        cases.forEach { (what, build) ->
            val refused = try {
                build()
                false
            } catch (expected: IllegalArgumentException) {
                true
            }
            assertTrue(refused, "$what must be refused")
        }
    }
}
