package com.easyradio.core.database

import com.easyradio.core.model.Podcast
import com.easyradio.core.network.podcast.ItunesPodcastDto
import com.easyradio.core.network.podcast.ItunesSearchApi
import com.easyradio.core.network.podcast.ItunesSearchResponseDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Test

private class FakeItunesSearchApi(
    private val result: ItunesSearchResponseDto = ItunesSearchResponseDto(),
    private val error: Throwable? = null,
) : ItunesSearchApi {
    var lastTerm: String? = null

    override suspend fun searchPodcasts(term: String, media: String, limit: Int): ItunesSearchResponseDto {
        lastTerm = term
        error?.let { throw it }
        return result
    }
}

private class FakePodcastDao : PodcastDao {
    val state = MutableStateFlow<List<PodcastEntity>>(emptyList())

    override fun observeAll() = state.map { it.sortedByDescending { p -> p.subscribedAtEpochMillis } }

    override suspend fun upsert(podcast: PodcastEntity) {
        state.update { list -> list.filterNot { it.id == podcast.id } + podcast }
    }

    override suspend fun delete(id: String) {
        state.update { list -> list.filterNot { it.id == id } }
    }

    override suspend fun setPreset(id: String, isPreset: Boolean) {
        state.update { list -> list.map { if (it.id == id) it.copy(isPreset = isPreset) else it } }
    }

    override suspend fun updateLastPlayed(id: String, timestamp: Long) {
        state.update { list -> list.map { if (it.id == id) it.copy(lastPlayedAtEpochMillis = timestamp) else it } }
    }

    override suspend fun setNotifyNewEpisodes(id: String, enabled: Boolean) {
        state.update { list -> list.map { if (it.id == id) it.copy(notifyNewEpisodes = enabled) else it } }
    }

    override suspend fun setAutoDownloadNewEpisodes(id: String, enabled: Boolean) {
        state.update { list -> list.map { if (it.id == id) it.copy(autoDownloadNewEpisodes = enabled) else it } }
    }

    override suspend fun setSkipFirstSeconds(id: String, seconds: Int) {
        state.update { list -> list.map { if (it.id == id) it.copy(skipFirstSeconds = seconds) else it } }
    }

    override suspend fun setSkipLastSeconds(id: String, seconds: Int) {
        state.update { list -> list.map { if (it.id == id) it.copy(skipLastSeconds = seconds) else it } }
    }

    override suspend fun setPlaybackSpeed(id: String, speed: Float) {
        state.update { list -> list.map { if (it.id == id) it.copy(playbackSpeed = speed) else it } }
    }
}

private class FakeEpisodeDao : EpisodeDao {
    // positionMs/localFilePath deliberately live IN the same entity as everything else here
    // (matching a real Room row) rather than in a separate shadow map -- a separate map is what
    // let a real bug (a blanket upsertAll REPLACE silently wiping positionMs on every feed
    // re-sync) pass every existing test undetected, since the map was never touched by upserts.
    val state = MutableStateFlow<List<EpisodeEntity>>(emptyList())

    override fun observeByPodcast(podcastId: String) = state.map { list -> list.filter { it.podcastId == podcastId } }

    override suspend fun insertIgnore(episodes: List<EpisodeEntity>) {
        state.update { list ->
            val existingIds = list.map { it.id }.toSet()
            list + episodes.filterNot { it.id in existingIds }
        }
    }

    override suspend fun updateMetadata(updates: List<EpisodeMetadata>) {
        val byId = updates.associateBy { it.id }
        state.update { list ->
            list.map { entity ->
                val update = byId[entity.id] ?: return@map entity
                entity.copy(
                    podcastId = update.podcastId,
                    title = update.title,
                    audioUrl = update.audioUrl,
                    publishedAtEpochMillis = update.publishedAtEpochMillis,
                    durationSeconds = update.durationSeconds,
                    description = update.description,
                    chaptersUrl = update.chaptersUrl,
                    transcriptUrl = update.transcriptUrl,
                    transcriptType = update.transcriptType,
                )
            }
        }
    }

    override suspend fun updatePosition(episodeId: String, positionMs: Long) {
        state.update { list -> list.map { if (it.id == episodeId) it.copy(positionMs = positionMs) else it } }
    }

    override suspend fun getPosition(episodeId: String): Long? = state.value.find { it.id == episodeId }?.positionMs

    override suspend fun updateLocalFilePath(episodeId: String, localFilePath: String?) {
        state.update { list -> list.map { if (it.id == episodeId) it.copy(localFilePath = localFilePath) else it } }
    }

    override suspend fun getByIds(ids: List<String>): List<EpisodeEntity> =
        state.value.filter { it.id in ids }

    override fun observeDownloaded() = state.map { list -> list.filter { it.localFilePath != null } }

    override fun observeAll() = state

    override suspend fun setStarred(episodeId: String, starred: Boolean) {
        state.update { list -> list.map { if (it.id == episodeId) it.copy(isStarred = starred) else it } }
    }

    override fun observeStarred() = state.map { list -> list.filter { it.isStarred } }
}

private class FakeBookmarkDao : BookmarkDao {
    val state = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    override suspend fun insert(bookmark: BookmarkEntity) {
        state.update { list -> list.filterNot { it.id == bookmark.id } + bookmark }
    }
    override fun observeForEpisode(episodeId: String) = state.map { list -> list.filter { it.episodeId == episodeId } }
    override suspend fun delete(id: String) {
        state.update { list -> list.filterNot { it.id == id } }
    }
}

private class FakeSmartPlaylistDao : SmartPlaylistDao {
    val state = MutableStateFlow<List<SmartPlaylistEntity>>(emptyList())
    override suspend fun upsert(playlist: SmartPlaylistEntity) {
        state.update { list -> list.filterNot { it.id == playlist.id } + playlist }
    }
    override fun observeAll() = state.map { it.sortedBy { p -> p.createdAtEpochMillis } }
    override suspend fun delete(id: String) {
        state.update { list -> list.filterNot { it.id == id } }
    }
}

private class FakeQueueDao : QueueDao {
    val state = MutableStateFlow<List<QueueItemEntity>>(emptyList())

    override fun observeAll() = state.map { it.sortedBy { item -> item.position } }

    override suspend fun upsert(item: QueueItemEntity) {
        state.update { list -> list.filterNot { it.episodeId == item.episodeId } + item }
    }

    override suspend fun upsertAll(items: List<QueueItemEntity>) {
        val ids = items.map { it.episodeId }.toSet()
        state.update { list -> list.filterNot { it.episodeId in ids } + items }
    }

    override suspend fun remove(episodeId: String) {
        state.update { list -> list.filterNot { it.episodeId == episodeId } }
    }

    override suspend fun maxPosition(): Int = state.value.maxOfOrNull { it.position } ?: -1
}

class PodcastRepositoryTest {

    private val testPodcast = Podcast(
        id = "https://example.com/feed.xml",
        title = "Test Show",
        author = "Author",
        artworkUrl = null,
        feedUrl = "https://example.com/feed.xml",
    )

    private val feedXml = """
        <rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" version="2.0">
          <channel>
            <item>
              <title>Episode One</title>
              <guid>guid-1</guid>
              <enclosure url="https://example.com/ep1.mp3"/>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun `search delegates to the api and maps valid results`() = runTest {
        val dto = ItunesPodcastDto(collectionName = "Found Show", feedUrl = "https://example.com/found.xml")
        val api = FakeItunesSearchApi(result = ItunesSearchResponseDto(results = listOf(dto)))
        val repository = PodcastRepository(api, { "" }, FakePodcastDao(), FakeEpisodeDao())

        val results = repository.search("found")

        assertThat(api.lastTerm).isEqualTo("found")
        assertThat(results).hasSize(1)
        assertThat(results.first().title).isEqualTo("Found Show")
    }

    @Test
    fun `search removes duplicate results with the same feed url`() = runTest {
        val dto = ItunesPodcastDto(collectionName = "Planet Money", feedUrl = "https://feeds.npr.org/510289/podcast.xml")
        val api = FakeItunesSearchApi(result = ItunesSearchResponseDto(results = listOf(dto, dto)))
        val repository = PodcastRepository(api, { "" }, FakePodcastDao(), FakeEpisodeDao())

        val results = repository.search("planet money")

        assertThat(results).hasSize(1)
    }

    @Test
    fun `search returns an empty list for a blank query without calling the api`() = runTest {
        val api = FakeItunesSearchApi()
        val repository = PodcastRepository(api, { "" }, FakePodcastDao(), FakeEpisodeDao())

        assertThat(repository.search("   ")).isEmpty()
        assertThat(api.lastTerm).isNull()
    }

    @Test
    fun `search returns an empty list instead of throwing when the api fails`() = runTest {
        val api = FakeItunesSearchApi(error = java.io.IOException("network down"))
        val repository = PodcastRepository(api, { "" }, FakePodcastDao(), FakeEpisodeDao())

        assertThat(repository.search("test")).isEmpty()
    }

    private fun found(vararg titles: String) = ItunesSearchResponseDto(
        results = titles.map { ItunesPodcastDto(collectionName = it, feedUrl = "https://example.com/$it.xml") },
    )

    private fun repositoryWith(apple: ItunesSearchApi, selfHosted: ItunesSearchApi?) =
        PodcastRepository(apple, { "" }, FakePodcastDao(), FakeEpisodeDao(), selfHostedApi = selfHosted)

    @Test
    fun `search uses the self-hosted server and keeps its order`() = runTest {
        val apple = FakeItunesSearchApi(result = found("apple"))
        val server = FakeItunesSearchApi(result = found("companion", "michael"))

        val results = repositoryWith(apple, server).search("michael")

        assertThat(results.map { it.title }).containsExactly("companion", "michael").inOrder()
        assertThat(apple.lastTerm).isNull()
    }

    @Test
    fun `search falls back to apple when the self-hosted server fails`() = runTest {
        val apple = FakeItunesSearchApi(result = found("apple"))
        val server = FakeItunesSearchApi(error = java.io.IOException("unreachable"))

        val results = repositoryWith(apple, server).search("show")

        assertThat(results.map { it.title }).containsExactly("apple")
    }

    @Test
    fun `search falls back to apple when the self-hosted server finds nothing`() = runTest {
        val apple = FakeItunesSearchApi(result = found("brand-new"))

        val results = repositoryWith(apple, FakeItunesSearchApi()).search("brand-new")

        assertThat(results.map { it.title }).containsExactly("brand-new")
    }

    @Test
    fun `search does not fall back to apple when the search is cancelled`() = runTest {
        val apple = FakeItunesSearchApi(result = found("apple"))
        val server = FakeItunesSearchApi(error = kotlin.coroutines.cancellation.CancellationException("typed again"))

        val outcome = runCatching { repositoryWith(apple, server).search("show") }

        assertThat(outcome.exceptionOrNull()).isInstanceOf(kotlin.coroutines.cancellation.CancellationException::class.java)
        assertThat(apple.lastTerm).isNull()
    }

    @Test
    fun `subscribe stores the podcast and fetches its episodes`() = runTest {
        val podcastDao = FakePodcastDao()
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, episodeDao)

        repository.subscribe(testPodcast)

        assertThat(repository.subscribedPodcasts().first()).hasSize(1)
        assertThat(episodeDao.state.value).hasSize(1)
        assertThat(episodeDao.state.value.first().title).isEqualTo("Episode One")
    }

    @Test
    fun `unsubscribe removes the podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        repository.unsubscribe(testPodcast.id)

        assertThat(repository.subscribedPodcasts().first()).isEmpty()
    }

    @Test
    fun `a freshly-subscribed podcast defaults to no new-episode notifications or auto-download`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())

        repository.subscribe(testPodcast)

        val subscribed = repository.subscribedPodcasts().first().first()
        assertThat(subscribed.notifyNewEpisodes).isFalse()
        assertThat(subscribed.autoDownloadNewEpisodes).isFalse()
    }

    @Test
    fun `setNotifyNewEpisodes and setAutoDownloadNewEpisodes persist independently per podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        repository.setNotifyNewEpisodes(testPodcast.id, true)
        repository.setAutoDownloadNewEpisodes(testPodcast.id, true)

        val subscribed = repository.subscribedPodcasts().first().first()
        assertThat(subscribed.notifyNewEpisodes).isTrue()
        assertThat(subscribed.autoDownloadNewEpisodes).isTrue()
    }

    @Test
    fun `setSkipFirstSeconds and setSkipLastSeconds persist independently per podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        repository.setSkipFirstSeconds(testPodcast.id, 30)
        repository.setSkipLastSeconds(testPodcast.id, 15)

        val subscribed = repository.subscribedPodcasts().first().first()
        assertThat(subscribed.skipFirstSeconds).isEqualTo(30)
        assertThat(subscribed.skipLastSeconds).isEqualTo(15)
    }

    @Test
    fun `setPlaybackSpeed persists per podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        repository.setPlaybackSpeed(testPodcast.id, 1.5f)

        val subscribed = repository.subscribedPodcasts().first().first()
        assertThat(subscribed.playbackSpeed).isEqualTo(1.5f)
    }

    @Test
    fun `setStarred persists and starredEpisodes reflects it`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)
        val episodeId = repository.episodesFor(testPodcast.id).first().first().id

        repository.setStarred(episodeId, true)

        val starred = repository.starredEpisodes().first()
        assertThat(starred).hasSize(1)
        assertThat(starred.first().id).isEqualTo(episodeId)
        assertThat(repository.episodesFor(testPodcast.id).first().first().isStarred).isTrue()
    }

    @Test
    fun `unstarring removes the episode from starredEpisodes`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)
        val episodeId = repository.episodesFor(testPodcast.id).first().first().id
        repository.setStarred(episodeId, true)

        repository.setStarred(episodeId, false)

        assertThat(repository.starredEpisodes().first()).isEmpty()
    }

    @Test
    fun `addBookmark persists and bookmarksFor reflects it, deleteBookmark removes it`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val bookmarkDao = FakeBookmarkDao()
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { feedXml },
            podcastDao = FakePodcastDao(),
            episodeDao = episodeDao,
            bookmarkDao = bookmarkDao,
        )
        repository.refreshEpisodes(testPodcast)
        val episodeId = repository.episodesFor(testPodcast.id).first().first().id

        repository.addBookmark(episodeId, positionMs = 90_000L, note = "Great point here")

        val bookmarks = repository.bookmarksFor(episodeId).first()
        assertThat(bookmarks).hasSize(1)
        assertThat(bookmarks.first().positionMs).isEqualTo(90_000L)
        assertThat(bookmarks.first().note).isEqualTo("Great point here")

        repository.deleteBookmark(bookmarks.first().id)

        assertThat(repository.bookmarksFor(episodeId).first()).isEmpty()
    }

    @Test
    fun `createSmartPlaylist persists its rules and smartPlaylists reflects it`() = runTest {
        val smartPlaylistDao = FakeSmartPlaylistDao()
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = FakeEpisodeDao(),
            smartPlaylistDao = smartPlaylistDao,
        )

        repository.createSmartPlaylist(
            name = "Downloaded Favorites",
            podcastIds = setOf("p1", "p2"),
            status = com.easyradio.core.model.SmartPlaylistStatus.IN_PROGRESS,
            downloadedOnly = true,
            starredOnly = true,
        )

        val playlists = repository.smartPlaylists().first()
        assertThat(playlists).hasSize(1)
        val playlist = playlists.first()
        assertThat(playlist.name).isEqualTo("Downloaded Favorites")
        assertThat(playlist.podcastIds).containsExactly("p1", "p2")
        assertThat(playlist.status).isEqualTo(com.easyradio.core.model.SmartPlaylistStatus.IN_PROGRESS)
        assertThat(playlist.downloadedOnly).isTrue()
        assertThat(playlist.starredOnly).isTrue()
    }

    @Test
    fun `deleteSmartPlaylist removes it from smartPlaylists`() = runTest {
        val smartPlaylistDao = FakeSmartPlaylistDao()
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = FakeEpisodeDao(),
            smartPlaylistDao = smartPlaylistDao,
        )
        repository.createSmartPlaylist(name = "Unplayed")
        val playlistId = repository.smartPlaylists().first().first().id

        repository.deleteSmartPlaylist(playlistId)

        assertThat(repository.smartPlaylists().first()).isEmpty()
    }

    @Test
    fun `episodesFor reflects episodes stored for that podcast`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), episodeDao)

        repository.refreshEpisodes(testPodcast)

        val episodes = repository.episodesFor(testPodcast.id).first()
        assertThat(episodes).hasSize(1)
        assertThat(episodes.first().podcastId).isEqualTo(testPodcast.id)
    }

    private fun feedXmlWithEpisodes(count: Int): String {
        val items = (1..count).joinToString("\n") { i ->
            val pubDate = java.time.ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, java.time.ZoneOffset.UTC)
                .plusDays(i.toLong())
                .format(java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            """
            <item>
              <title>Episode $i</title>
              <guid>guid-$i</guid>
              <enclosure url="https://example.com/ep$i.mp3"/>
              <pubDate>$pubDate</pubDate>
            </item>
            """.trimIndent()
        }
        return """
            <rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" version="2.0">
              <channel>
                $items
              </channel>
            </rss>
        """.trimIndent()
    }

    @Test
    fun `refreshEpisodes stores only the EPISODE_PAGE_SIZE most recent episodes when the feed has more`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXmlWithEpisodes(60) }, FakePodcastDao(), episodeDao)

        repository.refreshEpisodes(testPodcast)

        val storedTitles = episodeDao.state.value.map { it.title }.toSet()
        assertThat(storedTitles).hasSize(PodcastRepository.EPISODE_PAGE_SIZE)
        // Higher episode numbers have later pubDates, so the newest 50 are episodes 60..11.
        assertThat(storedTitles).containsAtLeastElementsIn((11..60).map { "Episode $it" })
    }

    @Test
    fun `loadMoreEpisodes loads the next page and reports no more remain when the feed is exhausted`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXmlWithEpisodes(60) }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)

        val hasMore = repository.loadMoreEpisodes(testPodcast)

        assertThat(episodeDao.state.value).hasSize(60)
        assertThat(hasMore).isFalse()
    }

    @Test
    fun `loadMoreEpisodes reports more remain when the feed has beyond two pages`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXmlWithEpisodes(120) }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)

        val hasMore = repository.loadMoreEpisodes(testPodcast)

        assertThat(episodeDao.state.value).hasSize(2 * PodcastRepository.EPISODE_PAGE_SIZE)
        assertThat(hasMore).isTrue()
    }

    @Test
    fun `loadMoreEpisodes reuses the parsed feed from refreshEpisodes instead of re-fetching`() = runTest {
        val episodeDao = FakeEpisodeDao()
        var fetchCount = 0
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { fetchCount++; feedXmlWithEpisodes(120) },
            FakePodcastDao(),
            episodeDao,
        )
        repository.refreshEpisodes(testPodcast)
        assertThat(fetchCount).isEqualTo(1)

        repository.loadMoreEpisodes(testPodcast)

        assertThat(fetchCount).isEqualTo(1)
        assertThat(episodeDao.state.value).hasSize(2 * PodcastRepository.EPISODE_PAGE_SIZE)
    }

    @Test
    fun `loadMoreEpisodes preserves an already-saved position for an episode re-synced from the feed`() = runTest {
        // Regression test: re-syncing an already-stored episode (e.g. via pagination) must
        // refresh its feed-sourced fields without resetting positionMs/localFilePath back to
        // their feed-parsed defaults -- a full-row REPLACE upsert here previously wiped every
        // in-progress episode's saved position back to 0 on every re-sync.
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXmlWithEpisodes(120) }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)
        val inProgressEpisodeId = episodeDao.state.value.first().id
        repository.savePosition(inProgressEpisodeId, 45_000L)

        repository.loadMoreEpisodes(testPodcast)

        assertThat(repository.lastPosition(inProgressEpisodeId)).isEqualTo(45_000L)
    }

    @Test
    fun `refreshEpisodes discards the previous cache so a re-subscribe fetches fresh data`() = runTest {
        val episodeDao = FakeEpisodeDao()
        var fetchCount = 0
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { fetchCount++; feedXmlWithEpisodes(60) },
            FakePodcastDao(),
            episodeDao,
        )
        repository.refreshEpisodes(testPodcast)

        repository.refreshEpisodes(testPodcast)

        assertThat(fetchCount).isEqualTo(2)
    }

    @Test
    fun `loadMoreEpisodes signals retry rather than exhausted when the feed fetch fails`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { throw java.io.IOException("network down") },
            FakePodcastDao(),
            episodeDao,
        )

        val hasMore = repository.loadMoreEpisodes(testPodcast)

        assertThat(hasMore).isTrue()
        assertThat(episodeDao.state.value).isEmpty()
    }

    @Test
    fun `ensureEpisodesLoaded fetches episodes for a podcast that hasn't been subscribed`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, episodeDao)

        repository.ensureEpisodesLoaded(testPodcast)

        assertThat(podcastDao.state.value).isEmpty()
        assertThat(episodeDao.state.value).hasSize(1)
        assertThat(episodeDao.state.value.first().title).isEqualTo("Episode One")
    }

    @Test
    fun `ensureEpisodesLoaded does not re-fetch when episodes are already stored`() = runTest {
        val episodeDao = FakeEpisodeDao()
        var fetchCount = 0
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { fetchCount++; feedXml },
            FakePodcastDao(),
            episodeDao,
        )
        repository.refreshEpisodes(testPodcast)
        assertThat(fetchCount).isEqualTo(1)

        repository.ensureEpisodesLoaded(testPodcast)

        assertThat(fetchCount).isEqualTo(1)
    }

    @Test
    fun `checkForNewEpisodes returns only episodes published since the last check`() = runTest {
        val episodeDao = FakeEpisodeDao()
        var feed = feedXml
        val repository = PodcastRepository(FakeItunesSearchApi(), { feed }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)

        // Same guid-1 episode as feedXml, plus a genuinely new guid-2 episode.
        feed = """
            <rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd" version="2.0">
              <channel>
                <item>
                  <title>Episode One</title>
                  <guid>guid-1</guid>
                  <enclosure url="https://example.com/ep1.mp3"/>
                </item>
                <item>
                  <title>Episode Two</title>
                  <guid>guid-2</guid>
                  <enclosure url="https://example.com/ep2.mp3"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val newEpisodes = repository.checkForNewEpisodes(testPodcast)

        assertThat(newEpisodes.map { it.title }).containsExactly("Episode Two")
    }

    @Test
    fun `checkForNewEpisodes returns an empty list when nothing new was published`() = runTest {
        val episodeDao = FakeEpisodeDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), episodeDao)
        repository.refreshEpisodes(testPodcast)

        val newEpisodes = repository.checkForNewEpisodes(testPodcast)

        assertThat(newEpisodes).isEmpty()
    }

    @Test
    fun `checkForNewEpisodes returns an empty list when the fetch fails`() = runTest {
        val episodeDao = FakeEpisodeDao()
        var shouldFail = false
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { if (shouldFail) throw java.io.IOException("network down") else feedXml },
            FakePodcastDao(),
            episodeDao,
        )
        repository.refreshEpisodes(testPodcast)
        shouldFail = true

        val newEpisodes = repository.checkForNewEpisodes(testPodcast)

        assertThat(newEpisodes).isEmpty()
    }

    @Test
    fun `exportOpml serializes every subscribed podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        val opml = repository.exportOpml()

        assertThat(opml).contains(testPodcast.feedUrl)
        assertThat(opml).contains(testPodcast.title)
    }

    @Test
    fun `importOpml subscribes to every new feed and skips already-subscribed ones`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)
        val opml = """
            <opml version="1.0">
              <body>
                <outline text="${testPodcast.title}" xmlUrl="${testPodcast.feedUrl}"/>
                <outline text="New Show" xmlUrl="https://example.com/new-feed.xml"/>
              </body>
            </opml>
        """.trimIndent()

        val imported = repository.importOpml(opml)

        assertThat(imported).isEqualTo(1)
        val subscribed = repository.subscribedPodcasts().first()
        assertThat(subscribed.map { it.feedUrl }).containsExactly(testPodcast.feedUrl, "https://example.com/new-feed.xml")
    }

    @Test
    fun `re-importing a previously exported OPML after unsubscribing re-adds that podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)
        val exported = repository.exportOpml()
        repository.unsubscribe(testPodcast.id)
        assertThat(repository.subscribedPodcasts().first()).isEmpty()

        val imported = repository.importOpml(exported)

        assertThat(imported).isEqualTo(1)
        assertThat(repository.subscribedPodcasts().first().map { it.feedUrl }).containsExactly(testPodcast.feedUrl)
    }

    @Test
    fun `loadChapters fetches and parses the episode's chapters json`() = runTest {
        val chaptersJson = """{"chapters":[{"startTime":0,"title":"Intro"}]}"""
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null, chaptersUrl = "https://example.com/chapters.json",
        )
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { url -> if (url == episode.chaptersUrl) chaptersJson else feedXml },
            FakePodcastDao(),
            FakeEpisodeDao(),
        )

        val chapters = repository.loadChapters(episode)

        assertThat(chapters).hasSize(1)
        assertThat(chapters.first().title).isEqualTo("Intro")
    }

    @Test
    fun `loadChapters returns an empty list when the episode has no chapters url`() = runTest {
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null,
        )
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), FakeEpisodeDao())

        assertThat(repository.loadChapters(episode)).isEmpty()
    }

    @Test
    fun `loadChapters returns an empty list when the fetch fails`() = runTest {
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null, chaptersUrl = "https://example.com/chapters.json",
        )
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { throw java.io.IOException("network down") },
            FakePodcastDao(),
            FakeEpisodeDao(),
        )

        assertThat(repository.loadChapters(episode)).isEmpty()
    }

    @Test
    fun `loadTranscript fetches and converts the episode's transcript document`() = runTest {
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null,
            transcriptUrl = "https://example.com/transcript.txt", transcriptType = "text/plain",
        )
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { url -> if (url == episode.transcriptUrl) "Hello and welcome." else feedXml },
            FakePodcastDao(),
            FakeEpisodeDao(),
        )

        assertThat(repository.loadTranscript(episode)).isEqualTo("Hello and welcome.")
    }

    @Test
    fun `loadTranscript returns null when the episode has no transcript url`() = runTest {
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null,
        )
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, FakePodcastDao(), FakeEpisodeDao())

        assertThat(repository.loadTranscript(episode)).isNull()
    }

    @Test
    fun `loadTranscript returns null when the fetch fails`() = runTest {
        val episode = com.easyradio.core.model.Episode(
            id = "ep-1", podcastId = "podcast-1", title = "Episode", audioUrl = "https://example.com/ep.mp3",
            publishedAtEpochMillis = null, durationSeconds = null,
            transcriptUrl = "https://example.com/transcript.txt", transcriptType = "text/plain",
        )
        val repository = PodcastRepository(
            FakeItunesSearchApi(),
            { throw java.io.IOException("network down") },
            FakePodcastDao(),
            FakeEpisodeDao(),
        )

        assertThat(repository.loadTranscript(episode)).isNull()
    }

    @Test
    fun `markPlayed sets lastPlayedAtEpochMillis on the subscribed podcast`() = runTest {
        val podcastDao = FakePodcastDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { feedXml }, podcastDao, FakeEpisodeDao())
        repository.subscribe(testPodcast)

        repository.markPlayed(testPodcast.id)

        val stored = repository.subscribedPodcasts().first().first { it.id == testPodcast.id }
        assertThat(stored.lastPlayedAtEpochMillis).isNotNull()
    }

    @Test
    fun `savePosition then lastPosition returns the saved value`() = runTest {
        // savePosition is only ever called for an episode that's already stored (you can only be
        // playing something already in the episode list), matching a real UPDATE ... WHERE id
        // being a no-op against a nonexistent row -- seed one here rather than calling
        // savePosition against an id with no backing row.
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(
                id = "ep-1", podcastId = "p1", title = "Ep 1", audioUrl = "https://example.com/ep1.mp3",
                publishedAtEpochMillis = null, durationSeconds = null, description = "",
            ),
        )
        val repository = PodcastRepository(FakeItunesSearchApi(), { "" }, FakePodcastDao(), episodeDao)

        repository.savePosition("ep-1", 45_000L)

        assertThat(repository.lastPosition("ep-1")).isEqualTo(45_000L)
    }

    @Test
    fun `downloadEpisode saves the local file path when the download succeeds`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(
                id = "ep-1", podcastId = "p1", title = "Ep 1", audioUrl = "https://example.com/ep1.mp3",
                publishedAtEpochMillis = null, durationSeconds = null, description = "",
            ),
        )
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = episodeDao,
            downloadFile = { _, _, _ -> "/local/path/ep1.audio" },
        )
        val episode = episodeDao.state.value.first().toEpisode()

        val result = repository.downloadEpisode(episode)

        assertThat(result).isTrue()
        assertThat(episodeDao.state.value.first().localFilePath).isEqualTo("/local/path/ep1.audio")
    }

    @Test
    fun `downloadEpisode returns false and does not update on failure`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(
                id = "ep-1", podcastId = "p1", title = "Ep 1", audioUrl = "https://example.com/ep1.mp3",
                publishedAtEpochMillis = null, durationSeconds = null, description = "",
            ),
        )
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = episodeDao,
            downloadFile = { _, _, _ -> null },
        )
        val episode = episodeDao.state.value.first().toEpisode()

        val result = repository.downloadEpisode(episode)

        assertThat(result).isFalse()
        assertThat(episodeDao.state.value.first().localFilePath).isNull()
    }

    @Test
    fun `downloadEpisode forwards download progress to the caller`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(
                id = "ep-1", podcastId = "p1", title = "Ep 1", audioUrl = "https://example.com/ep1.mp3",
                publishedAtEpochMillis = null, durationSeconds = null, description = "",
            ),
        )
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = episodeDao,
            downloadFile = { _, _, onProgress ->
                onProgress(0.5f)
                onProgress(1f)
                "/local/path/ep1.audio"
            },
        )
        val episode = episodeDao.state.value.first().toEpisode()
        val reported = mutableListOf<Float>()

        repository.downloadEpisode(episode, onProgress = { reported.add(it) })

        assertThat(reported).containsExactly(0.5f, 1f).inOrder()
    }

    @Test
    fun `deleteDownload clears the local file path and deletes the file`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(
                id = "ep-1", podcastId = "p1", title = "Ep 1", audioUrl = "https://example.com/ep1.mp3",
                publishedAtEpochMillis = null, durationSeconds = null, description = "",
                localFilePath = "/local/path/ep1.audio",
            ),
        )
        var deletedPath: String? = null
        val repository = PodcastRepository(
            itunesApi = FakeItunesSearchApi(),
            fetchFeed = { "" },
            podcastDao = FakePodcastDao(),
            episodeDao = episodeDao,
            deleteFile = { deletedPath = it },
        )
        val episode = episodeDao.state.value.first().toEpisode()

        repository.deleteDownload(episode)

        assertThat(deletedPath).isEqualTo("/local/path/ep1.audio")
        assertThat(episodeDao.state.value.first().localFilePath).isNull()
    }

    @Test
    fun `enqueue adds the episode at the next position`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(id = "e1", podcastId = "p1", title = "E1", audioUrl = "https://example.com/e1.mp3", publishedAtEpochMillis = null, durationSeconds = null, description = ""),
            EpisodeEntity(id = "e2", podcastId = "p1", title = "E2", audioUrl = "https://example.com/e2.mp3", publishedAtEpochMillis = null, durationSeconds = null, description = ""),
        )
        val queueDao = FakeQueueDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { "" }, FakePodcastDao(), episodeDao, queueDao = queueDao)

        repository.enqueue(episodeDao.state.value[0].toEpisode())
        repository.enqueue(episodeDao.state.value[1].toEpisode())

        val queued = repository.queue().first()
        assertThat(queued.map { it.id }).containsExactly("e1", "e2").inOrder()
    }

    @Test
    fun `removeFromQueue removes the episode`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(id = "e1", podcastId = "p1", title = "E1", audioUrl = "https://example.com/e1.mp3", publishedAtEpochMillis = null, durationSeconds = null, description = ""),
        )
        val queueDao = FakeQueueDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { "" }, FakePodcastDao(), episodeDao, queueDao = queueDao)
        repository.enqueue(episodeDao.state.value[0].toEpisode())

        repository.removeFromQueue("e1")

        assertThat(repository.queue().first()).isEmpty()
    }

    @Test
    fun `reorderQueue changes playback order`() = runTest {
        val episodeDao = FakeEpisodeDao()
        episodeDao.state.value = listOf(
            EpisodeEntity(id = "e1", podcastId = "p1", title = "E1", audioUrl = "https://example.com/e1.mp3", publishedAtEpochMillis = null, durationSeconds = null, description = ""),
            EpisodeEntity(id = "e2", podcastId = "p1", title = "E2", audioUrl = "https://example.com/e2.mp3", publishedAtEpochMillis = null, durationSeconds = null, description = ""),
        )
        val queueDao = FakeQueueDao()
        val repository = PodcastRepository(FakeItunesSearchApi(), { "" }, FakePodcastDao(), episodeDao, queueDao = queueDao)
        repository.enqueue(episodeDao.state.value[0].toEpisode())
        repository.enqueue(episodeDao.state.value[1].toEpisode())

        repository.reorderQueue(listOf("e2", "e1"))

        val queued = repository.queue().first()
        assertThat(queued.map { it.id }).containsExactly("e2", "e1").inOrder()
    }

    @Test
    fun `lastPosition returns zero when nothing was saved`() = runTest {
        val repository = PodcastRepository(FakeItunesSearchApi(), { "" }, FakePodcastDao(), FakeEpisodeDao())

        assertThat(repository.lastPosition("unknown")).isEqualTo(0L)
    }
}
