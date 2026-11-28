package com.driverledger.core.track

import com.driverledger.core.money.Miles
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One position report, exactly as the device handed it over.
 *
 * Deliberately a plain data class with no Android types in it, so that
 * measuring a drive is arithmetic that can be tested on any machine. The
 * Android side's only job is to turn its own location objects into these.
 */
data class Fix(
    val atMillis: Long,
    val latitude: Double,
    val longitude: Double,
    /**
     * Horizontal accuracy in metres as reported by the device: the radius it
     * believes the true position lies within. Null when it did not say, which
     * is treated as unknown rather than as perfect.
     */
    val accuracyMetres: Double? = null,
) {
    init {
        require(latitude in -90.0..90.0) { "Latitude out of range: $latitude" }
        require(longitude in -180.0..180.0) { "Longitude out of range: $longitude" }
        require(accuracyMetres == null || accuracyMetres >= 0.0) {
            "Accuracy cannot be negative: $accuracyMetres"
        }
    }
}

/** What became of a fix. */
enum class FixVerdict {
    /** Counted: it moved far enough from the last counted position to be real. */
    COUNTED,

    /** The device said it was less certain than [TrackSettings.maxAccuracyMetres]. */
    TOO_INACCURATE,

    /** Its timestamp was not after the previous one. */
    OUT_OF_ORDER,

    /** Getting there that fast is not possible in a car, so it is a GPS jump. */
    IMPLAUSIBLE_JUMP,

    /**
     * Too close to the last counted position to tell movement from noise, so
     * it was skipped WITHOUT moving the anchor. A slow crawl still accumulates,
     * because each later fix is measured from the same anchor until one of them
     * is far enough away to be believed.
     */
    HELD_STILL,
}

/**
 * The thresholds, all adjustable and all documented.
 *
 * **These are biased to under-count, on purpose.** A GPS receiver sitting
 * still at a red light or in a restaurant car park still reports a position
 * that wanders by several metres a second, and summing that wander invents
 * mileage that was never driven. Invented mileage on a tax return is a far
 * worse outcome for a driver than a slightly short one, so where the filter is
 * unsure it drops the movement.
 */
data class TrackSettings(
    /** Fixes less certain than this are ignored entirely. */
    val maxAccuracyMetres: Double = 25.0,

    /**
     * A step shorter than this is treated as noise. The effective floor is the
     * larger of this and the worse of the two fixes' own accuracy figures:
     * two fixes each give or take 20 m cannot evidence a 15 m move.
     */
    val noiseFloorMetres: Double = 12.0,

    /** Faster than this between two fixes means the receiver jumped. */
    val maxSpeedMilesPerHour: Double = 120.0,
) {
    init {
        require(maxAccuracyMetres > 0.0) { "maxAccuracyMetres must be positive" }
        require(noiseFloorMetres >= 0.0) { "noiseFloorMetres cannot be negative" }
        require(maxSpeedMilesPerHour > 0.0) { "maxSpeedMilesPerHour must be positive" }
    }
}

/**
 * What a recorded drive came to, and what was thrown away getting there.
 *
 * The rejections are kept and shown rather than hidden. A drive that counted
 * nine fixes and discarded four hundred is not a measurement to put on a tax
 * return, and the driver is the one who should get to decide that.
 */
data class DriveMeasurement(
    val miles: Miles,
    val countedFixes: Int,
    val rejected: Map<FixVerdict, Int>,
    val firstAtMillis: Long?,
    val lastAtMillis: Long?,
) {
    /** Wall-clock seconds from the first usable fix to the last. */
    val elapsedSeconds: Long
        get() = if (firstAtMillis == null || lastAtMillis == null) 0L
        else (lastAtMillis - firstAtMillis) / 1_000L

    val discardedFixes: Int get() = rejected.values.sum()

    /**
     * True when enough was thrown away that the figure should not be trusted
     * without the driver looking at it: fewer than two counted positions, or
     * more discarded than counted.
     */
    val isDoubtful: Boolean
        get() = countedFixes < 2 || discardedFixes > countedFixes
}

/**
 * Turns a list of position reports into a distance.
 *
 * The earth is treated as a sphere of the IUGG mean radius, which is the
 * ordinary great-circle calculation. Against the WGS84 ellipsoid that is
 * wrong by up to about half a percent -- far inside the error of a phone's
 * GPS receiver, and nowhere near the error introduced by sampling a curved
 * road as a series of straight lines, which always under-reads.
 *
 * Nothing here estimates, interpolates or smooths. A gap in the fixes becomes
 * a straight line across the gap, and that is all it claims to be.
 */
object DriveTrack {

    /** IUGG mean earth radius, metres. */
    const val EARTH_RADIUS_METRES: Double = 6_371_008.8

    private const val METRES_PER_MILE: Double = 1_609.344

    /** Great-circle distance between two fixes, in metres. */
    fun metresBetween(from: Fix, to: Fix): Double {
        val lat1 = Math.toRadians(from.latitude)
        val lat2 = Math.toRadians(to.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(to.longitude - from.longitude)

        val h = sin(dLat / 2).let { it * it } +
            cos(lat1) * cos(lat2) * sin(dLon / 2).let { it * it }
        // min(1.0, ...) guards against a rounding overshoot for antipodal points.
        return 2.0 * EARTH_RADIUS_METRES * asin(min(1.0, sqrt(h)))
    }

    /**
     * Measures a drive.
     *
     * Metres are accumulated as a double and converted to [Miles] once at the
     * end, so the result is rounded a single time rather than at every step.
     */
    fun measure(
        fixes: List<Fix>,
        settings: TrackSettings = TrackSettings(),
    ): DriveMeasurement {
        val rejected = linkedMapOf<FixVerdict, Int>()
        fun reject(verdict: FixVerdict) {
            rejected[verdict] = (rejected[verdict] ?: 0) + 1
        }

        var anchor: Fix? = null
        var lastSeenAtMillis: Long? = null
        var firstCountedAt: Long? = null
        var lastCountedAt: Long? = null
        var counted = 0
        var metres = 0.0

        for (fix in fixes) {
            val accuracy = fix.accuracyMetres
            if (accuracy != null && accuracy > settings.maxAccuracyMetres) {
                reject(FixVerdict.TOO_INACCURATE)
                continue
            }

            val previousTime = lastSeenAtMillis
            if (previousTime != null && fix.atMillis <= previousTime) {
                reject(FixVerdict.OUT_OF_ORDER)
                continue
            }

            val start = anchor
            if (start == null) {
                // The first usable fix is the starting line, not a movement.
                anchor = fix
                lastSeenAtMillis = fix.atMillis
                firstCountedAt = fix.atMillis
                lastCountedAt = fix.atMillis
                counted = 1
                continue
            }

            val step = metresBetween(start, fix)
            val seconds = (fix.atMillis - start.atMillis) / 1_000.0
            if (seconds > 0.0) {
                val mph = (step / METRES_PER_MILE) / (seconds / 3_600.0)
                if (mph > settings.maxSpeedMilesPerHour) {
                    // Keep the anchor. A jump out and back must not be counted
                    // in either direction.
                    reject(FixVerdict.IMPLAUSIBLE_JUMP)
                    lastSeenAtMillis = fix.atMillis
                    continue
                }
            }

            val floor = max(
                settings.noiseFloorMetres,
                max(start.accuracyMetres ?: 0.0, accuracy ?: 0.0),
            )
            if (step < floor) {
                // Anchor deliberately NOT advanced: see FixVerdict.HELD_STILL.
                reject(FixVerdict.HELD_STILL)
                lastSeenAtMillis = fix.atMillis
                continue
            }

            metres += step
            anchor = fix
            lastSeenAtMillis = fix.atMillis
            lastCountedAt = fix.atMillis
            counted += 1
        }

        val milliMiles = Math.round(metres / METRES_PER_MILE * 1_000.0)
        return DriveMeasurement(
            miles = Miles.ofMilliMiles(milliMiles),
            countedFixes = counted,
            rejected = rejected,
            firstAtMillis = firstCountedAt,
            lastAtMillis = lastCountedAt,
        )
    }
}
