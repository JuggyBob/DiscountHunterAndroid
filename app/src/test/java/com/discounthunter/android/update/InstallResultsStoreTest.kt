package com.discounthunter.android.update

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The install outcome has to survive the process being killed by the update itself. */
class InstallResultsStoreTest {

    private class MemoryStorage : InstallResultStorage {
        var values: Map<String, Any?> = emptyMap()
            private set

        override fun read(): Map<String, Any?> = values

        override fun write(newValues: Map<String, Any?>) {
            values = newValues
        }

        override fun clear() {
            values = emptyMap()
        }
    }

    private lateinit var storage: MemoryStorage

    @Before
    fun setUp() {
        storage = MemoryStorage()
        InstallResultsStore.install(storage)
    }

    @After
    fun tearDown() {
        InstallResultsStore.resetForTests()
    }

    @Test
    fun `a failure round trips and is consumed only once`() {
        InstallResultsStore.save(InstallResults.State.Failed("INSTALL_FAILED_INVALID_APK"), 123L)
        InstallResultsStore.restorePending() // what the next process does on start

        assertEquals(InstallResults.State.Failed("INSTALL_FAILED_INVALID_APK"), InstallResultsStore.peek())
        assertEquals(
            InstallResultRecord("failed", "INSTALL_FAILED_INVALID_APK", 123L),
            InstallResultRecord.fromMap(storage.values),
        )
        assertEquals(
            InstallResults.State.Failed("INSTALL_FAILED_INVALID_APK"),
            InstallResultsStore.consume(),
        )
        assertNull(InstallResultsStore.consume())
        assertNull(InstallResultRecord.fromMap(storage.values))
    }

    @Test
    fun `requires confirmation is a terminal state that keeps its instruction`() {
        val state = InstallResults.State.RequiresConfirmation(
            "Open the notification to confirm the installation.",
        )
        InstallResultsStore.save(state, 456L)
        InstallResultsStore.restorePending()

        val record = InstallResultRecord.fromMap(storage.values)
        assertEquals("requires_confirmation", record?.kind)
        assertEquals(456L, record?.timestampMillis ?: -1L)
        assertEquals(state, record?.toState())
        assertEquals(state, InstallResultsStore.consume())
    }

    @Test
    fun `a completed install round trips without a reason`() {
        InstallResultsStore.save(InstallResults.State.Completed, 789L)
        InstallResultsStore.restorePending()

        assertEquals(InstallResults.State.Completed, InstallResultsStore.peek())
        assertEquals(InstallResults.State.Completed, InstallResultsStore.consume())
    }

    @Test
    fun `restoring a stored outcome publishes it to the in-memory flow`() {
        InstallResultsStore.save(InstallResults.State.Failed("no space"), 1L)
        InstallResultsStore.install(storage) // a new process has only the persisted copy
        InstallResultsStore.restorePending() // what Application.onCreate does

        assertEquals(InstallResults.State.Failed("no space"), InstallResults.state.value)
        assertEquals(InstallResults.State.Failed("no space"), InstallResultsStore.consume())
        assertNull(storage.values["kind"])
    }

    @Test
    fun `no stored outcome leaves the flow empty`() {
        InstallResultsStore.restorePending()

        assertNull(InstallResults.state.value)
        assertNull(InstallResultsStore.consume())
    }

    @Test
    fun `unknown or malformed records are ignored`() {
        storage.write(mapOf("kind" to "something_else", "reason" to "x", "at" to 1L))
        InstallResultsStore.restorePending()
        assertNull(InstallResultsStore.consume())

        storage.write(mapOf("kind" to "failed"))
        InstallResultsStore.restorePending()
        assertEquals(InstallResults.State.Failed(""), InstallResultsStore.consume())
    }

    @Test
    fun `clear drops both the stored and the pending outcome`() {
        InstallResultsStore.save(InstallResults.State.Completed, 1L)
        InstallResultsStore.restorePending()
        InstallResultsStore.clear()

        assertNull(InstallResultsStore.peek())
        assertNull(InstallResultRecord.fromMap(storage.values))
        assertNull("clear must reset the flow too", InstallResults.state.value)
    }

    @Test
    fun `consuming an outcome clears the in-memory flow as well as the disk copy`() {
        InstallResultsStore.save(InstallResults.State.Failed("no space"), 12L)
        InstallResultsStore.restorePending()
        assertEquals(
            InstallResults.State.Failed("no space"),
            InstallResults.state.value,
        )

        assertEquals(InstallResults.State.Failed("no space"), InstallResultsStore.consume())

        assertNull(InstallResults.state.value)
        assertNull(InstallResultsStore.peek())
        assertNull(InstallResultRecord.fromMap(storage.values))
    }
}
