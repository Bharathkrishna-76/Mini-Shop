package com.example.firebase

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Snapshot of the app's authoritative Firebase Cloud Clock synchronization state.
 *
 * Uses Android's monotonic uptime clock ([SystemClock.elapsedRealtime]) as the local delta anchor
 * so rolling the device's wall-clock Date & Time backwards or forwards CANNOT bypass license
 * validity checks once synced with Firebase.
 */
data class CloudClockState(
    val isSynced: Boolean = false,
    val lastServerAnchorMillis: Long = 0L,
    val lastElapsedRealtimeAnchorMillis: Long = 0L,
    val clockSkewMillis: Long = 0L,
    val isDeviceClockTampered: Boolean = false
)

/**
 * Tamper-resistant Firebase server clock anchor used for license issuance, renewal, and validation.
 */
object FirebaseServerClock {
    /** Tolerance (2 minutes) before flagging device wall-clock skew as tampered. */
    const val CLOCK_SKEW_TOLERANCE_MILLIS: Long = 120_000L

    /** Re-sync interval while an Admin session stays active (5 minutes). */
    const val PERIODIC_RESYNC_INTERVAL_MILLIS: Long = 5 * 60_000L

    private val lock = Any()
    private val _state = MutableStateFlow(CloudClockState())
    val state: StateFlow<CloudClockState> = _state.asStateFlow()

    val isSynced: Boolean
        get() = _state.value.isSynced

    val isDeviceClockTampered: Boolean
        get() = _state.value.isDeviceClockTampered

    val clockSkewMillis: Long
        get() = _state.value.clockSkewMillis

    /**
     * Returns true when the server clock was already anchored in this process within [maxAgeMillis]
     * using monotonic uptime ([SystemClock.elapsedRealtime]), so repeated checks avoid redundant
     * Firestore round-trips while remaining immune to device wall-clock tampering.
     */
    fun isSyncFresh(
        maxAgeMillis: Long = PERIODIC_RESYNC_INTERVAL_MILLIS,
        elapsedRealtimeMillis: Long = safeElapsedRealtimeMillis()
    ): Boolean {
        val snapshot = _state.value
        if (!snapshot.isSynced || snapshot.lastServerAnchorMillis <= 0L) return false
        val age = elapsedRealtimeMillis - snapshot.lastElapsedRealtimeAnchorMillis
        return age in 0L..maxAgeMillis
    }

    internal fun safeElapsedRealtimeMillis(): Long {
        return try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            // Pure JVM unit tests without Robolectric don't stub android.os.SystemClock
            System.nanoTime() / 1_000_000L
        }
    }

    /**
     * Anchors the local monotonic clock to an authoritative Firebase server UTC timestamp.
     *
     * @param serverMillis Authoritative UTC epoch millis returned by Firebase (`FieldValue.serverTimestamp()`
     *   read back with `Source.SERVER`).
     * @param wallClockMillis Current device wall-clock millis (injectable for deterministic tests).
     * @param elapsedRealtimeMillis Current monotonic uptime millis (injectable for deterministic tests).
     */
    fun syncFromServerTimestamp(
        serverMillis: Long,
        wallClockMillis: Long = System.currentTimeMillis(),
        elapsedRealtimeMillis: Long = safeElapsedRealtimeMillis()
    ): CloudClockState {
        require(serverMillis > 0L) { "Server timestamp must be positive." }
        val skew = wallClockMillis - serverMillis
        val tampered = abs(skew) > CLOCK_SKEW_TOLERANCE_MILLIS
        val updated = CloudClockState(
            isSynced = true,
            lastServerAnchorMillis = serverMillis,
            lastElapsedRealtimeAnchorMillis = elapsedRealtimeMillis,
            clockSkewMillis = skew,
            isDeviceClockTampered = tampered
        )
        synchronized(lock) {
            _state.value = updated
        }
        return updated
    }

    /**
     * Returns the current authoritative UTC epoch millis anchored to Firebase Cloud Clock.
     *
     * Because elapsed time is tracked via monotonic [SystemClock.elapsedRealtime], changing the
     * Android system Date & Time backwards or forwards has zero effect on the returned timestamp.
     */
    fun nowMillis(
        elapsedRealtimeMillis: Long = safeElapsedRealtimeMillis(),
        fallbackWallClockMillis: Long = System.currentTimeMillis()
    ): Long {
        val snapshot = _state.value
        if (!snapshot.isSynced || snapshot.lastServerAnchorMillis <= 0L) {
            return fallbackWallClockMillis
        }
        val delta = (elapsedRealtimeMillis - snapshot.lastElapsedRealtimeAnchorMillis).coerceAtLeast(0L)
        return snapshot.lastServerAnchorMillis + delta
    }

    /**
     * Detects whether the device's wall clock currently diverges from the synced Firebase server clock
     * beyond [CLOCK_SKEW_TOLERANCE_MILLIS] (e.g., if the user changed Date & Time mid-session).
     */
    fun detectLiveWallClockTampering(
        wallClockMillis: Long = System.currentTimeMillis(),
        elapsedRealtimeMillis: Long = safeElapsedRealtimeMillis()
    ): Boolean {
        val snapshot = _state.value
        if (!snapshot.isSynced) return false
        val authoritativeNow = nowMillis(elapsedRealtimeMillis, wallClockMillis)
        val liveSkew = wallClockMillis - authoritativeNow
        val tampered = abs(liveSkew) > CLOCK_SKEW_TOLERANCE_MILLIS
        if (tampered != snapshot.isDeviceClockTampered || abs(liveSkew - snapshot.clockSkewMillis) > 1_000L) {
            synchronized(lock) {
                val latest = _state.value
                if (latest.isSynced) {
                    _state.value = latest.copy(
                        clockSkewMillis = liveSkew,
                        isDeviceClockTampered = tampered
                    )
                }
            }
        }
        return tampered
    }

    /** Clears synced clock state (primarily for sign-out or deterministic unit tests). */
    fun reset() {
        synchronized(lock) {
            _state.value = CloudClockState()
        }
    }
}
