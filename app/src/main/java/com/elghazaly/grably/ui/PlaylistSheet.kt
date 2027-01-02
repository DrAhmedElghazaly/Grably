package com.elghazaly.grably.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.elghazaly.grably.core.common.Format
import com.elghazaly.grably.core.data.MediaRepository
import com.elghazaly.grably.core.data.SettingsRepository
import com.elghazaly.grably.core.designsystem.PillButton
import com.elghazaly.grably.core.designsystem.ltr
import com.elghazaly.grably.core.designsystem.pressable
import com.elghazaly.grably.core.designsystem.strings
import com.elghazaly.grably.core.downloadsheet.BatchDownloader
import com.elghazaly.grably.core.downloadsheet.BatchQuality
import com.elghazaly.grably.core.downloadsheet.BulkDownloader
import com.elghazaly.grably.core.downloadsheet.DownloadSheetController
import com.elghazaly.grably.core.downloadsheet.LinkResolver
import com.elghazaly.grably.core.downloadsheet.SessionQuality
import com.elghazaly.grably.core.downloadsheet.SheetTarget
import com.elghazaly.grably.core.model.AppSettings
import com.elghazaly.grably.core.model.MediaItem
import com.elghazaly.grably.core.ui.Thumbnail
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Quality choices in the playlist sheet: the six standard heights, Best, and audio-only. */
private val playlistQualities = listOf(
    BatchQuality.P1080,
    BatchQuality.P720,
    BatchQuality.P480,
    BatchQuality.P360,
    BatchQuality.P240,
    BatchQuality.P144,
)

private fun qualityLabel(q: BatchQuality, best: String, audio: String, fast: String): String = when (q) {
    BatchQuality.BEST -> best
    BatchQuality.AUDIO -> "$audio · $fast (128K)"
    BatchQuality.P720 -> "720p HD"
    BatchQuality.P1080 -> "1080p FHD"
    else -> "${q.height}p"
}

/**
 * Playlist download, SnapTube-style: share/paste a playlist link → list with checkboxes (all ticked,
 * Select all) → pick one quality for the whole batch (preselected from the session quality, else the
 * Settings default) → queue. Files land in a folder named after the playlist, numbered "1- title",
 * "2- title"… in playlist order; downloading more of the same playlist later reuses that folder.
 */
@Composable
fun PlaylistSheet(url: String, onDismiss: () -> Unit, onStarted: () -> Unit) {
    val str = strings()
    val media = koinInject<MediaRepository>()
    val bulk = koinInject<BulkDownloader>()
    val sheet = koinInject<DownloadSheetController>()
    val links = koinInject<LinkResolver>()
    val settingsRepo = koinInject<SettingsRepository>()
    val appSettings by settingsRepo.settings.collectAsStateWithLifecycle(AppSettings())
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember(url) { mutableStateOf("") }
    var videos by remember(url) { mutableStateOf<List<MediaItem>?>(null) }
    var failed by remember(url) { mutableStateOf(false) }
    var picked by remember(url) { mutableStateOf<Set<Int>>(emptySet()) }
    // Session quality (changed + downloaded earlier) wins over the Settings default.
    var quality by remember(url, appSettings.defaultQuality) {
        mutableStateOf(
            SessionQuality.height?.let { h -> playlistQualities.firstOrNull { it.height == h } }
                ?: runCatching { BatchQuality.valueOf(appSettings.defaultQuality) }.getOrDefault(BatchQuality.P720),
        )
    }

    // Total-size estimate for the chip: first video's bytes/sec at this quality × selected duration.
    var bytesPerSec by remember(url) { mutableStateOf(0.0) }
    // Duplicates in the picked videos: ask skip / download again before queueing.
    var dupPrompt by remember(url) { mutableStateOf<Int?>(null) }
    fun startBulk(chosen: List<Int>, forceDuplicates: Boolean) {
        val list = videos ?: return
        quality.height?.takeIf { it != Int.MAX_VALUE }?.let { SessionQuality.height = it }
        bulk.start(
            name = title.ifBlank { str.playlist },
            urls = chosen.map { list[it].url },
            quality = quality,
            positions = chosen,
            numbered = true,
            subtitleLanguages = if (appSettings.autoSubtitles) listOf("@auto") else emptyList(),
            forceDuplicates = forceDuplicates,
        )
        Toast.makeText(context, str.addedToDownloads, Toast.LENGTH_SHORT).show()
        onDismiss()
        onStarted()
    }
    dupPrompt?.let { n ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { dupPrompt = null },
            title = { Text(str.alreadyDownloaded) },
            text = { Text(str.duplicatesFound(n)) },
            confirmButton = {
                TextButton(onClick = {
                    dupPrompt = null
                    startBulk(picked.sorted(), false)
                }) { Text(str.skipDuplicates) }
            },
            dismissButton = {
                TextButton(onClick = {
                    dupPrompt = null
                    startBulk(picked.sorted(), true)
                }) { Text(str.downloadAgain) }
            },
        )
    }
    LaunchedEffect(videos, quality) {
        val first = videos?.firstOrNull() ?: return@LaunchedEffect
        val r = runCatching { links.resolve(first.url) }.getOrNull() ?: return@LaunchedEffect
        val opt = BatchDownloader.pick(r.options, quality, appSettings.fallbackToLower)
        bytesPerSec = if (opt != null && opt.totalSize > 0 && r.durationSec > 0) {
            opt.totalSize.toDouble() / r.durationSec
        } else {
            (
                when (quality) { // typical total bitrate fallback so the chip always shows a total
                    BatchQuality.AUDIO -> 128
                    BatchQuality.P144 -> 200
                    BatchQuality.P240 -> 400
                    BatchQuality.P360 -> 700
                    BatchQuality.P480 -> 1200
                    BatchQuality.P720 -> 2500
                    BatchQuality.P1080 -> 4500
                    BatchQuality.P1440 -> 9000
                    else -> 16000
                } * 1000.0 / 8
                )
        }
    }

    LaunchedEffect(url) {
        try {
            val first = media.playlist(url)
            title = first.item.title
            val all = first.videos.items.toMutableList()
            var page = first.videos.nextPage
            var guard = 0
            while (page != null && guard++ < 20) {
                val more = media.playlist(url, page)
                all += more.videos.items
                page = more.videos.nextPage
            }
            val distinct = all.distinctBy { it.url }
            videos = distinct
            picked = distinct.indices.toSet()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            failed = true
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            val list = videos
            when {
                failed -> Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(str.playlistFailed, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    PillButton(str.close, onDismiss, Modifier.fillMaxWidth())
                }
                list == null -> Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(14.dp))
                    Text(str.loadingPlaylist, style = MaterialTheme.typography.bodyMedium)
                }
                else -> {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Text(
                            title.ifBlank { str.playlist },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${str.playlist} · ${str.videos(list.size)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                picked = if (picked.size == list.size) emptySet() else list.indices.toSet()
                            }) { Text(str.selectAll) }
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        itemsIndexed(list, key = { i, v -> "$i-${v.url}" }) { i, v ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .pressable(scaleDown = 0.99f) {
                                        picked = if (i in picked) picked - i else picked + i
                                    }
                                    .padding(horizontal = 20.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Thumbnail(v.thumbnail, Modifier.width(88.dp).aspectRatio(16f / 9f), corner = 10)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Row {
                                        // Number as its own text: bidi would move "1-" to the end in RTL.
                                        Text(
                                            ltr("${i + 1}-"),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            v.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    if (v.durationSec > 0) {
                                        Text(
                                            ltr(Format.duration(v.durationSec)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Checkbox(
                                    checked = i in picked,
                                    onCheckedChange = { picked = if (it) picked + i else picked - i },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Chip = download immediately at default/session quality (+ subtitle defaults);
                        // Continue = the normal single-video sheet (modular), back returns here preserved.
                        val totalSec = picked.sumOf { list[it].durationSec.coerceAtLeast(0) }
                        val totalSize = (bytesPerSec * totalSec).toLong()
                        Box(
                            Modifier.clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.primary)
                                .pressable(scaleDown = 0.95f) {
                                    val chosen = picked.sorted()
                                    if (chosen.isEmpty()) return@pressable
                                    scope.launch {
                                        val existing = bulk.existingUrls(chosen.map { list[it].url }, quality)
                                        if (existing.isEmpty()) {
                                            startBulk(chosen, false)
                                        } else {
                                            dupPrompt = existing.size
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                ltr(
                                    qualityLabel(quality, str.bestAvailable, str.audio, str.fast) +
                                        if (totalSize > 0) " · ~${Format.bytes(totalSize)}" else "",
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                            )
                        }
                        PillButton(
                            str.moreOptions,
                            {
                                val chosen = picked.sorted()
                                if (chosen.isNotEmpty()) {
                                    sheet.openPlaylist(
                                        SheetTarget.Playlist(
                                            title = title.ifBlank { str.playlist },
                                            thumbnail = list[chosen.first()].thumbnail,
                                            urls = chosen.map { list[it].url },
                                            positions = chosen,
                                            totalDurationSec = totalSec,
                                            onBack = {},
                                            onDownloadStarted = { onDismiss() },
                                        ),
                                    )
                                }
                            },
                            Modifier.weight(1f),
                            enabled = picked.isNotEmpty(),
                        )
                    }
                }
            }
        }
    }
}
