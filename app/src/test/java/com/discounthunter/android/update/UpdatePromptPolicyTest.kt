package com.discounthunter.android.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pure rule for prompting about an update found by an automatic check. */
class UpdatePromptPolicyTest {

    private val asset = ReleaseAsset(
        name = "discount-hunter-9.9.9.apk",
        downloadUrl = "https://github.com/JuggyBob/DiscountHunterAndroid/releases/download/v9.9.9/discount-hunter-9.9.9.apk",
        sizeBytes = 4_000_000,
    )
    private val release = ReleaseInfo(
        name = "Discount Hunter 9.9.9",
        tagName = "v9.9.9",
        version = AppVersion.parse("v9.9.9"),
        body = "notes",
        publishedAt = "2026-11-01T12:00:00Z",
        htmlUrl = "https://github.com/JuggyBob/DiscountHunterAndroid/releases/tag/v9.9.9",
        assets = listOf(asset),
    )
    private val available = UpdateState.Available(
        installed = AppVersion.parse("1.1.2")!!,
        release = release,
        asset = asset,
    )

    @Test
    fun `an automatic check of an available release prompts`() {
        assertTrue(UpdatePromptPolicy.shouldPrompt(true, available, null, "v9.9.9"))
    }

    @Test
    fun `the release default tag is used when no tag is supplied`() {
        assertTrue(UpdatePromptPolicy.shouldPrompt(true, available, null))
    }

    @Test
    fun `a manual check never prompts because the result is already on screen`() {
        assertFalse(UpdatePromptPolicy.shouldPrompt(false, available, null, "v9.9.9"))
    }

    @Test
    fun `a dismissed tag is not prompted again`() {
        assertFalse(UpdatePromptPolicy.shouldPrompt(true, available, "v9.9.9", "v9.9.9"))
    }

    @Test
    fun `a dismissal of an older release does not hide a new one`() {
        assertTrue(UpdatePromptPolicy.shouldPrompt(true, available, "v9.9.8", "v9.9.9"))
    }

    @Test
    fun `a blank tag is never prompted`() {
        assertFalse(UpdatePromptPolicy.shouldPrompt(true, available, null, ""))
    }

    @Test
    fun `states other than available never prompt`() {
        val states: List<UpdateState> = listOf(
            UpdateState.Idle,
            UpdateState.Checking,
            UpdateState.UpToDate(AppVersion.parse("1.1.2")!!, release),
            UpdateState.Downloading(release, 1L, 2L),
            UpdateState.ReadyToInstall(release, asset.name.let { java.io.File(it) }),
            UpdateState.Failed("offline", retryable = true),
            UpdateState.NoInstallableAsset(release, "no package"),
        )
        states.forEach { state ->
            assertFalse(
                "state $state",
                UpdatePromptPolicy.shouldPrompt(true, state, null, "v9.9.9"),
            )
        }
    }
}
