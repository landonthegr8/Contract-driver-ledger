package com.driverledger.core.model

import java.time.Instant

/**
 * Rules about a trip's timestamps that a form has to get right.
 *
 * [Trip] refuses an impossible ordering outright, which is correct: a record
 * that says the delivery began before the shopping did is not a record of
 * anything. But refusing is all it can do, and a form filling in a timestamp
 * the driver never typed has to work out a value that will not be refused.
 *
 * That working-out lives here rather than inside a screen, because it is a
 * rule about the model and because a rule buried in a button's click handler
 * is a rule nothing can test. Getting it wrong crashes the form and takes the
 * driver's typing with it, which is exactly what happened in testing before
 * this existed.
 */
object TripTimes {

    /**
     * When the delivery leg began — the moment of leaving the store with the
     * goods, or of collecting them on an ordinary delivery.
     *
     * Three cases, in order:
     *
     *  1. The driver recorded leaving the store. That is the answer, always.
     *  2. There was shopping and no such time was recorded. The answer is
     *     **not known**. It is emphatically not the moment the offer arrived,
     *     which is before the shopping started and which [Trip] refuses as
     *     impossible. [Trip.shoppingDuration] then runs the shopping to the
     *     end of the trip, which is the honest reading of "I shopped and
     *     delivered and only wrote down when I started".
     *  3. No shopping. Keep whatever the record already had, falling back to
     *     the moment the offer arrived if the driver took the offer — which is
     *     an approximation, and the only one here.
     *
     * @param existingStartedAt what the stored record already said, if any.
     */
    fun deliveryStart(
        offeredAt: Instant,
        wasAccepted: Boolean,
        existingStartedAt: Instant? = null,
        leftStoreAt: Instant? = null,
        shoppingStartedAt: Instant? = null,
    ): Instant? {
        if (leftStoreAt != null) return leftStoreAt
        val fallback = existingStartedAt ?: offeredAt.takeIf { wasAccepted } ?: return null
        if (shoppingStartedAt != null && fallback.isBefore(shoppingStartedAt)) return null
        return fallback
    }
}
