package com.driverledger.core.track

import com.driverledger.core.money.Miles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Claiming miles out of a running shift recording.
 *
 * The driver presses Start shift and drives. An offer arrives part way there,
 * so a drive that began as "going to work" becomes the drive to a pickup. The
 * recording keeps one running total and the trip takes what it needs out of
 * it; whatever is never taken is what the shift drove on no trip at all.
 *
 * Two things must be impossible, and both of them are about the same mile
 * being counted wrongly:
 *
 *  - a mile claimed twice, which invents mileage nobody drove, and
 *  - a mile lost between the shift and the trip, which is the driver paying
 *    for fuel the records do not know about.
 *
 * Everything below is arithmetic. No storage, no Android, no GPS.
 */
class ShiftRecordingTest {

    private fun miles(text: String) = Miles.parse(text)

    @Test
    fun `a shift that has just started has nothing to give`() {
        val recording = ShiftRecording.NOTHING
        assertEquals(Miles.ZERO, recording.unclaimed)
        assertFalse(recording.hasUnclaimed)
    }

    @Test
    fun `measured miles accumulate`() {
        val recording = ShiftRecording.NOTHING
            .record(miles("2.400"))
            .record(miles("1.100"))
            .record(miles("0.500"))
        assertEquals(miles("4.000"), recording.recorded)
        assertEquals(miles("4.000"), recording.unclaimed)
        assertTrue(recording.hasUnclaimed)
    }

    @Test
    fun `a trip claims part of the run and the rest stays on the shift`() {
        // Drove 9.0 out, accepted an offer 6.4 in: the trip takes 6.4 as its
        // drive to the pickup, the shift keeps 2.6 as driving on no trip.
        val afterSixFour = ShiftRecording.NOTHING.record(miles("9.000")).claim(miles("6.400"))

        assertEquals(miles("6.400"), afterSixFour.taken)
        assertEquals(miles("2.600"), afterSixFour.remaining.unclaimed)
        assertEquals(miles("9.000"), afterSixFour.remaining.recorded, "nothing is forgotten")
    }

    @Test
    fun `the same mile cannot be claimed twice`() {
        val recording = ShiftRecording.NOTHING.record(miles("10.000"))
        val first = recording.claim(miles("7.000"))
        val second = first.remaining.claim(miles("7.000"))

        assertEquals(miles("7.000"), first.taken)
        assertEquals(miles("3.000"), second.taken, "only what was left could be taken")
        assertEquals(
            miles("10.000"),
            first.taken + second.taken,
            "the two claims together can never exceed what was driven",
        )
        assertEquals(Miles.ZERO, second.remaining.unclaimed)
    }

    @Test
    fun `claiming more than was driven takes what there is, and no more`() {
        // Not an error. A driver tapping "use the miles since I started"
        // should get their drive; inventing mileage is the thing that must
        // never happen.
        val claimed = ShiftRecording.NOTHING.record(miles("4.000")).claim(miles("50.000"))
        assertEquals(miles("4.000"), claimed.taken)
        assertEquals(Miles.ZERO, claimed.remaining.unclaimed)
    }

    @Test
    fun `claiming from a shift that has recorded nothing takes nothing`() {
        val claimed = ShiftRecording.NOTHING.claim(miles("5.000"))
        assertEquals(Miles.ZERO, claimed.taken)
        assertEquals(Miles.ZERO, claimed.remaining.unclaimed)
    }

    @Test
    fun `claiming everything leaves the shift with nothing unassigned`() {
        val claimed = ShiftRecording.NOTHING.record(miles("12.300")).claimAll()
        assertEquals(miles("12.300"), claimed.taken)
        assertFalse(claimed.remaining.hasUnclaimed)
    }

    @Test
    fun `recording continues after a claim, and the new miles are claimable`() {
        // The whole point: the recorder does not stop when a trip takes its
        // share. The driver is still driving.
        val afterPickup = ShiftRecording.NOTHING
            .record(miles("6.400"))
            .claimAll()
            .remaining
            .record(miles("7.100"))

        assertEquals(miles("7.100"), afterPickup.unclaimed, "the delivery leg so far")
        assertEquals(miles("13.500"), afterPickup.recorded)

        val delivery = afterPickup.claimAll()
        assertEquals(miles("7.100"), delivery.taken)
        assertEquals(Miles.ZERO, delivery.remaining.unclaimed)
    }

    @Test
    fun `a whole shift reconciles, mile for mile`() {
        // The invariant that matters: everything measured is either on a trip
        // or on the shift, and never in both and never in neither.
        var recording = ShiftRecording.NOTHING
        val onTrips = mutableListOf<Miles>()

        // Out to the zone, an offer on the way, a delivery, a reposition,
        // another pickup and delivery, then the drive back.
        recording = recording.record(miles("4.200"))          // heading out
        recording = recording.record(miles("2.200"))          // offer came in en route
        recording.claimAll().let { onTrips.add(it.taken); recording = it.remaining }
        recording = recording.record(miles("5.800"))          // the delivery
        recording.claimAll().let { onTrips.add(it.taken); recording = it.remaining }
        recording = recording.record(miles("3.100"))          // repositioning, no trip
        recording = recording.record(miles("1.900"))          // still no trip
        recording = recording.record(miles("7.400"))          // next delivery
        recording.claim(miles("7.400")).let { onTrips.add(it.taken); recording = it.remaining }

        val claimedTotal = Miles.sum(onTrips)
        // 6.4 to the first pickup, 5.8 delivering it, 7.4 on the next one.
        assertEquals(miles("19.600"), claimedTotal)
        assertEquals(miles("5.000"), recording.unclaimed, "the driving on no trip")
        assertEquals(
            recording.recorded,
            claimedTotal + recording.unclaimed,
            "every measured mile is on a trip or on the shift, and never both",
        )
        // 4.2 + 2.2 + 5.8 + 3.1 + 1.9 + 7.4
        assertEquals(miles("24.600"), recording.recorded)
    }

    @Test
    fun `impossible states are refused rather than stored`() {
        val cases: List<Pair<String, () -> Any>> = listOf(
            "a negative measurement" to {
                ShiftRecording(recorded = miles("-1.000"))
            },
            "claiming more than was recorded" to {
                ShiftRecording(recorded = miles("1.000"), claimed = miles("2.000"))
            },
            "a negative claim total" to {
                ShiftRecording(recorded = miles("5.000"), claimed = miles("-1.000"))
            },
            "recording a negative distance" to {
                ShiftRecording.NOTHING.record(miles("-2.000"))
            },
            "claiming a negative distance" to {
                ShiftRecording.NOTHING.record(miles("5.000")).claim(miles("-1.000"))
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
