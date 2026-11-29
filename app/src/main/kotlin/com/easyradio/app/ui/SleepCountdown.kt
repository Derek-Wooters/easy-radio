package com.easyradio.app.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.easyradio.app.playback.SleepTimerExtras
import com.easyradio.app.playback.SleepTimerState
import kotlinx.coroutines.delay

/**
 * The text shown beside the sleep-timer icon: a ticking "4:32" for a minutes countdown, "End of
 * episode" when that's armed, or null when no timer is running. Ticks only while a countdown runs.
 */
@Composable
fun rememberSleepTimerLabel(state: SleepTimerState?): String? {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val endsAt = state?.endsAtMs
    LaunchedEffect(endsAt) {
        now = SystemClock.elapsedRealtime()
        while (endsAt != null) {
            delay(1_000L)
            now = SystemClock.elapsedRealtime()
        }
    }
    return when {
        state == null -> null
        endsAt != null -> SleepTimerExtras.formatRemaining(endsAt - now)
        state.atEndOfEpisode -> "End of episode"
        else -> null
    }
}
