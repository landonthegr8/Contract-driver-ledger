package com.driverledger.core.model

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The second claim an offer makes.
 *
 * The app has always recorded what a platform said about distance and held it
 * against what was really driven. It recorded nothing about what the platform
 * said about **time**, so that half of the offer could not be checked at all —
 * and on a batched route it is the half that hurts.
 *
 * Nothing here is costed. No total rests on it. The claim is kept so it can be
 * compared with what happened, which is the whole reason the offered mileage
 * is kept too.
 */
class OfferedTimeTest {

    private val accepted = Instant.parse("2026-11-30T17:00:00Z")

    private fun trip(
        offeredPay: String = "24.00",
        offeredMinutes: Long? = null,
        minutes: Long? = null,
        basePay: String = "18.00",
        tips: String = "6.00",
        status: TripStatus = TripStatus.COMPLETED,
    ) = Trip(
        id = "t1",
        serviceId = "spark",
        status = status,
        offeredAt = accepted.minusSeconds(60),
        offeredPay = Money.parse(offeredPay),
        offeredMiles = Miles.parse("7.0"),
        offeredDuration = offeredMinutes?.let { Duration.ofMinutes(it) },
        acceptedAt = accepted,
        startedAt = accepted,
        completedAt = minutes?.let { accepted.plusSeconds(it * 60) },
        basePay = Money.parse(basePay),
        tips = Money.parse(tips),
        actualMiles = Miles.parse("7.4"),
    )

    @Test
    fun `an offer that claimed nothing about time implies nothing`() {
        val plain = trip(minutes = 30)
        assertNull(plain.offeredDuration)
        assertNull(plain.impliedHourly)
        assertNull(plain.durationVariance)
        // What it really paid is still knowable, because that only needs the
        // clock.
        assertEquals(BigDecimal("48.00"), plain.actualHourly?.toBigDecimal(2))
    }

    @Test
    fun `the hourly rate an offer implies is its own two numbers divided`() {
        // 24.00 over the 105 minutes it claimed: 13.71 an hour. No platform
        // shows this figure, and it is the one being offered.
        val offer = trip(offeredMinutes = 105, minutes = 180)
        assertEquals(BigDecimal("13.71"), offer.impliedHourly?.toBigDecimal(2))
    }

    @Test
    fun `a job that overran pays a fraction of what the offer implied`() {
        // The case this exists for: twenty-five parcels billed at an hour and
        // three quarters that took three hours.
        val offer = trip(offeredMinutes = 105, minutes = 180)

        assertEquals(Duration.ofMinutes(75), offer.durationVariance, "an hour and a quarter over")
        assertEquals(BigDecimal("13.71"), offer.impliedHourly?.toBigDecimal(2))
        assertEquals(BigDecimal("8.00"), offer.actualHourly?.toBigDecimal(2))

        // 105 minutes of a 180-minute job: the real rate is 58% of the
        // advertised one, whatever the job paid.
        assertTrue(offer.actualHourly!! < offer.impliedHourly!!)
    }

    @Test
    fun `the ratio holds whatever the job paid`() {
        // The point generalises: the overrun alone decides how much of the
        // implied rate survives, and the pay cancels out.
        listOf("12.00", "24.00", "96.00").forEach { pay ->
            val offer = trip(
                offeredPay = pay,
                offeredMinutes = 105,
                minutes = 180,
                basePay = pay,
                tips = "0.00",
            )
            val implied = offer.impliedHourly!!.microCentsPerHour
            val actual = offer.actualHourly!!.microCentsPerHour
            // 105/180 = 0.5833, to within the rounding of a micro-cent.
            val ratio = actual.toDouble() / implied.toDouble()
            assertTrue(
                kotlin.math.abs(ratio - 105.0 / 180.0) < 0.0005,
                "$pay came out at $ratio",
            )
        }
    }

    @Test
    fun `a job that beat the claim is reported as a negative overrun, not hidden`() {
        // It happens, and a figure that only ever shows bad news is a figure
        // nobody trusts.
        val offer = trip(offeredMinutes = 60, minutes = 40)
        assertEquals(Duration.ofMinutes(-20), offer.durationVariance)
        assertTrue(offer.actualHourly!! > offer.impliedHourly!!)
    }

    @Test
    fun `a claim with no finished trip has nothing to compare against`() {
        val unfinished = trip(offeredMinutes = 105, minutes = null)
        assertEquals(Duration.ofMinutes(105), unfinished.offeredDuration)
        assertEquals(BigDecimal("13.71"), unfinished.impliedHourly?.toBigDecimal(2))
        assertNull(unfinished.durationVariance, "nothing to hold it against yet")
        assertNull(unfinished.actualHourly)
    }

    @Test
    fun `a declined offer still implies an hourly rate but never reports one earned`() {
        // The implied figure is a property of the offer, which exists whether
        // or not it was taken -- and it is exactly what a driver wants when
        // deciding whether declining was right.
        val declined = trip(offeredMinutes = 105, minutes = null, status = TripStatus.DECLINED)
        assertEquals(BigDecimal("13.71"), declined.impliedHourly?.toBigDecimal(2))
        assertNull(declined.actualHourly)
    }

    @Test
    fun `an offer claiming no time at all implies nothing rather than infinity`() {
        val zero = trip(offeredMinutes = 0, minutes = 30)
        assertNull(zero.impliedHourly, "dividing by no time is not an hourly rate")
    }

    @Test
    fun `the shopping counts against the claim, because the driver was working`() {
        // A shop order's claim covers the whole job. Measuring the overrun
        // from leaving the store would hide the part that overran.
        val shop = Trip(
            id = "t1",
            serviceId = "spark",
            status = TripStatus.COMPLETED,
            offeredAt = accepted.minusSeconds(60),
            offeredPay = Money.parse("24.00"),
            offeredDuration = Duration.ofMinutes(20),
            acceptedAt = accepted,
            shoppingStartedAt = accepted.plusSeconds(360),
            itemCount = 34,
            startedAt = accepted.plusSeconds(2_460),
            completedAt = accepted.plusSeconds(3_300),
            basePay = Money.parse("18.00"),
            tips = Money.parse("6.00"),
            actualMiles = Miles.parse("7.4"),
        )
        assertEquals(49L, shop.activeDuration?.toMinutes(), "measured from walking in")
        assertEquals(Duration.ofMinutes(29), shop.durationVariance)
        assertEquals(BigDecimal("72.00"), shop.impliedHourly?.toBigDecimal(2))
        assertEquals(BigDecimal("29.39"), shop.actualHourly?.toBigDecimal(2))
    }

    @Test
    fun `an offer cannot claim a job takes less than no time`() {
        val refused = try {
            trip(offeredMinutes = -30)
            false
        } catch (expected: IllegalArgumentException) {
            true
        }
        assertTrue(refused)
    }

    @Test
    fun `nothing about the claim changes a single cost`() {
        // The guard that matters: this is the platform's word, and the app
        // must never build a figure on it.
        val withClaim = trip(offeredMinutes = 20, minutes = 180)
        val without = trip(offeredMinutes = null, minutes = 180)

        assertEquals(without.grossEarnings, withClaim.grossEarnings)
        assertEquals(without.billableMiles, withClaim.billableMiles)
        assertEquals(without.activeDuration, withClaim.activeDuration)
        assertEquals(without.earningMiles, withClaim.earningMiles)
        assertEquals(
            MoneyPerHour.from(without.grossEarnings, without.activeDuration!!),
            withClaim.actualHourly,
        )
    }
}
