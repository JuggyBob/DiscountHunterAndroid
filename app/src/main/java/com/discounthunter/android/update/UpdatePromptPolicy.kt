package com.discounthunter.android.update

/**
 * Decides whether an available update deserves a prompt outside the update screen.
 *
 * Kept pure so the rule can be tested on the JVM. The two filters are independent:
 *
 *  * only an **automatic** check prompts. A manual check already put the result on screen, and
 *    prompting again would be noise;
 *  * a release the user dismissed is never prompted again, keyed by its tag.
 *
 * States that are not [UpdateState.Available] cannot prompt at all: there is nothing installable
 * to offer in [UpdateState.NoInstallableAsset], nothing succeeded in [UpdateState.UpToDate] and a
 * [UpdateState.Failed] check must not be dressed up as good news.
 */
object UpdatePromptPolicy {

    /**
     * @param autoCheck true when the check was triggered automatically, not by the user.
     * @param state the available release.
     * @param dismissedTag the tag of the last release the user dismissed, if any.
     * @param tag the tag of the release being considered.
     */
    fun shouldPrompt(
        autoCheck: Boolean,
        state: UpdateState.Available,
        dismissedTag: String?,
        tag: String = state.release.tagName,
    ): Boolean {
        if (!autoCheck) return false
        if (tag.isBlank()) return false
        if (dismissedTag != null && dismissedTag == tag) return false
        return true
    }

    /**
     * The same decision for any state, for callers holding a plain [UpdateState]. Every state other
     * than [UpdateState.Available] is a definite no.
     */
    fun shouldPrompt(
        autoCheck: Boolean,
        state: UpdateState,
        dismissedTag: String?,
        tag: String,
    ): Boolean = state is UpdateState.Available && shouldPrompt(autoCheck, state, dismissedTag, tag)
}
