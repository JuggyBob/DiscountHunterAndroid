package com.discounthunter.android.alerts

/**
 * Whether a check may record what it detected as "announced", and which part of the result may
 * actually be recorded.
 *
 * ## The rule
 *
 * The watch state is what stops the same sale being announced twice. Advancing it is therefore a
 * promise that the user *saw* the announcement. If the check detected something but could post
 * nothing — the notification permission was revoked between the check and the post, or the system
 * refused every notification — advancing the state would silently consume the news: granting the
 * permission later would not bring it back.
 *
 * There are two legitimate reasons to advance anyway:
 *
 *  * there was nothing to announce, so there is nothing to consume; and
 *  * this was the first run, whose purpose is to establish a baseline. It has no announcements by
 *    definition, and without the baseline every later run would look like a first run.
 *
 * ## Partial delivery
 *
 * A count of posted notifications is not enough to decide *what* may be advanced. If three alerts
 * were detected and only one was posted, advancing every fingerprint would silently consume the
 * two the user never saw. [retainUndelivered] returns the state to save in that case: deliveries
 * that succeeded are recorded, and the ones that failed are left at their previous fingerprints so
 * the next check tries them again.
 *
 * Pure so the rules can be tested without a worker, a notifier or an Android permission.
 */
object AlertDeliveryPolicy {

    /**
     * @param hasAnythingToAnnounce whether the detector produced sales or free games.
     * @param posted how many notifications the notifier actually posted.
     * @param previouslyInitialised whether a baseline existed before this check.
     */
    fun shouldAdvanceState(
        hasAnythingToAnnounce: Boolean,
        posted: Int,
        previouslyInitialised: Boolean,
    ): Boolean = !hasAnythingToAnnounce || posted > 0 || !previouslyInitialised

    /**
     * The watch state to persist when only some of this check's announcements were delivered.
     *
     * Only keys produced by this check as *new* announcements are reconsidered; everything else in
     * [next] (an existing sale that is still discounted, a sale that ended, the first-run baseline)
     * is kept exactly as the detector wrote it. A key that was not posted is returned to the value
     * it had in [previous], so the discovery is still pending on the next check.
     *
     * @param next the state the detector produced.
     * @param previous the state that was loaded before this check.
     * @param saleKeys identity keys of the sale alerts produced by this check.
     * @param freeKeys identity keys of the free-game alerts produced by this check.
     * @param postedKeys identity keys whose notification was actually posted.
     */
    fun retainUndelivered(
        next: WatchState,
        previous: WatchState,
        saleKeys: Set<String>,
        freeKeys: Set<String>,
        postedKeys: Set<String>,
    ): WatchState {
        val announced = next.announcedSales.toMutableMap()
        for (key in saleKeys) {
            if (key in postedKeys) continue
            val earlier = previous.announcedSales[key]
            if (earlier != null) {
                announced[key] = earlier
            } else {
                // Never announced before: drop the new fingerprint so the next check sees a change.
                announced.remove(key)
            }
        }

        val seenFree = next.seenFreeGames.toMutableSet()
        for (key in freeKeys) {
            if (key !in postedKeys) seenFree.remove(key)
        }

        return next.copy(announcedSales = announced, seenFreeGames = seenFree)
    }
}
