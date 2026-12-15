package com.easyradio.app.ui

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.easyradio.app.formatDuration
import com.easyradio.app.ui.theme.LocalEasyRadioColors
import com.easyradio.core.database.PodcastRepository
import com.easyradio.core.media.IntroOutroSkip
import com.easyradio.core.model.Episode
import com.easyradio.core.model.Podcast
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PODCAST_SEARCH_DEBOUNCE_MS = 400L

private enum class PodcastScreenState { LIBRARY, EPISODES, EPISODE_DETAIL, QUEUE, DOWNLOADS }
private enum class PodcastDetailTab(val label: String) {
    EPISODES("Episodes"),
    DOWNLOADS("Downloads"),
    OPTIONS("Options"),
}

@Composable
fun PodcastsScreen(
    repository: PodcastRepository,
    onEpisodeSelected: (Podcast, Episode) -> Unit,
    initialPodcast: Podcast? = null,
    onInitialPodcastConsumed: () -> Unit = {},
    onExportOpml: () -> Unit = {},
    onImportOpml: () -> Unit = {},
    warnBeforeCellularDownloads: Boolean = false,
    isOnWifi: () -> Boolean = { true },
) {
    var screenState by remember { mutableStateOf(PodcastScreenState.LIBRARY) }
    var selectedPodcast by remember { mutableStateOf<Podcast?>(null) }
    var selectedEpisode by remember { mutableStateOf<Episode?>(null) }

    // selectedPodcast is a one-time snapshot from whenever the user navigated into this podcast,
    // not kept in sync afterward -- so looking a podcast up here instead, right before actually
    // starting playback, is what makes a Options-tab change (skip-first/last, etc.) take effect
    // immediately rather than only on the *next* visit to this podcast. Confirmed as a real,
    // user-visible bug while testing skip-first: changing it and immediately tapping play on the
    // same screen silently played with the setting from before the change.
    val subscribedForPlayback by remember(repository) { repository.subscribedPodcasts() }
        .collectAsState(initial = emptyList())
    fun liveOrSnapshot(podcast: Podcast): Podcast = subscribedForPlayback.find { it.id == podcast.id } ?: podcast

    LaunchedEffect(initialPodcast) {
        initialPodcast?.let {
            selectedPodcast = it
            screenState = PodcastScreenState.EPISODES
            onInitialPodcastConsumed()
        }
    }

    when (screenState) {
        PodcastScreenState.LIBRARY -> PodcastLibraryScreen(
            repository = repository,
            onPodcastSelected = { selectedPodcast = it; screenState = PodcastScreenState.EPISODES },
            onQueueClick = { screenState = PodcastScreenState.QUEUE },
            onDownloadsClick = { screenState = PodcastScreenState.DOWNLOADS },
            onExportOpml = onExportOpml,
            onImportOpml = onImportOpml,
        )
        PodcastScreenState.EPISODES -> selectedPodcast?.let { podcast ->
            EpisodeListScreen(
                repository = repository,
                podcast = podcast,
                onBack = { screenState = PodcastScreenState.LIBRARY },
                onEpisodeSelected = { episode -> onEpisodeSelected(liveOrSnapshot(podcast), episode) },
                onEpisodeClick = { episode ->
                    selectedEpisode = episode
                    screenState = PodcastScreenState.EPISODE_DETAIL
                },
                warnBeforeCellularDownloads = warnBeforeCellularDownloads,
                isOnWifi = isOnWifi,
            )
        }
        PodcastScreenState.EPISODE_DETAIL -> {
            val podcast = selectedPodcast
            val episode = selectedEpisode
            if (podcast != null && episode != null) {
                EpisodeDetailScreen(
                    repository = repository,
                    warnBeforeCellularDownloads = warnBeforeCellularDownloads,
                    isOnWifi = isOnWifi,
                    podcast = podcast,
                    episode = episode,
                    onBack = { screenState = PodcastScreenState.EPISODES },
                    onListen = { onEpisodeSelected(liveOrSnapshot(podcast), episode) },
                )
            }
        }
        PodcastScreenState.QUEUE -> QueueScreen(
            repository = repository,
            onBack = { screenState = PodcastScreenState.LIBRARY },
            onEpisodeSelected = { episode ->
                // Queue rows only carry Episode data; a full Podcast lookup by id isn't
                // wired yet, so we pass a minimal placeholder for the tagline. Playback
                // itself is unaffected since audioUrl comes from the episode.
                onEpisodeSelected(
                    Podcast(id = episode.podcastId, title = "", author = "", artworkUrl = null, feedUrl = "https://placeholder.invalid/"),
                    episode,
                )
            },
        )
        PodcastScreenState.DOWNLOADS -> DownloadsScreen(
            repository = repository,
            onBack = { screenState = PodcastScreenState.LIBRARY },
            onEpisodeSelected = onEpisodeSelected,
        )
    }
}

@Composable
private fun PodcastLibraryScreen(
    repository: PodcastRepository,
    onPodcastSelected: (Podcast) -> Unit,
    onQueueClick: () -> Unit,
    onDownloadsClick: () -> Unit,
    onExportOpml: () -> Unit,
    onImportOpml: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<Podcast>>(emptyList()) }
    val subscribed by remember(repository) { repository.subscribedPodcasts() }
        .collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(query) {
        if (query.isBlank()) {
            searchResults = emptyList()
            return@LaunchedEffect
        }
        delay(PODCAST_SEARCH_DEBOUNCE_MS)
        searchResults = repository.search(query)
    }

    var menuExpanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        ) {
            Text(
                text = "Podcasts",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Up Next") },
                        onClick = {
                            menuExpanded = false
                            onQueueClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Downloads") },
                        onClick = {
                            menuExpanded = false
                            onDownloadsClick()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Export subscriptions") },
                        onClick = {
                            menuExpanded = false
                            onExportOpml()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Import subscriptions") },
                        onClick = {
                            menuExpanded = false
                            onImportOpml()
                        },
                    )
                }
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search podcasts") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )

        val subscribedIds = subscribed.map { it.id }.toSet()

        if (query.isBlank()) {
            if (subscribed.isEmpty()) {
                Text(
                    text = "No podcasts yet. Search above to find shows to follow.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(12.dp),
            ) {
                items(subscribed, key = { it.id }) { podcast ->
                    PodcastGridTile(podcast = podcast, onClick = { onPodcastSelected(podcast) })
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                items(searchResults, key = { it.id }) { podcast ->
                    val isSubscribed = podcast.id in subscribedIds
                    PodcastRow(
                        podcast = podcast,
                        isSubscribed = isSubscribed,
                        onClick = { onPodcastSelected(podcast) },
                        onActionClick = {
                            scope.launch {
                                if (isSubscribed) repository.unsubscribe(podcast.id) else repository.subscribe(podcast)
                            }
                        },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                }
            }
        }
    }
}

@Composable
private fun PodcastGridTile(podcast: Podcast, onClick: () -> Unit) {
    val tints = LocalEasyRadioColors.current.avatarTints
    val tint = tints[podcast.id.hashCode().mod(tints.size)]

    Column(
        modifier = Modifier.padding(6.dp).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(
            imageUrl = podcast.artworkUrl,
            letter = podcast.title.firstOrNull()?.uppercase() ?: "?",
            tint = tint,
            cornerRadius = 12.dp,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        )
        Text(
            text = podcast.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun PodcastRow(
    podcast: Podcast,
    isSubscribed: Boolean,
    onClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val tints = LocalEasyRadioColors.current.avatarTints
    val tint = tints[podcast.id.hashCode().mod(tints.size)]

    ListItem(
        leadingContent = {
            Avatar(
                imageUrl = podcast.artworkUrl,
                letter = podcast.title.firstOrNull()?.uppercase() ?: "?",
                tint = tint,
                cornerRadius = 12.dp,
                modifier = Modifier.size(48.dp),
            )
        },
        headlineContent = { Text(podcast.title) },
        supportingContent = { Text(podcast.author) },
        trailingContent = {
            if (isSubscribed) {
                OutlinedButton(
                    onClick = onActionClick,
                    modifier = Modifier.width(130.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = Color.White,
                        contentColor = Color.Red,
                    ),
                    border = BorderStroke(1.dp, Color.Red),
                ) { Text("Unsubscribe") }
            } else {
                Button(onClick = onActionClick, modifier = Modifier.width(130.dp)) { Text("Subscribe") }
            }
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun EpisodeListScreen(
    repository: PodcastRepository,
    podcast: Podcast,
    onBack: () -> Unit,
    onEpisodeSelected: (Episode) -> Unit,
    onEpisodeClick: (Episode) -> Unit,
    warnBeforeCellularDownloads: Boolean = false,
    isOnWifi: () -> Boolean = { true },
) {
    val episodesRaw by remember(podcast.id) { repository.episodesFor(podcast.id) }
        .collectAsState(initial = emptyList())
    LaunchedEffect(podcast.id) { repository.ensureEpisodesLoaded(podcast) }
    var newestFirst by remember { mutableStateOf(true) }
    val episodes = if (newestFirst) episodesRaw else episodesRaw.asReversed()
    // Headers are only worth showing once there's more than one group -- a typical podcast with
    // a single season/year of episodes would otherwise get one noisy header above everything.
    val episodeGroups = remember(episodes) {
        val grouped = episodes.groupBy(::episodeGroupKey)
        if (grouped.size > 1) grouped.toList() else listOf(null to episodes)
    }
    val scope = rememberCoroutineScope()
    var downloadProgress by remember { mutableStateOf<Map<String, Float>>(emptyMap()) }
    var pendingCellularDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    var selectedTab by remember { mutableStateOf(PodcastDetailTab.EPISODES) }

    val episodeListState = rememberLazyListState()
    var hasMoreEpisodes by remember(podcast.id) { mutableStateOf(true) }
    var loadingMoreEpisodes by remember(podcast.id) { mutableStateOf(false) }
    // loadingMoreEpisodes is deliberately NOT read here: LaunchedEffect below restarts whenever
    // this key's value changes, so if the loading flag were part of it, setting it to true at the
    // start of a load would flip the key and cancel that same in-flight load before it finished,
    // leaving loadingMoreEpisodes stuck true and pagination permanently stalled.
    //
    // episodesRaw (not the locally-derived `episodes`) is read here deliberately: this
    // derivedStateOf's calculation lambda is created once (remember has no keys) and closures
    // over a plain local `val` capture its value at that first creation, which for `episodes`
    // was the empty placeholder list from before the Flow's first real emission -- so
    // episodes.size would silently stay 0 forever. episodesRaw is a delegated State read, so
    // referencing it here re-reads its live value on every evaluation instead. Its size is
    // identical to episodes.size regardless of sort order (asReversed() doesn't change count).
    val shouldLoadMoreEpisodes by remember {
        derivedStateOf {
            val lastVisible = episodeListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            hasMoreEpisodes && episodesRaw.isNotEmpty() && lastVisible >= episodesRaw.size - 5
        }
    }
    LaunchedEffect(shouldLoadMoreEpisodes) {
        if (shouldLoadMoreEpisodes && !loadingMoreEpisodes) {
            loadingMoreEpisodes = true
            try {
                hasMoreEpisodes = repository.loadMoreEpisodes(podcast)
            } finally {
                loadingMoreEpisodes = false
            }
        }
    }

    val subscribed by remember(repository) { repository.subscribedPodcasts() }
        .collectAsState(initial = emptyList())
    val subscribedEntry = subscribed.find { it.id == podcast.id }
    val isSubscribed = subscribedEntry != null
    val isPreset = subscribedEntry?.isPreset ?: podcast.isPreset

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Avatar(
                imageUrl = podcast.artworkUrl,
                letter = podcast.title.firstOrNull()?.uppercase() ?: "?",
                tint = podcastTint(podcast.id),
                cornerRadius = 10.dp,
                modifier = Modifier.size(48.dp),
            )
            Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(text = podcast.title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text(
                    text = podcast.author.ifBlank { "Podcast" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
        ) {
            FilterChip(
                selected = isSubscribed,
                onClick = {
                    scope.launch {
                        if (isSubscribed) repository.unsubscribe(podcast.id) else repository.subscribe(podcast)
                    }
                },
                label = { Text("Following") },
                leadingIcon = if (isSubscribed) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else {
                    null
                },
            )
            FilterChip(
                selected = isPreset,
                onClick = { scope.launch { repository.setPreset(podcast.id, !isPreset) } },
                label = { Text("Preset") },
                leadingIcon = if (isPreset) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else {
                    null
                },
            )
        }

        SecondaryTabRow(selectedTabIndex = selectedTab.ordinal) {
            PodcastDetailTab.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(tab.label) },
                )
            }
        }

        when (selectedTab) {
            PodcastDetailTab.EPISODES -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                ) {
                    Text(
                        text = "All episodes",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { newestFirst = !newestFirst }) {
                        Text(if (newestFirst) "Newest" else "Oldest")
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Toggle sort order")
                    }
                }

                if (episodes.isEmpty()) {
                    Text(
                        text = "Loading episodes...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }

                LazyColumn(state = episodeListState) {
                    for ((groupLabel, groupEpisodes) in episodeGroups) {
                        if (groupLabel != null) {
                            item(key = "group-$groupLabel") {
                                Text(
                                    text = groupLabel,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                                )
                            }
                        }
                        items(groupEpisodes, key = { it.id }) { episode ->
                            EpisodeRow(
                                episode = episode,
                                podcast = podcast,
                                onRowClick = { onEpisodeClick(episode) },
                                onListen = { replayAwareListen(scope, repository, episode) { onEpisodeSelected(episode) } },
                                onQueue = { scope.launch { repository.enqueue(episode) } },
                                onDownload = {
                                    if (episode.localFilePath != null) {
                                        scope.launch { repository.deleteDownload(episode) }
                                    } else if (episode.id !in downloadProgress) {
                                        val startDownload = {
                                            downloadProgress = downloadProgress + (episode.id to 0f)
                                            scope.launch {
                                                repository.downloadEpisode(episode) { progress ->
                                                    downloadProgress = downloadProgress + (episode.id to progress)
                                                }
                                                downloadProgress = downloadProgress - episode.id
                                            }
                                            Unit
                                        }
                                        if (warnBeforeCellularDownloads && !isOnWifi()) {
                                            pendingCellularDownload = startDownload
                                        } else {
                                            startDownload()
                                        }
                                    }
                                },
                                onToggleStar = { scope.launch { repository.setStarred(episode.id, !episode.isStarred) } },
                                downloadProgress = downloadProgress[episode.id],
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        }
                    }
                    if (loadingMoreEpisodes) {
                        item {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }
            PodcastDetailTab.DOWNLOADS -> {
                val downloadedEpisodes = remember(episodesRaw) { episodesRaw.filter { it.localFilePath != null } }
                var episodeSizes by remember(podcast.id) { mutableStateOf<Map<String, Long>>(emptyMap()) }
                LaunchedEffect(downloadedEpisodes) {
                    episodeSizes = withContext(Dispatchers.IO) {
                        downloadedEpisodes.associate { episode ->
                            episode.id to (episode.localFilePath?.let { File(it).length() } ?: 0L)
                        }
                    }
                }
                val totalBytes = remember(episodeSizes) { episodeSizes.values.sum() }
                var showDeleteAllConfirm by remember { mutableStateOf(false) }

                if (showDeleteAllConfirm) {
                    AlertDialog(
                        onDismissRequest = { showDeleteAllConfirm = false },
                        title = { Text("Delete all downloads?") },
                        text = {
                            Text(
                                "This removes all ${downloadedEpisodes.size} downloaded episodes of " +
                                    "${podcast.title} (${formatStorageSize(totalBytes)}). You can download them again later.",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                scope.launch { downloadedEpisodes.forEach { repository.deleteDownload(it) } }
                                showDeleteAllConfirm = false
                            }) { Text("Delete all") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDeleteAllConfirm = false }) { Text("Cancel") }
                        },
                    )
                }

                if (downloadedEpisodes.isEmpty()) {
                    Text(
                        text = "No downloads yet for this show.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    ) {
                        Text(
                            text = "${formatStorageSize(totalBytes)} used",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showDeleteAllConfirm = true }) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete all")
                        }
                    }
                    LazyColumn {
                        items(downloadedEpisodes, key = { it.id }) { episode ->
                            EpisodeRow(
                                episode = episode,
                                podcast = podcast,
                                onRowClick = { onEpisodeClick(episode) },
                                onListen = { replayAwareListen(scope, repository, episode) { onEpisodeSelected(episode) } },
                                onQueue = { scope.launch { repository.enqueue(episode) } },
                                onDownload = { scope.launch { repository.deleteDownload(episode) } },
                                onToggleStar = { scope.launch { repository.setStarred(episode.id, !episode.isStarred) } },
                                remainingLabel = ::episodeDownloadRemainingLabel,
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        }
                    }
                }
            }
            PodcastDetailTab.OPTIONS -> {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text(text = podcast.title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = podcast.author.ifBlank { "Unknown creator" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        text = podcast.feedUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )

                    if (isSubscribed) {
                        PodcastOptionRow(
                            label = "Notify on new episodes",
                            checked = subscribedEntry.notifyNewEpisodes,
                            onCheckedChange = { scope.launch { repository.setNotifyNewEpisodes(podcast.id, it) } },
                        )
                        PodcastOptionRow(
                            label = "Auto-download new episodes",
                            checked = subscribedEntry.autoDownloadNewEpisodes,
                            onCheckedChange = { scope.launch { repository.setAutoDownloadNewEpisodes(podcast.id, it) } },
                        )
                        PodcastSkipOptionRow(
                            label = "Skip first",
                            seconds = subscribedEntry.skipFirstSeconds,
                            onSelect = { scope.launch { repository.setSkipFirstSeconds(podcast.id, it) } },
                        )
                        PodcastSkipOptionRow(
                            label = "Skip last",
                            seconds = subscribedEntry.skipLastSeconds,
                            onSelect = { scope.launch { repository.setSkipLastSeconds(podcast.id, it) } },
                        )
                    } else {
                        Text(
                            text = "Follow this podcast to set notification and download options.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                }
            }
        }
    }

    if (pendingCellularDownload != null) {
        CellularDownloadWarningDialog(
            onConfirm = { pendingCellularDownload?.invoke(); pendingCellularDownload = null },
            onDismiss = { pendingCellularDownload = null },
        )
    }
}

/** Shown before a manual download (Settings > Downloads > "Warn on cellular downloads") when not on Wi‑Fi. */
@Composable
private fun CellularDownloadWarningDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download over mobile data?") },
        text = { Text("You're not connected to Wi‑Fi. This episode will count against your mobile data.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun EpisodeRow(
    episode: Episode,
    podcast: Podcast,
    onRowClick: () -> Unit,
    onListen: () -> Unit,
    onQueue: () -> Unit,
    onDownload: () -> Unit,
    onToggleStar: (() -> Unit)? = null,
    remainingLabel: (Episode) -> String? = ::episodeRemainingLabel,
    downloadProgress: Float? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onRowClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Avatar(
                imageUrl = podcast.artworkUrl,
                letter = podcast.title.firstOrNull()?.uppercase() ?: "?",
                tint = podcastTint(podcast.id),
                cornerRadius = 8.dp,
                modifier = Modifier.size(44.dp),
            )
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                Text(text = episode.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    episodeMeta(episode)?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isNewEpisode(episode)) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "NEW",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        if (episode.description.isNotBlank()) {
            Text(
                text = episode.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            val listenState = episodeListenState(episode)
            FilledTonalButton(onClick = onListen) {
                Icon(
                    if (listenState == EpisodeListenState.REPLAY) Icons.Filled.Replay else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    when (listenState) {
                        EpisodeListenState.LISTEN -> "Listen"
                        EpisodeListenState.RESUME -> "Resume"
                        EpisodeListenState.REPLAY -> "Replay"
                    },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = onQueue) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to queue")
            }
            if (onToggleStar != null) {
                IconButton(onClick = onToggleStar) {
                    Icon(
                        if (episode.isStarred) Icons.Filled.Star else Icons.Filled.StarOutline,
                        contentDescription = if (episode.isStarred) "Unstar episode" else "Star episode",
                        tint = if (episode.isStarred) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                    )
                }
            }
            if (downloadProgress != null) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    CircularProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.size(32.dp),
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = "${(downloadProgress * 100).roundToInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                    )
                }
            } else {
                IconButton(onClick = onDownload) {
                    Icon(
                        if (episode.localFilePath != null) Icons.Filled.Delete else Icons.Filled.Download,
                        contentDescription = if (episode.localFilePath != null) "Remove download" else "Download",
                    )
                }
            }
            remainingLabel(episode)?.let {
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Reached by tapping an episode row (not its Listen button) -- shows the episode's full
 * description rather than jumping into the Now Playing sheet, with the same
 * listen/queue/download controls as the row it was opened from.
 */
@Composable
private fun EpisodeDetailScreen(
    repository: PodcastRepository,
    podcast: Podcast,
    episode: Episode,
    onBack: () -> Unit,
    onListen: () -> Unit,
    warnBeforeCellularDownloads: Boolean = false,
    isOnWifi: () -> Boolean = { true },
) {
    val scope = rememberCoroutineScope()
    var isDownloading by remember(episode.id) { mutableStateOf(false) }
    var pendingCellularDownload by remember { mutableStateOf<(() -> Unit)?>(null) }
    // episode is a one-time navigation-time snapshot (see PodcastsScreen's selectedEpisode),
    // never refreshed afterward -- looked up fresh here too, same reasoning and same bug class as
    // liveOrSnapshot() above, so the star icon reflects a toggle immediately instead of only on
    // the next visit to this screen.
    val episodesForPodcast by remember(podcast.id) { repository.episodesFor(podcast.id) }
        .collectAsState(initial = listOf(episode))
    val currentEpisode = episodesForPodcast.find { it.id == episode.id } ?: episode
    val bookmarks by remember(episode.id) { repository.bookmarksFor(episode.id) }.collectAsState(initial = emptyList())

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = podcast.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
        }

        Avatar(
            imageUrl = podcast.artworkUrl,
            letter = podcast.title.firstOrNull()?.uppercase() ?: "?",
            tint = podcastTint(podcast.id),
            cornerRadius = 16.dp,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp)
                .fillMaxWidth(0.6f)
                .aspectRatio(1f),
        )

        Text(
            text = episode.title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, start = 20.dp, end = 20.dp),
        )

        episodeMeta(episode)?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 20.dp, end = 20.dp),
            )
        }

        Box(modifier = Modifier.weight(1f).padding(top = 16.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
                Text(
                    text = episode.description.ifBlank { "No description available." },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (bookmarks.isNotEmpty()) {
                    Text(
                        text = "Bookmarks",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
                    )
                    bookmarks.forEach { bookmark ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(formatDuration(bookmark.positionMs), style = MaterialTheme.typography.bodyMedium)
                                if (bookmark.note.isNotBlank()) {
                                    Text(
                                        bookmark.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(onClick = { scope.launch { repository.deleteBookmark(bookmark.id) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            val listenState = episodeListenState(episode)
            FilledTonalButton(onClick = { replayAwareListen(scope, repository, episode, onListen) }) {
                Icon(
                    if (listenState == EpisodeListenState.REPLAY) Icons.Filled.Replay else Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    when (listenState) {
                        EpisodeListenState.LISTEN -> "Listen"
                        EpisodeListenState.RESUME -> "Resume"
                        EpisodeListenState.REPLAY -> "Replay"
                    },
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(onClick = { scope.launch { repository.enqueue(episode) } }) {
                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to queue")
            }
            IconButton(onClick = { scope.launch { repository.setStarred(episode.id, !currentEpisode.isStarred) } }) {
                Icon(
                    if (currentEpisode.isStarred) Icons.Filled.Star else Icons.Filled.StarOutline,
                    contentDescription = if (currentEpisode.isStarred) "Unstar episode" else "Star episode",
                    tint = if (currentEpisode.isStarred) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                )
            }
            IconButton(
                onClick = {
                    if (episode.localFilePath != null) {
                        scope.launch { repository.deleteDownload(episode) }
                    } else if (!isDownloading) {
                        val startDownload = {
                            isDownloading = true
                            scope.launch {
                                repository.downloadEpisode(episode)
                                isDownloading = false
                            }
                            Unit
                        }
                        if (warnBeforeCellularDownloads && !isOnWifi()) {
                            pendingCellularDownload = startDownload
                        } else {
                            startDownload()
                        }
                    }
                },
            ) {
                Icon(
                    if (episode.localFilePath != null) Icons.Filled.Delete else Icons.Filled.Download,
                    contentDescription = if (episode.localFilePath != null) "Remove download" else "Download",
                )
            }
        }
    }

    if (pendingCellularDownload != null) {
        CellularDownloadWarningDialog(
            onConfirm = { pendingCellularDownload?.invoke(); pendingCellularDownload = null },
            onDismiss = { pendingCellularDownload = null },
        )
    }
}

@Composable
private fun podcastTint(podcastId: String) =
    LocalEasyRadioColors.current.avatarTints.let { it[podcastId.hashCode().mod(it.size)] }

@Composable
private fun PodcastOptionRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

private val SKIP_INTRO_OUTRO_SECONDS_OPTIONS = listOf(0, 15, 30, 60, 120)

/**
 * A label with a tappable current value that opens a dropdown of seconds options (0 = off), for
 * this podcast's "skip first"/"skip last" (auto intro/outro skip) -- see [IntroOutroSkip].
 * The menu also ends in "Custom…" for an exact number of seconds.
 */
@Composable
private fun PodcastSkipOptionRow(
    label: String,
    seconds: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp)
            .clickable { expanded = true }
            .semantics { contentDescription = label },
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            text = if (seconds == 0) "Off" else skipSecondsLabel(seconds),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SKIP_INTRO_OUTRO_SECONDS_OPTIONS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(if (option == 0) "Off" else skipSecondsLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
            DropdownMenuItem(
                text = { Text("Custom…") },
                onClick = {
                    expanded = false
                    showCustomDialog = true
                },
            )
        }
    }
    if (showCustomDialog) {
        CustomSkipDialog(
            title = "Custom $label",
            initialSeconds = seconds.takeIf { it > 0 } ?: 30,
            onConfirm = {
                onSelect(it)
                showCustomDialog = false
            },
            onDismiss = { showCustomDialog = false },
        )
    }
}

private fun episodeMeta(episode: Episode): String? {
    val date = episode.publishedAtEpochMillis?.let {
        DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS).toString()
    }
    val duration = episode.durationSeconds?.takeIf { it > 0 }?.let { formatEpisodeDuration(it) }
    return listOfNotNull(date, duration).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun isNewEpisode(episode: Episode): Boolean {
    val published = episode.publishedAtEpochMillis ?: return false
    return System.currentTimeMillis() - published < 3 * DateUtils.DAY_IN_MILLIS
}

internal fun formatEpisodeDuration(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours hr $minutes min"
        hours > 0 -> "$hours hr"
        else -> "$minutes min"
    }
}

internal enum class EpisodeListenState { LISTEN, RESUME, REPLAY }

// An episode counts as finished a little before its exact duration: players commonly report a
// position a few seconds short of the true end at natural completion (buffering/rounding), so an
// exact >= duration check would leave a fully-played episode stuck showing "Resume" forever.
private const val EPISODE_FINISHED_FRACTION = 0.97f

internal fun episodeListenState(episode: Episode): EpisodeListenState {
    val durationMs = episode.durationSeconds?.takeIf { it > 0 }?.times(1000L)
        ?: return EpisodeListenState.LISTEN
    return when {
        episode.positionMs <= 0L -> EpisodeListenState.LISTEN
        episode.positionMs >= durationMs * EPISODE_FINISHED_FRACTION -> EpisodeListenState.REPLAY
        else -> EpisodeListenState.RESUME
    }
}

/**
 * Groups episodes for display in large back-catalogs: by `<itunes:season>` when a show publishes
 * it, falling back to publish year (in the device's local time zone) otherwise. Episodes with
 * neither are grouped under "Unknown".
 */
internal fun episodeGroupKey(episode: Episode): String {
    episode.season?.let { return "Season $it" }
    val epochMillis = episode.publishedAtEpochMillis ?: return "Unknown"
    return java.time.Instant.ofEpochMilli(epochMillis).atZone(java.time.ZoneId.systemDefault()).year.toString()
}

/**
 * The normal Listen/Resume tap just plays from the episode's existing saved position. Replay
 * needs to actually start over: without this, tapping "Replay" on a finished episode would
 * resume from its saved position right at the end, immediately finishing again rather than
 * restarting -- so reset the saved position to 0 first when the episode is in the Replay state.
 */
internal fun replayAwareListen(scope: CoroutineScope, repository: PodcastRepository, episode: Episode, onPlay: () -> Unit) {
    if (episodeListenState(episode) == EpisodeListenState.REPLAY) {
        scope.launch {
            repository.savePosition(episode.id, 0L)
            onPlay()
        }
    } else {
        onPlay()
    }
}

/**
 * "29 min remaining" -- shown only for an episode actually in progress (RESUME). Never shown for
 * an unstarted episode (nothing to be "remaining" of yet) or a finished one still labeled
 * "Replay" (remaining would read ~0, which isn't useful); replaying it for real resets its saved
 * position back to 0 (see the Replay button wiring), which naturally returns it to RESUME -- and
 * this label -- once it's partway through again.
 */
internal fun episodeRemainingLabel(episode: Episode): String? {
    if (episodeListenState(episode) != EpisodeListenState.RESUME) return null
    val durationSeconds = episode.durationSeconds ?: return null
    val positionSeconds = (episode.positionMs / 1000L).toInt().coerceIn(0, durationSeconds)
    val remainingSeconds = (durationSeconds - positionSeconds).coerceAtLeast(0)
    return "${formatEpisodeDuration(remainingSeconds)} remaining"
}

/**
 * Unlike [episodeRemainingLabel] (silent until an episode is actually in progress), a downloaded
 * episode always shows how much listening is left -- the whole runtime if untouched, the time left
 * if partway through, or "Finished" if done -- since deciding whether a download is worth the
 * storage depends on how much of it is left, not just whether it's been started.
 */
internal fun episodeDownloadRemainingLabel(episode: Episode): String? {
    val durationSeconds = episode.durationSeconds ?: return null
    return when (episodeListenState(episode)) {
        EpisodeListenState.REPLAY -> "Finished"
        EpisodeListenState.RESUME -> {
            val positionSeconds = (episode.positionMs / 1000L).toInt().coerceIn(0, durationSeconds)
            "${formatEpisodeDuration((durationSeconds - positionSeconds).coerceAtLeast(0))} left"
        }
        EpisodeListenState.LISTEN -> "${formatEpisodeDuration(durationSeconds)} left"
    }
}

@Composable
fun QueueScreen(
    repository: PodcastRepository,
    onBack: () -> Unit,
    onEpisodeSelected: (Episode) -> Unit,
) {
    val queue by remember(repository) { repository.queue() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(text = "Up Next", style = MaterialTheme.typography.titleLarge)
        }

        if (queue.isEmpty()) {
            Text(
                text = "Nothing queued yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }

        LazyColumn {
            items(queue, key = { it.id }) { episode ->
                val index = queue.indexOf(episode)
                ListItem(
                    headlineContent = { Text(episode.title) },
                    supportingContent = { Text(episode.description.take(80)) },
                    trailingContent = {
                        Row {
                            IconButton(
                                enabled = index > 0,
                                onClick = {
                                    val reordered = queue.toMutableList()
                                    reordered.removeAt(index)
                                    reordered.add(index - 1, episode)
                                    scope.launch { repository.reorderQueue(reordered.map { it.id }) }
                                },
                            ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up") }
                            IconButton(
                                enabled = index < queue.size - 1,
                                onClick = {
                                    val reordered = queue.toMutableList()
                                    reordered.removeAt(index)
                                    reordered.add(index + 1, episode)
                                    scope.launch { repository.reorderQueue(reordered.map { it.id }) }
                                },
                            ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down") }
                            IconButton(onClick = { scope.launch { repository.removeFromQueue(episode.id) } }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove from queue")
                            }
                        }
                    },
                    modifier = Modifier.clickable { onEpisodeSelected(episode) },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }
        }
    }
}
