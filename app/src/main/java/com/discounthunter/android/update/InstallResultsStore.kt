package com.discounthunter.android.update

import android.content.Context
import android.content.SharedPreferences

private const val PREFERENCES_NAME = "install_results"
private const val KEY_KIND = "kind"
private const val KEY_REASON = "reason"
private const val KEY_TIME = "at"

private const val KIND_CONFIRM = "requires_confirmation"
private const val KIND_COMPLETED = "completed"
private const val KIND_FAILED = "failed"

/** The smallest storage surface the store needs, so the round trip can be tested on the JVM. */
internal interface InstallResultStorage {
    fun read(): Map<String, Any?>
    fun write(values: Map<String, Any?>)
    fun clear()
}

/** SharedPreferences-backed implementation. Durable, and small enough for three scalar values. */
private class PreferencesStorage(context: Context) : InstallResultStorage {
    private val preferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override fun read(): Map<String, Any?> = mapOf(
        KEY_KIND to preferences.getString(KEY_KIND, null),
        KEY_REASON to preferences.getString(KEY_REASON, null),
        KEY_TIME to if (preferences.contains(KEY_TIME)) preferences.getLong(KEY_TIME, 0L) else null,
    )

    override fun write(values: Map<String, Any?>) {
        preferences.edit().apply {
            val kind = values[KEY_KIND] as? String
            if (kind == null) remove(KEY_KIND) else putString(KEY_KIND, kind)
            val reason = values[KEY_REASON] as? String
            if (reason == null) remove(KEY_REASON) else putString(KEY_REASON, reason)
            val time = values[KEY_TIME] as? Long
            if (time == null) remove(KEY_TIME) else putLong(KEY_TIME, time)
            // commit(), not apply(): the process that writes this record is routinely killed by the
            // update it just requested. apply() only schedules the disk write, so a kill between the
            // two loses exactly the outcome this store exists to preserve. Three scalar values make
            // the synchronous write cheap, and the one caller is a broadcast, not a hot path.
            commit()
        }
    }

    override fun clear() {
        preferences.edit().clear().commit()
    }
}

/** The on-disk shape of an install outcome. */
internal data class InstallResultRecord(
    val kind: String,
    val reason: String,
    val timestampMillis: Long,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        KEY_KIND to kind,
        KEY_REASON to reason,
        KEY_TIME to timestampMillis,
    )

    fun toState(): InstallResults.State? = when (kind) {
        KIND_CONFIRM -> InstallResults.State.RequiresConfirmation(reason)
        KIND_COMPLETED -> InstallResults.State.Completed
        KIND_FAILED -> InstallResults.State.Failed(reason)
        else -> null
    }

    companion object {
        fun fromState(state: InstallResults.State, timestampMillis: Long): InstallResultRecord =
            when (state) {
                is InstallResults.State.RequiresConfirmation ->
                    InstallResultRecord(KIND_CONFIRM, state.reason, timestampMillis)
                InstallResults.State.Completed ->
                    InstallResultRecord(KIND_COMPLETED, "", timestampMillis)
                is InstallResults.State.Failed ->
                    InstallResultRecord(KIND_FAILED, state.reason, timestampMillis)
                is InstallResults.State.AwaitingConfirmation ->
                    InstallResultRecord(KIND_CONFIRM, "", timestampMillis)
            }

        fun fromMap(values: Map<String, Any?>): InstallResultRecord? {
            val kind = values[KEY_KIND] as? String ?: return null
            if (kind !in setOf(KIND_CONFIRM, KIND_COMPLETED, KIND_FAILED)) return null
            return InstallResultRecord(
                kind = kind,
                reason = values[KEY_REASON] as? String ?: "",
                timestampMillis = values[KEY_TIME] as? Long ?: 0L,
            )
        }
    }
}

/**
 * The durable copy of the last install outcome.
 *
 * A self-update kills the process that started it, so an in-memory flow alone loses the result
 * exactly when it matters. The receiver writes every terminal outcome here; [initialize] restores
 * it on the next process start and exposes it to the UI through [InstallResults.state] and
 * [consume].
 */
object InstallResultsStore {

    /**
     * Serialises the check-then-clear in [consume] and [clear] against a concurrent [save] from the
     * install receiver. The receiver runs on a binder thread while the UI consumes on Main, so a
     * volatile field alone would let a late outcome overwrite the "already consumed" state and show
     * a stale result on the next launch.
     */
    private val lock = Any()

    @Volatile
    private var storage: InstallResultStorage? = null

    /** An outcome restored from disk but not yet shown by the UI. */
    @Volatile
    private var pending: InstallResults.State? = null

    /** Call once from `Application.onCreate`. Safe to call again; it re-reads the stored value. */
    fun initialize(context: Context) {
        synchronized(lock) { storage = PreferencesStorage(context) }
        restorePending()
    }

    /** Persists [state] and publishes it to the in-memory flow. Used by the install receiver. */
    fun save(state: InstallResults.State, timestampMillis: Long = System.currentTimeMillis()) {
        val record = InstallResultRecord.fromState(state, timestampMillis)
        synchronized(lock) {
            storage?.write(record.toMap())
            // `pending` is only for an outcome restored in a *new* process. An outcome saved here
            // must not be replayed as a restored one if this process happens to survive.
            pending = null
            InstallResults.publish(state)
        }
    }

    /** The restored outcome, without removing it. */
    fun peek(): InstallResults.State? = synchronized(lock) { pending }

    /**
     * The restored outcome, once. The UI calls this when it is ready to show the result; a second
     * call returns null so a stale outcome is not displayed after the next launch.
     *
     * Clears the in-memory flow as well as the persisted record: otherwise a consumed outcome would
     * still be visible to any screen collecting [InstallResults.state] in this process.
     */
    fun consume(): InstallResults.State? = synchronized(lock) {
        val value = pending
        if (value == null) {
            null
        } else {
            pending = null
            storage?.clear()
            InstallResults.reset()
            value
        }
    }

    /**
     * Drops the stored and in-memory outcome, e.g. when the user starts a new update.
     *
     * This is the single entry point a caller that starts a fresh install should use: it resets the
     * flow too, so a separate `InstallResults.reset()` is neither needed nor sufficient.
     */
    fun clear() = synchronized(lock) {
        pending = null
        storage?.clear()
        InstallResults.reset()
    }

    /** Re-reads the persisted value into the in-memory flow. */
    internal fun restorePending() = synchronized(lock) {
        val restored = storage?.read()?.let(InstallResultRecord::fromMap)?.toState()
        pending = restored
        if (restored != null) InstallResults.restore(restored)
    }

    /** Test hook: installs an in-memory storage and clears all global state. */
    internal fun install(storage: InstallResultStorage) = synchronized(lock) {
        this.storage = storage
        this.pending = null
        InstallResults.reset()
    }

    /** Test hook: leaves no global state behind for the next test. */
    internal fun resetForTests() = synchronized(lock) {
        storage = null
        pending = null
        InstallResults.reset()
    }
}
