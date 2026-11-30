package com.driverledger.core.track

import com.driverledger.core.money.Miles
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The mileage measurement, against traces built by hand.
 *
 * This is the one part of GPS tracking that can be proved on a machine with no
 * GPS in it: given these position reports, is the distance right and is the
 * noise thrown away? Whether a phone's receiver reports good positions in a
 * car park is a question only driving can answer.
 *
 * The reference distances below were computed independently, in Python, with
 * the same spherical model and the same mean radius, to catch a coding mistake
 * in the Kotlin. They do not validate the model itself: a sphere differs from
 * the real ellipsoid by up to about half a percent, which is stated in
 * DriveTrack's documentation and is smaller than GPS noise.
 */
class DriveTrackTest {

    // Denver, chosen only because the numbers below were worked out for it.
    private val lat = 39.7392
    private val lon = -104.9903

    private fun fix(
        seconds: Long,
        latitude: Double = lat,
        longitude: Double = lon,
        accuracy: Double? = 5.0,
        speed: Double? = null,
    ) = Fix(
        atMillis = seconds * 1_000L,
        latitude = latitude,
        longitude = longitude,
        accuracyMetres = accuracy,
        speedMetresPerSecond = speed,
    )

    @Test
    fun `great circle distance matches an independent calculation`() {
        // 0.01 degrees of longitude east at this latitude: 855.0483 m.
        val east = DriveTrack.metresBetween(fix(0), fix(60, longitude = lon + 0.01))
        assertTrue(abs(east - 855.0483) < 0.01, "expected 855.0483 m, got $east")

        // 0.01 degrees of latitude north: 1111.9508 m.
        val north = DriveTrack.metresBetween(fix(0), fix(60, latitude = lat + 0.01))
        assertTrue(abs(north - 1111.9508) < 0.01, "expected 1111.9508 m, got $north")
    }

    @Test
    fun `a straight run measures the same whether sampled once or ten times`() {
        // 855.0483 m is 0.531302 miles, which rounds to 531 thousandths.
        val oneHop = DriveTrack.measure(
            listOf(fix(0), fix(60, longitude = lon + 0.01))
        )
        assertEquals(Miles.ofMilliMiles(531), oneHop.miles)

        val tenSteps = DriveTrack.measure(
            (0..10).map { step -> fix(step * 6L, longitude = lon + 0.001 * step) }
        )
        assertEquals(
            Miles.ofMilliMiles(531),
            tenSteps.miles,
            "sampling the same line more often must not change its length",
        )
        assertEquals(11, tenSteps.countedFixes)
    }

    @Test
    fun `sitting still for ten minutes measures no distance at all`() {
        // A receiver at a kerb reports a position that wanders a few metres
        // either way. Summed naively this invents mileage; here it must not.
        val jitter = listOf(
            0.0 to 0.0,
            0.00004 to -0.00003,
            -0.00005 to 0.00002,
            0.00003 to 0.00005,
            -0.00002 to -0.00004,
            0.00005 to 0.00001,
        )
        val fixes = jitter.flatMapIndexed { index, (dLat, dLon) ->
            // repeated across ten minutes, once every ten seconds
            (0..9).map { round ->
                fix(
                    seconds = (index * 10 + round * 60).toLong(),
                    latitude = lat + dLat,
                    longitude = lon + dLon,
                )
            }
        }.sortedBy { it.atMillis }

        val measured = DriveTrack.measure(fixes)
        assertEquals(
            Miles.ZERO,
            measured.miles,
            "GPS wander while stationary must not become mileage. Got $measured",
        )
        assertTrue((measured.rejected[FixVerdict.HELD_STILL] ?: 0) > 0)
    }

    @Test
    fun `a slow crawl still adds up, because the anchor does not move on a skip`() {
        // Eleven fixes about 9.5 m apart: each single step is under the noise
        // floor, but the drive really covered about 95 m. Measuring from a
        // fixed anchor rather than fix to fix is what saves this.
        val step = 0.0001 // degrees of latitude, about 11.1 m
        val fixes = (0..10).map { index ->
            fix(seconds = index * 15L, latitude = lat + step * index)
        }
        val measured = DriveTrack.measure(fixes)

        val expectedMetres = DriveTrack.metresBetween(fixes.first(), fixes.last())
        val measuredMetres = measured.miles.toBigDecimal().toDouble() * 1_609.344
        assertTrue(
            abs(measuredMetres - expectedMetres) < 15.0,
            "a slow crawl of ${expectedMetres}m measured ${measuredMetres}m",
        )
        assertTrue(measured.miles.isPositive)
    }

    @Test
    fun `a receiver jump is thrown away and does not count in either direction`() {
        // Two sensible fixes, then one 50 km away a second later, then back.
        val fixes = listOf(
            fix(0),
            fix(60, longitude = lon + 0.01),
            fix(61, latitude = lat + 0.45),          // impossible
            fix(120, longitude = lon + 0.02),
        )
        val measured = DriveTrack.measure(fixes)

        assertEquals(1, measured.rejected[FixVerdict.IMPLAUSIBLE_JUMP])
        // 0.02 degrees east in total: twice 531 thousandths, give or take one.
        val milli = measured.miles.milliMiles
        assertTrue(milli in 1_060..1_064, "expected about 1062 thousandths, got $milli")
    }

    @Test
    fun `fixes the device admits are vague are ignored`() {
        val fixes = listOf(
            fix(0),
            fix(30, longitude = lon + 0.005, accuracy = 300.0), // ignored
            fix(60, longitude = lon + 0.01),
        )
        val measured = DriveTrack.measure(fixes)

        assertEquals(1, measured.rejected[FixVerdict.TOO_INACCURATE])
        assertEquals(Miles.ofMilliMiles(531), measured.miles)
    }

    @Test
    fun `a fix with no accuracy figure is used, but cannot evidence a short step`() {
        // Unknown accuracy is not treated as perfect accuracy, but it also
        // does not disqualify the fix: the plain noise floor still applies.
        val fixes = listOf(
            fix(0, accuracy = null),
            fix(60, longitude = lon + 0.01, accuracy = null),
        )
        assertEquals(Miles.ofMilliMiles(531), DriveTrack.measure(fixes).miles)
    }

    @Test
    fun `out of order fixes are rejected rather than measured backwards`() {
        val fixes = listOf(
            fix(0),
            fix(60, longitude = lon + 0.01),
            fix(30, longitude = lon + 0.005), // arrives late, out of order
        )
        val measured = DriveTrack.measure(fixes)
        assertEquals(1, measured.rejected[FixVerdict.OUT_OF_ORDER])
        assertEquals(Miles.ofMilliMiles(531), measured.miles)
    }

    @Test
    fun `an empty or single fix drive measures nothing and says it is doubtful`() {
        val none = DriveTrack.measure(emptyList())
        assertEquals(Miles.ZERO, none.miles)
        assertEquals(0, none.countedFixes)
        assertTrue(none.isDoubtful)
        assertEquals(0L, none.elapsedSeconds)

        val one = DriveTrack.measure(listOf(fix(0)))
        assertEquals(Miles.ZERO, one.miles)
        assertEquals(1, one.countedFixes)
        assertTrue(one.isDoubtful, "one position is not a measured drive")
    }

    @Test
    fun `a drive that threw away more than it kept is flagged as doubtful`() {
        val fixes = buildList {
            add(fix(0))
            // forty vague fixes
            repeat(40) { index -> add(fix(10L + index, accuracy = 400.0)) }
            add(fix(120, longitude = lon + 0.01))
        }
        val measured = DriveTrack.measure(fixes)
        assertTrue(measured.discardedFixes > measured.countedFixes)
        assertTrue(measured.isDoubtful)
        // It still reports the distance it could see, rather than nothing.
        assertEquals(Miles.ofMilliMiles(531), measured.miles)
    }

    @Test
    fun `a clean drive reporting its speed is not doubtful`() {
        val fixes = (0..10).map { step ->
            fix(step * 6L, longitude = lon + 0.001 * step, speed = 14.0)
        }
        val measured = DriveTrack.measure(fixes)
        assertFalse(measured.isDoubtful)
        assertTrue(measured.mostlyFromSpeed)
        assertEquals(60L, measured.elapsedSeconds)
    }

    @Test
    fun `a drive measured only by comparing positions is doubtful, however clean`() {
        // It was not, until a real twenty-five mile drive came back forty per
        // cent over. Comparing positions is the fallback for a device that
        // reports no speed, and anything resting on it deserves questioning.
        val fixes = (0..10).map { step -> fix(step * 6L, longitude = lon + 0.001 * step) }
        val measured = DriveTrack.measure(fixes)
        assertTrue(
            measured.isDoubtful,
            "no speed from the device means the figure came the unreliable way",
        )
        assertFalse(measured.mostlyFromSpeed)
        assertEquals(60L, measured.elapsedSeconds)
    }

    @Test
    fun `the thresholds refuse nonsense`() {
        listOf(
            { TrackSettings(maxAccuracyMetres = 0.0) },
            { TrackSettings(noiseFloorMetres = -1.0) },
            { TrackSettings(maxSpeedMilesPerHour = 0.0) },
        ).forEach { build ->
            val failed = try {
                build()
                false
            } catch (expected: IllegalArgumentException) {
                true
            }
            assertTrue(failed, "a nonsensical threshold must be refused")
        }
    }

    @Test
    fun `a fix outside the possible range of a coordinate is refused`() {
        listOf(
            { Fix(atMillis = 0, latitude = 91.0, longitude = 0.0) },
            { Fix(atMillis = 0, latitude = 0.0, longitude = 181.0) },
            { Fix(atMillis = 0, latitude = 0.0, longitude = 0.0, accuracyMetres = -1.0) },
        ).forEach { build ->
            val failed = try {
                build()
                false
            } catch (expected: IllegalArgumentException) {
                true
            }
            assertTrue(failed, "an impossible fix must be refused")
        }
    }
}
