package com.easyradio.app.playback

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ListeningTimeTrackerTest {

    private class Harness(private val testScope: TestScope) {
        val recorded = mutableListOf<Long>()
        val tracker = ListeningTimeTracker(
            scope = testScope.backgroundScope,
            record = { recorded += it },
            nowMs = { testScope.testScheduler.currentTime },
            flushIntervalMs = 60_000L,
        )

        fun total() = recorded.sum()
    }

    @Test
    fun `records the elapsed seconds when playback stops`() = runTest {
        val h = Harness(this)

        h.tracker.onPlayingChanged(true)
        advanceTimeBy(30_000)
        h.tracker.onPlayingChanged(false)
        runCurrent()

        assertThat(h.recorded).containsExactly(30L)
    }

    @Test
    fun `flushes once a minute while playing and the total stays exact`() = runTest {
        val h = Harness(this)

        h.tracker.onPlayingChanged(true)
        advanceTimeBy(60_001)
        runCurrent()
        assertThat(h.recorded).containsExactly(60L)

        advanceTimeBy(29_000)
        h.tracker.onPlayingChanged(false)
        runCurrent()

        // 60_001 + 29_000 = 89_001 ms played in total.
        assertThat(h.total()).isEqualTo(89L)
    }

    @Test
    fun `does nothing while nothing is playing`() = runTest {
        val h = Harness(this)

        advanceTimeBy(10 * 60_000)
        runCurrent()

        assertThat(h.recorded).isEmpty()
    }

    @Test
    fun `repeated play events do not double count`() = runTest {
        val h = Harness(this)

        h.tracker.onPlayingChanged(true)
        advanceTimeBy(10_000)
        h.tracker.onPlayingChanged(true)
        advanceTimeBy(10_000)
        h.tracker.onPlayingChanged(false)
        h.tracker.onPlayingChanged(false)
        runCurrent()

        assertThat(h.total()).isEqualTo(20L)
    }

    @Test
    fun `sub-second remainders carry into the next play instead of being lost`() = runTest {
        val h = Harness(this)

        // Four 600 ms plays are 2.4 s of listening: two whole seconds, with 0.4 s still carried.
        repeat(4) {
            h.tracker.onPlayingChanged(true)
            advanceTimeBy(600)
            h.tracker.onPlayingChanged(false)
            runCurrent()
            advanceTimeBy(5_000)
        }

        assertThat(h.total()).isEqualTo(2L)
    }

    @Test
    fun `stops the periodic flush after pausing`() = runTest {
        val h = Harness(this)

        h.tracker.onPlayingChanged(true)
        advanceTimeBy(5_000)
        h.tracker.onPlayingChanged(false)
        runCurrent()
        val afterPause = h.recorded.toList()

        advanceTimeBy(10 * 60_000)
        runCurrent()

        assertThat(h.recorded).isEqualTo(afterPause)
    }
}
