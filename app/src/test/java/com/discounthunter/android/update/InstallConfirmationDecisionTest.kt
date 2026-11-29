package com.discounthunter.android.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The install no longer reports "waiting" when nothing can actually open the confirmation.
 *
 * On modern Android a receiver cannot start an activity unless the app is demonstrably foreground,
 * so the notification is the normal route; a foreground app is the narrow exception.
 */
class InstallConfirmationDecisionTest {

    @Test
    fun `pending user action still classifies as pending`() {
        assertEquals(
            InstallOutcome.PENDING_USER_ACTION,
            classifyStatus(PackageInstaller.STATUS_PENDING_USER_ACTION),
        )
    }

    @Test
    fun `a background receiver posts a notification`() {
        assertEquals(
            ConfirmationDelivery.NOTIFICATION,
            chooseConfirmationDelivery(
                isForeground = false,
                hasConfirmationIntent = true,
                canPostNotification = true,
            ),
        )
    }

    @Test
    fun `a demonstrably foreground receiver may start the confirmation directly`() {
        assertEquals(
            ConfirmationDelivery.DIRECT,
            chooseConfirmationDelivery(
                isForeground = true,
                hasConfirmationIntent = true,
                canPostNotification = false,
            ),
        )
    }

    @Test
    fun `foreground takes precedence over an available notification`() {
        assertEquals(
            ConfirmationDelivery.DIRECT,
            chooseConfirmationDelivery(
                isForeground = true,
                hasConfirmationIntent = true,
                canPostNotification = true,
            ),
        )
    }

    @Test
    fun `without a confirmation intent there is nothing to show`() {
        assertEquals(
            ConfirmationDelivery.NONE,
            chooseConfirmationDelivery(
                isForeground = false,
                hasConfirmationIntent = false,
                canPostNotification = true,
            ),
        )
    }

    @Test
    fun `background with notifications disabled cannot confirm at all`() {
        assertEquals(
            ConfirmationDelivery.NONE,
            chooseConfirmationDelivery(
                isForeground = false,
                hasConfirmationIntent = true,
                canPostNotification = false,
            ),
        )
    }
}
