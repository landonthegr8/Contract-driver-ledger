package com.driverledger.core.track

import com.driverledger.core.money.Miles
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * A simulated drive over a known distance, with realistic GPS noise.
 *
 * This file exists because of one reading from one real drive. Landon drove
 * twenty-five miles with the app running and the app made it **35.2** — forty
 * per cent over — on the day the help text still promised it measured short.
 *
 * Comparing one position with the last always over-reads and never cancels
 * out. Every reading sits a few metres from the truth in a random direction,
 * so every step comes out a little long, and the errors accumulate. It is
 * worst at a crawl and worst of all standing still, because then the noise is
 * large compared with the real distance between readings — which is to say it
 * is worst in exactly the stop-and-go driving this app is for.
 *
 * A GPS chip also reports speed, worked out from Doppler shift in the
 * satellite signal rather than from where it thinks it is. That error does not
 * grow with position noise and does not accumulate.
 *
 * Everything below drives a known number of miles and checks what each method
 * makes of it. The simulation reproduced the real reading before the fix was
 * written, which is the only reason to believe the diagnosis.
 */
class NoisyDriveTest {

    private val metresPerDegreeOfLatitude = 111_320.0
    private val metresPerMile = 1_609.344

    /**
     * Drives [miles] due north, sampling every [everySeconds].
     *
     * [noiseMetres] is the standard deviation of the error on each reported
     * position. [stopEvery] makes one minute in that many a standstill, which
     * is where comparing positions does its worst.
     */
    private fun drive(
        miles: Double,
        noiseMetres: Double,
        everySeconds: Double = 2.0,
        stopEvery: Int = 4,
        speedError: Double = 0.3,
        reportSpeed: Boolean = true,
        seed: Int = 7,
    ): Pair<List<Fix>, Miles> {
        val random = Random(seed)
        fun gaussian(sigma: Double): Double {
            if (sigma <= 0.0) return 0.0
            // Box-Muller, so the test needs nothing but kotlin.random.
            val u1 = random.nextDouble(1e-12, 1.0)
            val u2 = random.nextDouble()
            return sigma * kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) *
                kotlin.math.cos(2.0 * Math.PI * u2)
        }

        val fixes = mutableListOf<Fix>()
        var seconds = 0.0
        var northMetres = 0.0
        val target = miles * metresPerMile

        while (northMetres < target) {
            val standingStill = ((seconds / 60.0).toInt() % stopEvery) == 0
            val speed = if (standingStill) 0.0 else random.nextDouble(8.0, 22.0)
            northMetres += speed * everySeconds
            seconds += everySeconds

            fixes.add(
                Fix(
                    atMillis = (seconds * 1_000L.toDouble()).toLong(),
                    latitude = (northMetres + gaussian(noiseMetres)) / metresPerDegreeOfLatitude,
                    longitude = gaussian(noiseMetres) / metresPerDegreeOfLatitude,
                    accuracyMetres = 5.0,
                    speedMetresPerSecond = if (reportSpeed) {
                        (speed + gaussian(speedError)).coerceAtLeast(0.0)
                    } else {
                        null
                    },
                )
            )
        }
        return fixes to Miles.ofMilliMiles(
            Math.round(northMetres / metresPerMile * 1_000.0)
        )
    }

    private fun percentOut(measured: Miles, truth: Miles): Double =
        (measured.milliMiles.toDouble() / truth.milliMiles.toDouble() - 1.0) * 100.0

    @Test
    fun `reading the speed is within a per cent however noisy the positions are`() {
        // The figures that matter. Across every noise level the old method
        // fails at, this one does not move.
        listOf(3.0, 5.0, 8.0, 12.0).forEach { noise ->
            val (fixes, truth) = drive(miles = 25.0, noiseMetres = noise)
            val measured = DriveTrack.measure(fixes)
            val out = percentOut(measured.miles, truth)
            assertTrue(
                abs(out) < 1.0,
                "at ${noise}m of noise the speed method was ${"%.1f".format(out)}% out",
            )
            assertTrue(measured.mostlyFromSpeed)
        }
    }

    @Test
    fun `stop-and-go driving does not move it either`() {
        // Half the time standing still, which is what a delivery shift looks
        // like and what breaks the other method completely.
        val (fixes, truth) = drive(miles = 25.0, noiseMetres = 8.0, stopEvery = 2)
        val out = percentOut(DriveTrack.measure(fixes).miles, truth)
        assertTrue(abs(out) < 1.5, "stop-and-go came out ${"%.1f".format(out)}% out")
    }

    @Test
    fun `standing still adds nothing at all`() {
        // Twenty minutes in a car park. The old method turned this into real
        // mileage; this one has to make it zero.
        val random = Random(11)
        val fixes = (0..600).map { step ->
            Fix(
                atMillis = step * 2_000L,
                latitude = random.nextDouble(-8.0, 8.0) / metresPerDegreeOfLatitude,
                longitude = random.nextDouble(-8.0, 8.0) / metresPerDegreeOfLatitude,
                accuracyMetres = 5.0,
                speedMetresPerSecond = random.nextDouble(0.0, 0.4),
            )
        }
        val measured = DriveTrack.measure(fixes)
        assertTrue(
            measured.miles.milliMiles == 0L,
            "a parked car measured ${measured.miles}",
        )
        assertTrue(measured.rejected[FixVerdict.STOOD_STILL]!! > 500)
    }

    @Test
    fun `the old way really does over-read, which is why the new one exists`() {
        // Not a regression test for a bug: a record of the measurement that
        // caused the rewrite. With no speed reported, the only method
        // available is the one that failed, and it fails here too.
        val (fixes, truth) = drive(miles = 25.0, noiseMetres = 12.0, reportSpeed = false)
        val measured = DriveTrack.measure(fixes)
        val out = percentOut(measured.miles, truth)

        assertTrue(
            out > 20.0,
            "comparing positions should over-read badly; it was " +
                "${"%.1f".format(out)}% out",
        )
        assertTrue(
            measured.isDoubtful,
            "and a figure that came this way must say it is not to be trusted",
        )
    }

    @Test
    fun `a long gap in the signal falls back to the positions, which is right there`() {
        // Over two minutes the real distance dwarfs the noise, and assuming
        // the speed held steady across the hole would be the guess.
        val fixes = listOf(
            Fix(0L, 39.7392, -104.9903, 5.0, 20.0),
            // Three minutes later and a long way north, with no fixes between.
            Fix(180_000L, 39.7392 + 0.009, -104.9903, 5.0, 20.0),
        )
        val measured = DriveTrack.measure(fixes)
        assertTrue(measured.positionIntervals == 1, "the long gap must use positions")
        assertTrue(measured.speedIntervals == 0)
        // About a kilometre: 0.009 degrees of latitude, which is 0.62 miles.
        assertTrue(abs(measured.miles.milliMiles - 622L) < 10L, "got ${measured.miles}")
    }

    @Test
    fun `a drive with no noise at all is still measured correctly`() {
        // The control: if this were wrong, nothing above would mean anything.
        val (fixes, truth) = drive(miles = 25.0, noiseMetres = 0.0)
        val out = percentOut(DriveTrack.measure(fixes).miles, truth)
        assertTrue(abs(out) < 0.5, "a perfect signal came out ${"%.1f".format(out)}% out")
    }
}
