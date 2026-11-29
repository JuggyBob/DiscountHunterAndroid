package com.discounthunter.android.update

import android.content.pm.PackageInstaller
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The status-to-outcome table used to leave the UI stuck on "AwaitingConfirmation" whenever a
 * failure code other than the two originally handled ones came back from the installer.
 */
class InstallStatusReceiverTest {

    @Test
    fun `success and pending keep their meaning`() {
        assertEquals(InstallOutcome.SUCCESS, classifyStatus(PackageInstaller.STATUS_SUCCESS))
        assertEquals(
            InstallOutcome.PENDING_USER_ACTION,
            classifyStatus(PackageInstaller.STATUS_PENDING_USER_ACTION),
        )
    }

    @Test
    fun `all documented failure codes are failures`() {
        val failures = listOf(
            PackageInstaller.STATUS_FAILURE,
            PackageInstaller.STATUS_FAILURE_ABORTED,
            PackageInstaller.STATUS_FAILURE_INVALID,
            PackageInstaller.STATUS_FAILURE_CONFLICT,
            PackageInstaller.STATUS_FAILURE_STORAGE,
            PackageInstaller.STATUS_FAILURE_BLOCKED,
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE,
        )
        failures.forEach { status ->
            assertEquals("status $status", InstallOutcome.FAILURE, classifyStatus(status))
        }
    }

    @Test
    fun `a future failure code beyond the known list is also a failure`() {
        assertEquals(InstallOutcome.FAILURE, classifyStatus(PackageInstaller.STATUS_FAILURE + 100))
    }

    @Test
    fun `an unknown status is not mistaken for a failure or a success`() {
        assertEquals(InstallOutcome.UNKNOWN, classifyStatus(Int.MIN_VALUE))
        assertEquals(InstallOutcome.UNKNOWN, classifyStatus(-2))
    }

    @Test
    fun `failed outcomes keep the system message for the UI`() {
        InstallResults.failed("INSTALL_FAILED_VERIFICATION_FAILURE")
        assertEquals(
            InstallResults.State.Failed("INSTALL_FAILED_VERIFICATION_FAILURE"),
            InstallResults.state.value,
        )
    }
}
