package com.easyradio.app.playback

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** While playing, listening time is written out this often, so a killed process loses at most this much. */
internal const val LISTENING_FLUSH_INTERVAL_MS = 60_000L

/**
 * Turns "the player started/stopped actually playing" events into listening-time records.
 *
 * Replaces a loop in the Activity that woke the CPU every 5 seconds for as long as the process
 * lived, and wrote to the database on every tick while playing. This is event-driven instead: it
 * remembers when playback started and records the elapsed seconds when it stops, plus one
 * periodic flush per [flushIntervalMs] while playing. Nothing at all runs while nothing plays.
 *
 * Whole seconds are recorded; the sub-second remainder is carried into the next flush so
 * repeated short plays don't round down to nothing.
 */
class ListeningTimeTracker(
    private val scope: CoroutineScope,
    private val record: suspend (seconds: Long) -> Unit,
    private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val flushIntervalMs: Long = LISTENING_FLUSH_INTERVAL_MS,
) {
    private var playingSinceMs: Long? = null
    private var carryMs = 0L
    private var periodicFlushJob: Job? = null

    // record() is a read-modify-write on the day's row, so concurrent flushes must not overlap.
    private val recordLock = Mutex()

    /** Call whenever the player's isPlaying changes (it is false while buffering or paused). */
    fun onPlayingChanged(isPlaying: Boolean) {
        val wasPlaying = playingSinceMs != null
        if (isPlaying == wasPlaying) return
        if (isPlaying) {
            playingSinceMs = nowMs()
            periodicFlushJob = scope.launch {
                while (isActive) {
                    delay(flushIntervalMs)
                    flush()
                }
            }
        } else {
            periodicFlushJob?.cancel()
            periodicFlushJob = null
            flush()
            playingSinceMs = null
        }
    }

    /** Records everything accumulated so far and, if still playing, keeps counting from now. */
    private fun flush() {
        val since = playingSinceMs ?: return
        val now = nowMs()
        val totalMs = (now - since) + carryMs
        val seconds = totalMs / 1_000L
        carryMs = totalMs % 1_000L
        playingSinceMs = now
        if (seconds <= 0) return
        scope.launch { recordLock.withLock { record(seconds) } }
    }
}
