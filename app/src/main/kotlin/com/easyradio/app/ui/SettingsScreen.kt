package com.easyradio.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.easyradio.core.model.AppSettings
import com.easyradio.core.model.DownloadQuality
import com.easyradio.core.model.ThemeMode

// Design order (7e): Light, Dark, System.
private val THEME_ORDER = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM)
private val SLEEP_TIMER_OPTIONS = listOf(0, 5, 15, 30, 45, 60)
private val SKIP_SECONDS_OPTIONS = listOf(5, 10, 15, 30, 45, 60)
private val SKIP_FORWARD_OPTIONS = listOf(15, 30, 60, 120)
private const val SKIP_CUSTOM_MAX_SECONDS = 600

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onThemeModeChange: (ThemeMode) -> Unit,
    onDownloadQualityChange: (DownloadQuality) -> Unit,
    onDownloadOverWifiOnlyChange: (Boolean) -> Unit,
    onWarnBeforeCellularDownloadsChange: (Boolean) -> Unit = {},
    onSleepTimerMinutesChange: (Int) -> Unit,
    onSkipBackSecondsChange: (Int) -> Unit,
    onSkipForwardSecondsChange: (Int) -> Unit,
    onSkipSilenceEnabledChange: (Boolean) -> Unit = {},
    onVoiceBoostEnabledChange: (Boolean) -> Unit = {},
    onSmartResumeEnabledChange: (Boolean) -> Unit = {},
    onManageDownloadsClick: (() -> Unit)? = null,
    listenedTodaySeconds: Long = 0L,
    listenedThisWeekSeconds: Long = 0L,
    listenedAllTimeSeconds: Long = 0L,
    onBack: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
            Text("Settings", style = MaterialTheme.typography.headlineMedium)
        }

        SectionTitle("Listening stats")
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatListeningDuration(listenedTodaySeconds),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Today",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatListeningDuration(listenedThisWeekSeconds),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "This week",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = formatListeningDuration(listenedAllTimeSeconds),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "All time",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionTitle("Appearance")
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            THEME_ORDER.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = settings.themeMode == mode,
                    onClick = { onThemeModeChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, THEME_ORDER.size),
                ) {
                    Text(mode.displayName())
                }
            }
        }

        SectionTitle("Downloads")
        ValueRow(
            label = "Download quality",
            value = settings.downloadQuality,
            options = DownloadQuality.entries,
            display = DownloadQuality::displayName,
            onSelect = onDownloadQualityChange,
        )
        SwitchRow(
            label = "Wi‑Fi only",
            checked = settings.downloadOverWifiOnly,
            onCheckedChange = onDownloadOverWifiOnlyChange,
        )
        SwitchRow(
            label = "Warn on cellular downloads",
            checked = settings.warnBeforeCellularDownloads,
            onCheckedChange = onWarnBeforeCellularDownloadsChange,
        )
        Text(
            text = "Confirms before a manual download over mobile data. \"Wi‑Fi only\" above already " +
                "blocks auto-downloads on cellular outright, so this only applies to downloads you start yourself.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (onManageDownloadsClick != null) {
            NavigationRow(label = "Manage downloads", onClick = onManageDownloadsClick)
        }
        Text(
            text = "Notifications and auto-download for new episodes are set per podcast, from that show's Options tab.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        SectionTitle("Playback")
        ValueRow(
            label = "Sleep timer default",
            value = settings.sleepTimerMinutes,
            options = SLEEP_TIMER_OPTIONS,
            display = ::sleepTimerLabel,
            onSelect = onSleepTimerMinutesChange,
        )
        ValueRow(
            label = "Skip back",
            value = settings.skipBackSeconds,
            options = SKIP_SECONDS_OPTIONS,
            display = { "$it sec" },
            onSelect = onSkipBackSecondsChange,
        )
        SkipForwardRow(
            value = settings.skipForwardSeconds,
            onSelect = onSkipForwardSecondsChange,
        )
        SwitchRow(
            label = "Trim silence",
            checked = settings.skipSilenceEnabled,
            onCheckedChange = onSkipSilenceEnabledChange,
        )
        SwitchRow(
            label = "Voice boost",
            checked = settings.voiceBoostEnabled,
            onCheckedChange = onVoiceBoostEnabledChange,
        )
        SwitchRow(
            label = "Smart resume",
            checked = settings.smartResumeEnabled,
            onCheckedChange = onSmartResumeEnabledChange,
        )
        Text(
            text = "Rewinds a few seconds when you resume a paused episode, so you can catch back up.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** A label that navigates elsewhere when tapped, e.g. to a dedicated management screen. */
@Composable
private fun NavigationRow(label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
    }
}

/** A label with a tappable current value that opens a dropdown of [options]. */
@Composable
private fun <T> ValueRow(
    label: String,
    value: T,
    options: List<T>,
    display: (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(vertical = 12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            text = display(value),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(display(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/**
 * Skip-forward picker: a few presets plus "Custom…" for an exact number of seconds. A previously
 * saved value that isn't a preset (e.g. 45 sec from the old list) is still shown as-is.
 */
@Composable
private fun SkipForwardRow(value: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = true }
            .padding(vertical = 12.dp),
    ) {
        Text("Skip forward", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(
            text = skipSecondsLabel(value),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SKIP_FORWARD_OPTIONS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(skipSecondsLabel(option)) },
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
            title = "Custom skip forward",
            initialSeconds = value,
            onConfirm = {
                onSelect(it)
                showCustomDialog = false
            },
            onDismiss = { showCustomDialog = false },
        )
    }
}

@Composable
internal fun CustomSkipDialog(
    title: String,
    initialSeconds: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initialSeconds.toString()) }
    val seconds = text.toIntOrNull()?.takeIf { it in 1..SKIP_CUSTOM_MAX_SECONDS }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { input -> text = input.filter(Char::isDigit).take(3) },
                label = { Text("Seconds") },
                supportingText = { Text("1 to $SKIP_CUSTOM_MAX_SECONDS seconds") },
                isError = seconds == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { seconds?.let(onConfirm) }, enabled = seconds != null) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

internal fun skipSecondsLabel(seconds: Int): String =
    if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} min" else "$seconds sec"

private fun ThemeMode.displayName(): String = when (this) {
    ThemeMode.SYSTEM -> "System"
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
}

private fun DownloadQuality.displayName(): String = when (this) {
    DownloadQuality.LOW -> "Low"
    DownloadQuality.NORMAL -> "Normal"
    DownloadQuality.HIGH -> "High"
}

private fun sleepTimerLabel(minutes: Int): String = if (minutes == 0) "Off" else "$minutes min"

private fun formatListeningDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m"
        else -> "0m"
    }
}
