package com.easyradio.app.playback

import android.net.Uri
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import com.easyradio.core.database.EpisodeDao
import com.easyradio.core.database.EpisodeEntity
import com.easyradio.core.database.EpisodeMetadata
import com.easyradio.core.database.PodcastDao
import com.easyradio.core.database.PodcastEntity
import com.easyradio.core.database.PodcastRepository
import com.easyradio.core.database.QueueDao
import com.easyradio.core.database.QueueItemEntity
import com.easyradio.core.database.toEntity
import com.easyradio.core.media.MediaBrowseTree
import com.easyradio.core.model.Episode
import com.easyradio.core.model.Podcast
import com.easyradio.core.network.podcast.ItunesSearchApi
import com.easyradio.core.network.podcast.ItunesSearchResponseDto
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class FakeItunesSearchApi : ItunesSearchApi {
    override suspend fun searchPodcasts(term: String, media: String, limit: Int) = ItunesSearchResponseDto()
}

private class FakePodcastDao : PodcastDao {
    val state = MutableStateFlow<List<PodcastEntity>>(emptyList())
    override fun observeAll() = state
    override suspend fun upsert(podcast: PodcastEntity) {
        state.update { list -> list.filterNot { it.id == podcast.id } + podcast }
    }
    override suspend fun delete(id: String) {
        state.update { list -> list.filterNot { it.id == id } }
    }
    override suspend fun setPreset(id: String, isPreset: Boolean) {}
    override suspend fun updateLastPlayed(id: String, timestamp: Long) {}
    override suspend fun setNotifyNewEpisodes(id: String, enabled: Boolean) {}
    override suspend fun setAutoDownloadNewEpisodes(id: String, enabled: Boolean) {}
    override suspend fun setSkipFirstSeconds(id: String, seconds: Int) {}
    override suspend fun setSkipLastSeconds(id: String, seconds: Int) {}
    override suspend fun setPlaybackSpeed(id: String, speed: Float) {}
}

private class FakeEpisodeDao : EpisodeDao {
    val state = MutableStateFlow<List<EpisodeEntity>>(emptyList())
    override fun observeByPodcast(podcastId: String) = state.map { list -> list.filter { it.podcastId == podcastId } }
    override suspend fun insertIgnore(episodes: List<EpisodeEntity>) {}
    override suspend fun updateMetadata(updates: List<EpisodeMetadata>) {}
    override suspend fun updatePosition(episodeId: String, positionMs: Long) {
        state.update { list -> list.map { if (it.id == episodeId) it.copy(positionMs = positionMs) else it } }
    }
    override suspend fun getPosition(episodeId: String): Long? = state.value.find { it.id == episodeId }?.positionMs
    override suspend fun updateLocalFilePath(episodeId: String, localFilePath: String?) {}
    override suspend fun getByIds(ids: List<String>) = state.value.filter { it.id in ids }
    override fun observeDownloaded() = state.map { list -> list.filter { it.localFilePath != null } }
    override fun observeAll() = state
    override suspend fun setStarred(episodeId: String, starred: Boolean) {}
    override fun observeStarred() = MutableStateFlow<List<EpisodeEntity>>(emptyList())
}

private class FakeQueueDao : QueueDao {
    val state = MutableStateFlow<List<QueueItemEntity>>(emptyList())
    override fun observeAll() = state
    override suspend fun upsert(item: QueueItemEntity) {
        state.update { it + item }
    }
    override suspend fun upsertAll(items: List<QueueItemEntity>) {
        state.update { it + items }
    }
    override suspend fun remove(episodeId: String) {
        state.update { list -> list.filterNot { it.episodeId == episodeId } }
    }
    override suspend fun maxPosition(): Int = state.value.maxOfOrNull { it.position } ?: -1
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PlaybackSessionControllerTest {

    private val dispatcher = StandardTestDispatcher()
    private val podcastDao = FakePodcastDao()
    private val episodeDao = FakeEpisodeDao()
    private val queueDao = FakeQueueDao()

    private val repository = PodcastRepository(
        itunesApi = FakeItunesSearchApi(),
        fetchFeed = { "" },
        podcastDao = podcastDao,
        episodeDao = episodeDao,
        queueDao = queueDao,
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A relaxed player whose play/pause/idle state the test flips directly. */
    private class MutablePlayer {
        var playWhenReady = true
        var playbackState = Player.STATE_READY
        val mock: Player = mockk(relaxed = true)

        init {
            every { mock.playerError } returns null
            every { mock.playbackState } answers { playbackState }
            every { mock.playWhenReady } answers { playWhenReady }
            every { mock.isPlaying } answers { playWhenReady && playbackState == Player.STATE_READY }
            every { mock.playbackParameters } returns PlaybackParameters(1.0f)
            every { mock.stop() } answers { playbackState = Player.STATE_IDLE }
        }
    }

    private fun fakePlayer(
        hasError: Boolean = false,
        playbackState: Int = Player.STATE_READY,
        playWhenReady: Boolean = true,
        isPlaying: Boolean = true,
        positionMs: Long = 0L,
        bufferedPositionMs: Long = 0L,
        durationMs: Long = 0L,
    ): Player {
        val player = mockk<Player>(relaxed = true)
        every { player.playerError } returns
            if (hasError) PlaybackException("boom", null, PlaybackException.ERROR_CODE_UNSPECIFIED) else null
        every { player.playbackState } returns playbackState
        every { player.playWhenReady } returns playWhenReady
        every { player.isPlaying } returns isPlaying
        every { player.playbackParameters } returns PlaybackParameters(1.0f)
        every { player.currentPosition } returns positionMs
        every { player.bufferedPosition } returns bufferedPositionMs
        every { player.duration } returns durationMs
        return player
    }

    private fun controller(
        player: Player,
        onPlaybackStateChanged: (PlaybackStateCompat) -> Unit = {},
        onMetadataChanged: (MediaMetadataCompat) -> Unit = {},
        onPlaybackStarting: () -> Unit = {},
        nowMs: () -> Long = { 0L },
        pausedStationLimitMs: Long = 120_000L,
    ) = PlaybackSessionController(
        player = player,
        repository = repository,
        onPlaybackStateChanged = onPlaybackStateChanged,
        onMetadataChanged = onMetadataChanged,
        onPlaybackStarting = onPlaybackStarting,
        nowMs = nowMs,
        pausedStationLimitMs = pausedStationLimitMs,
    )

    @Test
    fun `a station paused past the limit has its stream closed`() = runTest(dispatcher) {
        val p = MutablePlayer()
        val sut = controller(p.mock)
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")
        sut.publishPlaybackState()
        p.playWhenReady = false
        sut.publishPlaybackState()

        advanceTimeBy(119_000L)
        verify(exactly = 0) { p.mock.stop() }
        advanceTimeBy(2_000L)

        verify(exactly = 1) { p.mock.stop() }
    }

    @Test
    fun `resuming before the limit keeps the stream open`() = runTest(dispatcher) {
        val p = MutablePlayer()
        val sut = controller(p.mock)
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")
        sut.publishPlaybackState()
        p.playWhenReady = false
        sut.publishPlaybackState()
        advanceTimeBy(60_000L)
        p.playWhenReady = true
        sut.publishPlaybackState()

        advanceTimeBy(300_000L)

        verify(exactly = 0) { p.mock.stop() }
    }

    @Test
    fun `a paused podcast episode is never closed by the station limit`() = runTest(dispatcher) {
        val p = MutablePlayer()
        val sut = controller(p.mock)
        sut.startPlayback(Uri.parse("https://example.com/ep.mp3"), "Ep", "Pod", null, 0L, episodeId = "e1", podcastId = "p1")
        p.playWhenReady = false
        sut.publishPlaybackState()

        advanceTimeBy(600_000L)

        verify(exactly = 0) { p.mock.stop() }
        sut.release() // stops the episode's endless position-save loop so runTest can finish
    }

    @Test
    fun `playing a station after it was closed restarts it live`() = runTest(dispatcher) {
        val p = MutablePlayer()
        val sut = controller(p.mock)
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")
        sut.publishPlaybackState()
        p.playWhenReady = false
        sut.publishPlaybackState()
        advanceTimeBy(121_000L) // limit hit: player.stop() -> IDLE

        val restarted = sut.restartStationIfStopped()

        assertThat(restarted).isTrue()
        verify(exactly = 2) { p.mock.setMediaItem(any(), 0L) } // original start + restart at live
    }

    @Test
    fun `restartStationIfStopped does nothing while the stream is still open`() {
        val p = MutablePlayer()
        val sut = controller(p.mock)
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")

        assertThat(sut.restartStationIfStopped()).isFalse()
    }

    @Test
    fun `a paused station reports how far behind live it is`() {
        var clock = 0L
        var published: PlaybackStateCompat? = null
        var playing = true
        val player = mockk<Player>(relaxed = true)
        every { player.playerError } returns null
        every { player.playbackState } returns Player.STATE_READY
        every { player.isPlaying } answers { playing }
        every { player.playbackParameters } returns PlaybackParameters(1.0f)
        val sut = controller(player, onPlaybackStateChanged = { published = it }, nowMs = { clock })
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")

        clock = 1_000L
        sut.publishPlaybackState() // playing: joined live
        playing = false
        clock = 10_000L
        sut.publishPlaybackState() // paused
        clock = 70_000L
        playing = true
        sut.publishPlaybackState() // resumed from the buffer

        val offset = LiveOffsetExtras.fromBundle(published!!.extras)!!
        assertThat(offset.behindMs(clock)).isEqualTo(60_000L)
    }

    @Test
    fun `podcast episodes publish no live offset`() {
        var published: PlaybackStateCompat? = null
        val sut = controller(fakePlayer(), onPlaybackStateChanged = { published = it })
        sut.startPlayback(Uri.parse("https://example.com/ep.mp3"), "Ep", "Pod", null, 0L, episodeId = "e1", podcastId = "p1")

        sut.publishPlaybackState()

        assertThat(LiveOffsetExtras.fromBundle(published!!.extras)).isNull()
    }

    @Test
    fun `goLive restarts the current station and clears the offset`() {
        var clock = 0L
        var published: PlaybackStateCompat? = null
        var playing = true
        val player = mockk<Player>(relaxed = true)
        every { player.playerError } returns null
        every { player.playbackState } returns Player.STATE_READY
        every { player.isPlaying } answers { playing }
        every { player.playbackParameters } returns PlaybackParameters(1.0f)
        val sut = controller(player, onPlaybackStateChanged = { published = it }, nowMs = { clock })
        val uri = Uri.parse("https://example.com/stream")
        sut.startPlayback(uri, "KFAN FM", "Sports", null, 0L, stationId = "kfan")
        sut.publishPlaybackState()
        playing = false
        clock = 5_000L
        sut.publishPlaybackState()
        clock = 65_000L
        playing = true
        sut.publishPlaybackState()

        sut.goLive()
        sut.publishPlaybackState()

        verify(exactly = 2) { player.setMediaItem(any(), 0L) }
        assertThat(LiveOffsetExtras.fromBundle(published!!.extras)!!.behindMs(clock)).isEqualTo(0L)
    }

    @Test
    fun `goLive does nothing when no station has played`() {
        val player = fakePlayer()
        val sut = controller(player)

        sut.goLive()

        verify(exactly = 0) { player.setMediaItem(any(), any<Long>()) }
    }

    @Test
    fun `publishPlaybackState reports playing with position and buffered position`() {
        val player = fakePlayer(positionMs = 5_000, bufferedPositionMs = 8_000)
        var published: PlaybackStateCompat? = null
        val sut = controller(player, onPlaybackStateChanged = { published = it })

        sut.publishPlaybackState()

        assertThat(published!!.state).isEqualTo(PlaybackStateCompat.STATE_PLAYING)
        assertThat(published!!.position).isEqualTo(5_000)
        assertThat(published!!.bufferedPosition).isEqualTo(8_000)
    }

    @Test
    fun `publishPlaybackState reports error ahead of everything else`() {
        val player = fakePlayer(hasError = true, playbackState = Player.STATE_READY, playWhenReady = true)
        var published: PlaybackStateCompat? = null
        val sut = controller(player, onPlaybackStateChanged = { published = it })

        sut.publishPlaybackState()

        assertThat(published!!.state).isEqualTo(PlaybackStateCompat.STATE_ERROR)
    }

    @Test
    fun `startPlayback calls onPlaybackStarting before touching the player`() {
        val player = fakePlayer()
        var started = false
        val sut = controller(player, onPlaybackStarting = { started = true })

        sut.startPlayback(Uri.parse("https://example.com/stream"), "Title", "Artist", null, 0L)

        assertThat(started).isTrue()
        verify { player.setMediaItem(any(), 0L) }
        verify { player.prepare() }
        verify { player.play() }
    }

    @Test
    fun `startPlayback with a non-positive speed falls back to normal speed instead of crashing`() {
        // Regression: radio-station requests carry no speed extra, which reached here as 0f and
        // made PlaybackParameters throw, crashing the app on every station play.
        val player = fakePlayer()
        val sut = controller(player)

        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports Talk", null, 0L, playbackSpeed = 0f)

        verify { player.setPlaybackParameters(PlaybackParameters(1.0f)) }
        verify { player.play() }
    }

    @Test
    fun `startPlayback immediately publishes the new title and artist as metadata`() {
        val player = fakePlayer()
        var metadata: MediaMetadataCompat? = null
        val sut = controller(player, onMetadataChanged = { metadata = it })

        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports Talk", null, 0L)

        assertThat(metadata!!.getString(MediaMetadataCompat.METADATA_KEY_TITLE)).isEqualTo("KFAN FM")
        assertThat(metadata!!.getString(MediaMetadataCompat.METADATA_KEY_ARTIST)).isEqualTo("Sports Talk")
    }

    @Test
    fun `startPlayback with a stationId publishes it as the session's media id`() {
        // The actual bug this guards against: without a published station media id, MainActivity
        // being recreated while a station keeps playing had nothing to resync currentStation
        // from, leaving the mini-player/Now Playing bar missing despite audio still playing.
        val player = fakePlayer()
        var metadata: MediaMetadataCompat? = null
        val sut = controller(player, onMetadataChanged = { metadata = it })

        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports Talk", null, 0L, stationId = "kfan")

        assertThat(metadata!!.getString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID))
            .isEqualTo(MediaBrowseTree.STATION_PREFIX + "kfan")
    }

    @Test
    fun `startPlayback with an episodeId publishes it as the session's media id`() {
        val player = fakePlayer()
        var metadata: MediaMetadataCompat? = null
        val sut = controller(player, onMetadataChanged = { metadata = it })

        sut.startPlayback(
            Uri.parse("https://example.com/ep1.mp3"),
            "Ep1",
            "Podcast",
            null,
            0L,
            episodeId = "ep1",
        )

        assertThat(metadata!!.getString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID))
            .isEqualTo(MediaBrowseTree.EPISODE_PREFIX + "ep1")
    }

    @Test
    fun `an ended episode with nothing queued and no other unplayed episodes just stops`() = runTest(dispatcher) {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(
            Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L,
            episodeId = "ep1", podcastId = "p1",
        )

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        // Only the original startPlayback call -- nothing queued and no other episode to fall
        // back to (episodeDao has nothing registered for "p1" at all).
        verify(exactly = 1) { player.setMediaItem(any(), any<Long>()) }
    }

    @Test
    fun `an ended episode with nothing queued falls back to its podcast's next unplayed episode`() = runTest(dispatcher) {
        val podcast = Podcast(id = "p1", title = "The Daily", author = "NYT", artworkUrl = null, feedUrl = "https://example.com/feed")
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val finished = Episode(
            id = "ep1",
            podcastId = "p1",
            title = "Episode 1",
            audioUrl = "https://example.com/ep1.mp3",
            publishedAtEpochMillis = 1_000L,
            durationSeconds = 600,
        )
        val nextUnplayed = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = 2_000L,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(finished.toEntity(), nextUnplayed.toEntity())

        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(
            Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L,
            episodeId = "ep1", podcastId = "p1",
        )

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        // startPlayback for ep1, then again for the fallback-selected ep2 -- no queue involved.
        verify(exactly = 2) { player.setMediaItem(any(), any<Long>()) }
        sut.release() // ep2's position-save loop is still running; runs forever otherwise
    }

    @Test
    fun `an ended episode with something queued advances to it`() = runTest(dispatcher) {
        val podcast = Podcast(id = "p1", title = "The Daily", author = "NYT", artworkUrl = null, feedUrl = "https://example.com/feed")
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val next = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(next.toEntity())
        queueDao.state.value = listOf(QueueItemEntity(episodeId = "ep2", position = 0))

        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        // startPlayback for ep1, then again for the auto-advanced ep2.
        verify(exactly = 2) { player.setMediaItem(any(), any<Long>()) }
        assertThat(queueDao.state.value).isEmpty()
        sut.release() // ep2's position-save loop is still running; runs forever otherwise
    }

    @Test
    fun `arming the end-of-episode sleep timer suppresses auto-advance`() = runTest(dispatcher) {
        val podcast = Podcast(id = "p1", title = "The Daily", author = "NYT", artworkUrl = null, feedUrl = "https://example.com/feed")
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val next = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(next.toEntity())
        queueDao.state.value = listOf(QueueItemEntity(episodeId = "ep2", position = 0))

        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")
        sut.armSleepAtEndOfEpisode()

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        // Only the original startPlayback -- no auto-advance despite something queued.
        verify(exactly = 1) { player.setMediaItem(any(), any<Long>()) }
        assertThat(queueDao.state.value).hasSize(1)
    }

    @Test
    fun `periodically saves the playing episode's position for as long as the controller is alive`() = runTest(dispatcher) {
        // Regression test for a real bug report: MainActivity previously owned this on its own
        // lifecycleScope (saving only while the Activity was started, plus one flush in onStop()),
        // but onTaskRemoved() deliberately keeps this service -- and playback -- alive after the
        // app is swiped away while playing. ~30 minutes of unattended background listening got
        // zero saves, so reopening the app and tapping "Resume" started the episode over from a
        // position minutes old instead of where it had actually gotten to. Saving here instead,
        // on the controller's own scope, ties it to the service's lifetime, which already spans
        // exactly this case.
        val episode = Episode(
            id = "ep1",
            podcastId = "p1",
            title = "Episode 1",
            audioUrl = "https://example.com/ep1.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 3_600,
        )
        episodeDao.state.value = listOf(episode.toEntity())

        val player = fakePlayer(isPlaying = true, positionMs = 42_000L)
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")

        dispatcher.scheduler.advanceTimeBy(POSITION_SAVE_INTERVAL_MS + 100)
        dispatcher.scheduler.runCurrent()

        assertThat(episodeDao.state.value.find { it.id == "ep1" }?.positionMs).isEqualTo(42_000L)
        sut.release() // the save loop runs forever otherwise, hanging runTest's cleanup
    }

    @Test
    fun `does not save position while paused`() = runTest(dispatcher) {
        val episode = Episode(
            id = "ep1",
            podcastId = "p1",
            title = "Episode 1",
            audioUrl = "https://example.com/ep1.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 3_600,
        )
        episodeDao.state.value = listOf(episode.toEntity())

        val player = fakePlayer(isPlaying = false, positionMs = 42_000L)
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")

        dispatcher.scheduler.advanceTimeBy(POSITION_SAVE_INTERVAL_MS + 100)
        dispatcher.scheduler.runCurrent()

        assertThat(episodeDao.state.value.find { it.id == "ep1" }?.positionMs).isEqualTo(0L)
        sut.release() // the save loop runs forever otherwise, hanging runTest's cleanup
    }

    @Test
    fun `auto-advancing to the next unplayed episode jumps past its podcast's configured intro`() = runTest(dispatcher) {
        val podcast = Podcast(
            id = "p1",
            title = "The Daily",
            author = "NYT",
            artworkUrl = null,
            feedUrl = "https://example.com/feed",
            skipFirstSeconds = 30,
        )
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val next = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(next.toEntity())
        queueDao.state.value = listOf(QueueItemEntity(episodeId = "ep2", position = 0))

        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        verify { player.setMediaItem(any(), 30_000L) }
        sut.release() // ep2's position-save loop is still running; runs forever otherwise
    }

    @Test
    fun `playback ends and advances once it reaches its podcast's configured outro`() = runTest(dispatcher) {
        // Regression coverage for "skip last" (Options tab): the player never actually reaches
        // Player.STATE_ENDED here -- reaching the configured point short of the real duration must
        // be treated exactly like a true end on its own, via the same position-save poll loop that
        // already runs every POSITION_SAVE_INTERVAL_MS.
        val podcast = Podcast(id = "p1", title = "The Daily", author = "NYT", artworkUrl = null, feedUrl = "https://example.com/feed")
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val next = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(next.toEntity())
        queueDao.state.value = listOf(QueueItemEntity(episodeId = "ep2", position = 0))

        // 570s into a 600s episode with a 30s configured outro -- exactly at the cutoff.
        val player = fakePlayer(positionMs = 570_000L, durationMs = 600_000L)
        val sut = controller(player)
        sut.startPlayback(
            Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L,
            episodeId = "ep1", podcastId = "p1", skipLastSeconds = 30,
        )

        dispatcher.scheduler.advanceTimeBy(POSITION_SAVE_INTERVAL_MS + 100)
        dispatcher.scheduler.runCurrent()

        // startPlayback for ep1, then again for the auto-advanced ep2 -- triggered by the outro
        // check, not a real STATE_ENDED.
        verify(exactly = 2) { player.setMediaItem(any(), any<Long>()) }
        sut.release() // ep2's position-save loop is still running; runs forever otherwise
    }

    @Test
    fun `startPlayback applies the given playback speed before the media item loads`() {
        val player = fakePlayer()
        val sut = controller(player)

        sut.startPlayback(
            Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L,
            episodeId = "ep1", playbackSpeed = 1.5f,
        )

        verify { player.setPlaybackParameters(PlaybackParameters(1.5f)) }
    }

    @Test
    fun `startPlayback defaults to 1x when no speed is given`() {
        val player = fakePlayer()
        val sut = controller(player)

        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L)

        verify { player.setPlaybackParameters(PlaybackParameters(1.0f)) }
    }

    @Test
    fun `auto-advancing to the next unplayed episode applies its podcast's playback speed`() = runTest(dispatcher) {
        val podcast = Podcast(
            id = "p1",
            title = "The Daily",
            author = "NYT",
            artworkUrl = null,
            feedUrl = "https://example.com/feed",
            playbackSpeed = 2.0f,
        )
        podcastDao.state.value = listOf(podcast.toEntity(subscribedAtEpochMillis = 0))
        val next = Episode(
            id = "ep2",
            podcastId = "p1",
            title = "Episode 2",
            audioUrl = "https://example.com/ep2.mp3",
            publishedAtEpochMillis = null,
            durationSeconds = 600,
        )
        episodeDao.state.value = listOf(next.toEntity())
        queueDao.state.value = listOf(QueueItemEntity(episodeId = "ep2", position = 0))

        val player = fakePlayer()
        val sut = controller(player)
        sut.startPlayback(Uri.parse("https://example.com/ep1.mp3"), "Ep1", "Podcast", null, 0L, episodeId = "ep1")

        sut.onPlayerPlaybackStateChanged(Player.STATE_ENDED)
        dispatcher.scheduler.runCurrent()

        verify { player.setPlaybackParameters(PlaybackParameters(2.0f)) }
        sut.release() // ep2's position-save loop is still running; runs forever otherwise
    }

    // -- Sleep timer (minutes) ---------------------------------------------------------------

    private val minuteMs = 60_000L

    @Test
    fun `sleep timer pauses playback once the minutes elapse`() {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startSleepTimer(5)

        dispatcher.scheduler.advanceTimeBy(5 * minuteMs - 1)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 0) { player.pause() }

        dispatcher.scheduler.advanceTimeBy(2)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 1) { player.pause() }
        sut.release()
    }

    @Test
    fun `starting the sleep timer again restarts the countdown with the same value`() {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startSleepTimer(5)
        dispatcher.scheduler.advanceTimeBy(4 * minuteMs)
        sut.startSleepTimer(5)

        dispatcher.scheduler.advanceTimeBy(2 * minuteMs)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 0) { player.pause() }

        dispatcher.scheduler.advanceTimeBy(3 * minuteMs + 1)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 1) { player.pause() }
        sut.release()
    }

    @Test
    fun `sleep timer set to zero cancels a running timer`() {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startSleepTimer(5)
        sut.startSleepTimer(0)

        dispatcher.scheduler.advanceTimeBy(10 * minuteMs)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 0) { player.pause() }
        sut.release()
    }

    @Test
    fun `arming sleep at end of episode cancels the minutes timer`() {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startSleepTimer(5)
        sut.armSleepAtEndOfEpisode()

        dispatcher.scheduler.advanceTimeBy(10 * minuteMs)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 0) { player.pause() }
        sut.release()
    }

    @Test
    fun `sleep timer keeps running when new media starts playing`() {
        val player = fakePlayer()
        val sut = controller(player)
        sut.startSleepTimer(5)
        sut.startPlayback(Uri.parse("https://example.com/stream"), "KFAN FM", "Sports", null, 0L, stationId = "kfan")

        dispatcher.scheduler.advanceTimeBy(5 * minuteMs + 1)
        dispatcher.scheduler.runCurrent()
        verify(exactly = 1) { player.pause() }
        sut.release()
    }

    @Test
    fun `sleep timer publishes its end time and clears it when it fires`() {
        var published: PlaybackStateCompat? = null
        var clock = 1_000L
        val sut = controller(fakePlayer(), onPlaybackStateChanged = { published = it }, nowMs = { clock })

        sut.startSleepTimer(5)
        assertEquals(1_000L + 5 * minuteMs, SleepTimerExtras.fromBundle(published?.extras)?.endsAtMs)

        clock += 5 * minuteMs
        dispatcher.scheduler.advanceTimeBy(5 * minuteMs + 1)
        dispatcher.scheduler.runCurrent()
        assertNull(SleepTimerExtras.fromBundle(published?.extras))
        sut.release()
    }

    @Test
    fun `cancelling the sleep timer clears the published countdown`() {
        var published: PlaybackStateCompat? = null
        val sut = controller(fakePlayer(), onPlaybackStateChanged = { published = it })
        sut.startSleepTimer(5)
        sut.startSleepTimer(0)
        assertNull(SleepTimerExtras.fromBundle(published?.extras))
        sut.release()
    }

    @Test
    fun `arming end of episode is published`() {
        var published: PlaybackStateCompat? = null
        val sut = controller(fakePlayer(), onPlaybackStateChanged = { published = it })
        sut.armSleepAtEndOfEpisode()
        assertEquals(SleepTimerState(null, true), SleepTimerExtras.fromBundle(published?.extras))
        sut.release()
    }

    @Test
    fun `remaining sleep time formats as minutes and seconds, rounding up`() {
        assertEquals("4:32", SleepTimerExtras.formatRemaining(4 * minuteMs + 32_000))
        assertEquals("0:01", SleepTimerExtras.formatRemaining(1))
        assertEquals("1:04:32", SleepTimerExtras.formatRemaining(64 * minuteMs + 32_000))
        assertEquals("0:00", SleepTimerExtras.formatRemaining(-5))
    }
}
