package com.easyradio.app.playback

import android.os.Bundle

/**
 * What the service tells the UI about the sleep timer: either a minutes countdown ending at
 * [endsAtMs] (an `elapsedRealtime` reading, same clock on both sides of the session), or an armed
 * "End of episode" stop. Null from [SleepTimerExtras.fromBundle] means no timer is running.
 */
data class SleepTimerState(val endsAtMs: Long?, val atEndOfEpisode: Boolean)

/** Carries [SleepTimerState] as [android.support.v4.media.session.PlaybackStateCompat] extras. */
object SleepTimerExtras {
    const val KEY_ENDS_AT = "com.easyradio.app.SLEEP_ENDS_AT"
    const val KEY_END_OF_EPISODE = "com.easyradio.app.SLEEP_END_OF_EPISODE"

    fun write(bundle: Bundle, state: SleepTimerState) {
        state.endsAtMs?.let { bundle.putLong(KEY_ENDS_AT, it) }
        if (state.atEndOfEpisode) bundle.putBoolean(KEY_END_OF_EPISODE, true)
    }

    fun fromBundle(extras: Bundle?): SleepTimerState? {
        if (extras == null) return null
        val endsAt = if (extras.containsKey(KEY_ENDS_AT)) extras.getLong(KEY_ENDS_AT) else null
        val atEnd = extras.getBoolean(KEY_END_OF_EPISODE, false)
        return if (endsAt == null && !atEnd) null else SleepTimerState(endsAt, atEnd)
    }

    /** "4:32" / "1:04:32"; rounds up so the last second shows 0:01 rather than 0:00. */
    fun formatRemaining(remainingMs: Long): String {
        val totalSeconds = (remainingMs.coerceAtLeast(0) + 999) / 1_000
        val h = totalSeconds / 3_600
        val m = (totalSeconds % 3_600) / 60
        val s = totalSeconds % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}
