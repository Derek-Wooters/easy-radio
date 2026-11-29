package com.easyradio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.easyradio.app.formatDuration
import com.easyradio.app.ui.theme.LocalEasyRadioColors
import com.easyradio.core.model.Chapter

/**
 * Full-screen "now playing" surface reached by tapping the mini-player. Radio
 * shows a LIVE badge in place of the scrubber; podcasts show the position bar,
 * time labels, and the speed/skip controls. Per the design, the header's
 * trailing icon is the sleep timer for podcasts (`onSleepTimerClick`) or the
 * queue for radio (`onQueueClick` with no sleep timer); when both are
 * supplied (podcasts), queue moves to the control row instead.
 */
@Composable
fun NowPlayingScreen(
    topLabel: String,
    title: String,
    subtitle: String,
    imageUrl: String?,
    tintSeed: String,
    isLive: Boolean,
    behindLiveMs: Long = 0L,
    onGoLive: (() -> Unit)? = null,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    progress: Float?,
    positionLabel: String?,
    durationLabel: String?,
    durationMs: Long = 0L,
    onSeek: ((Float) -> Unit)? = null,
    speedLabel: String?,
    onCollapse: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipBack: (() -> Unit)? = null,
    onSkipForward: (() -> Unit)? = null,
    skipBackSeconds: Int = 15,
    skipForwardSeconds: Int = 30,
    onSpeedClick: (() -> Unit)? = null,
    onSleepTimerClick: (() -> Unit)? = null,
    sleepTimerLabel: String? = null,
    onQueueClick: (() -> Unit)? = null,
    isFavorite: Boolean = false,
    onFavoriteClick: (() -> Unit)? = null,
    chapters: List<Chapter> = emptyList(),
    onChapterClick: ((Chapter) -> Unit)? = null,
    transcript: String? = null,
    onBookmarkClick: (() -> Unit)? = null,
) {
    val extraColors = LocalEasyRadioColors.current
    val tints = extraColors.avatarTints
    val tint = tints[tintSeed.hashCode().mod(tints.size)]
    var showTranscript by remember(transcript) { mutableStateOf(false) }

    if (showTranscript && transcript != null) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Transcript",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { showTranscript = false }) {
                        Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close transcript")
                    }
                }
                Text(
                    text = transcript,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                )
            }
        }
        return
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Collapse")
                }
                Text(
                    text = topLabel.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                when {
                    onSleepTimerClick != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sleepTimerLabel != null) {
                            Text(
                                text = sleepTimerLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        IconButton(onClick = onSleepTimerClick) {
                            Icon(Icons.Filled.Bedtime, contentDescription = "Sleep timer")
                        }
                    }
                    onQueueClick != null -> IconButton(onClick = onQueueClick) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = "Up Next")
                    }
                    else -> Spacer(modifier = Modifier.width(48.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Avatar(
                imageUrl = imageUrl,
                letter = title.firstOrNull()?.uppercase() ?: "?",
                tint = tint,
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth(0.82f).aspectRatio(1f),
            )

            Spacer(modifier = Modifier.height(28.dp))

            // The favorite star (radio only) sits inline with the title rather than off on its
            // own row, so it reads as belonging to the station.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onFavoriteClick != null) {
                    IconButton(onClick = onFavoriteClick) {
                        Icon(
                            if (isFavorite) Icons.Filled.Star else Icons.Filled.StarOutline,
                            contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.padding(top = 6.dp),
            )

            Spacer(modifier = Modifier.height(20.dp))

            if (!isLive) {
                // Reserve this block's space from the first frame rather than only once progress
                // is non-null: ExoPlayer doesn't know an episode's duration (so progress stays
                // null) until it's buffered enough of the stream to report one, and omitting the
                // whole scrubber/time-label section until then made the transport-control row
                // visibly jump upward the moment it appeared, confirmed as the cause of a reported
                // "buttons move" glitch right after tapping play. Showing it disabled at 0% instead
                // keeps every other element's position stable across that transition.
                var dragProgress by remember { mutableStateOf<Float?>(null) }
                val displayProgress = dragProgress ?: progress?.coerceIn(0f, 1f) ?: 0f

                if (onSeek != null) {
                    Slider(
                        value = displayProgress,
                        enabled = progress != null,
                        onValueChange = { dragProgress = it },
                        onValueChangeFinished = {
                            dragProgress?.let(onSeek)
                            dragProgress = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { displayProgress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(
                        text = dragProgress?.let { formatDuration((it * durationMs).toLong()) } ?: positionLabel.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = durationLabel.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (chapters.isNotEmpty()) {
                    val positionMs = (displayProgress * durationMs).toLong()
                    val currentChapter = chapters.lastOrNull { it.startTimeMs <= positionMs }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(chapters) { chapter ->
                            val isCurrent = chapter == currentChapter
                            FilterChip(
                                selected = isCurrent,
                                onClick = { onChapterClick?.invoke(chapter) },
                                label = { Text(chapter.title, maxLines = 1) },
                            )
                        }
                    }
                }
            } else {
                // One indicator slot: the red LIVE pill when on the live edge, replaced by a
                // tappable "Go live" button once on the buffered stream.
                // Both are 1.5x the stock badge size (12sp text / 16x6dp padding).
                val behindLive = behindLiveMs > 0L && onGoLive != null
                val indicatorTextStyle = MaterialTheme.typography.labelMedium.copy(fontSize = 18.sp)
                if (behindLive) {
                    FilledTonalButton(
                        onClick = onGoLive!!,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 9.dp),
                        modifier = Modifier.height(42.dp),
                    ) {
                        Text("Go live", style = indicatorTextStyle)
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(42.dp)
                            .clip(RoundedCornerShape(50))
                            .background(extraColors.liveBadgeContainer)
                            .padding(horizontal = 24.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = "LIVE",
                            style = indicatorTextStyle,
                            color = extraColors.liveBadgeContent,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) {
                if (onSpeedClick != null && speedLabel != null) {
                    TextButton(onClick = onSpeedClick) { Text(speedLabel) }
                }
                if (onSkipBack != null) {
                    IconButton(onClick = onSkipBack) {
                        SkipIcon(seconds = skipBackSeconds, direction = SkipDirection.BACK)
                    }
                }
                FilledIconButton(
                    onClick = onPlayPause,
                    modifier = Modifier.size(72.dp),
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(32.dp),
                        )
                    }
                }
                if (onSkipForward != null) {
                    IconButton(onClick = onSkipForward) {
                        SkipIcon(seconds = skipForwardSeconds, direction = SkipDirection.FORWARD)
                    }
                }
                if (onSleepTimerClick != null && onQueueClick != null) {
                    IconButton(onClick = onQueueClick) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistPlay, contentDescription = "Up Next")
                    }
                }
                if (onBookmarkClick != null) {
                    IconButton(onClick = onBookmarkClick) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = "Add bookmark")
                    }
                }
                if (transcript != null) {
                    TextButton(onClick = { showTranscript = true }) { Text("Transcript") }
                }
            }
        }
    }
}
