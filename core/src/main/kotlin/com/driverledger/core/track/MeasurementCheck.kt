package com.driverledger.core.track

import com.driverledger.core.money.Miles
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * One check of the phone's measuring against the car's own odometer.
 *
 * The app's distance arithmetic is tested against figures worked out
 * independently, and its filtering is deliberately biased to measure short
 * rather than long. None of that says whether it reads anything like a real
 * road, and nothing inside a test can say: it needs somebody to drive, watch a
 * trip meter and write both numbers down.
 *
 * This is that comparison, and the direction of the error is what matters:
 *
 *  - **Short** is the expected failure and the safe one. Cutting a curved road
 *    into straight lines under-reads, and discarding doubtful positions
 *    under-reads again. A driver who claims fewer miles than they drove has
 *    lost money, which is bad, and has not claimed miles they did not drive,
 *    which would be worse.
 *  - **Long** means the measuring is counting something that is not movement —
 *    a phone's position wandering while it sits still — and that inflates a
 *    mileage deduction. That is the direction that gets a person in trouble
 *    rather than merely out of pocket, and it is the reason this check exists.
 */
data class MeasurementCheck(
    /** What the phone made it. */
    val measured: Miles,
    /** What the odometer or trip meter said. */
    val actual: Miles,
) {
    init {
        require(!measured.isNegative) { "A measurement cannot be less than nothing" }
        require(actual.isPositive) { "There is nothing to compare against without a real figure" }
    }

    /** Measured over actual: 0.92 means the phone read eight per cent short. */
    val ratio: BigDecimal
        get() = BigDecimal.valueOf(measured.milliMiles)
            .divide(BigDecimal.valueOf(actual.milliMiles), 4, RoundingMode.HALF_UP)

    /**
     * How far out it was, as a percentage of the real distance.
     *
     * Negative when the phone read short, which is the expected direction.
     */
    val percentOut: BigDecimal
        get() = ratio.subtract(BigDecimal.ONE)
            .multiply(BigDecimal.valueOf(100))
            .setScale(1, RoundingMode.HALF_UP)

    val readsShort: Boolean get() = measured < actual
    val readsLong: Boolean get() = measured > actual

    /**
     * Whether this reading is one to act on.
     *
     * Any over-reading at all is worth knowing about, because the whole design
     * is meant to prevent it. Under-reading is expected, and only becomes a
     * problem when it is large enough to cost real money: a tenth of the
     * miles, over a year of driving, is a great deal of deduction.
     */
    val isConcerning: Boolean
        get() = readsLong || percentOut < WORRYINGLY_SHORT

    companion object {
        /** Beyond this much under, the filtering is throwing away real road. */
        val WORRYINGLY_SHORT: BigDecimal = BigDecimal("-10.0")

        /**
         * The combined picture from several checks: total measured against
         * total actual, rather than the average of the individual ratios.
         *
         * Averaging ratios over-weights a short hop, where a few hundred feet
         * of error is a large percentage of nothing much. Totalling both sides
         * gives the figure that actually matters over a year of driving. It is
         * the same reasoning as the rolling fuel economy.
         */
        fun combined(checks: List<MeasurementCheck>): MeasurementCheck? {
            if (checks.isEmpty()) return null
            val measured = Miles.sum(checks.map { it.measured })
            val actual = Miles.sum(checks.map { it.actual })
            if (!actual.isPositive) return null
            return MeasurementCheck(measured = measured, actual = actual)
        }
    }
}
