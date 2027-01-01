package com.elghazaly.grably.feature.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.elghazaly.grably.core.common.Format
import com.elghazaly.grably.core.designsystem.GrablyChip
import com.elghazaly.grably.core.designsystem.GrablyColors
import com.elghazaly.grably.core.designsystem.GrablyIconButton
import com.elghazaly.grably.core.designsystem.IconTile
import com.elghazaly.grably.core.designsystem.LocalBottomBarHeight
import com.elghazaly.grably.core.designsystem.Strings
import com.elghazaly.grably.core.designsystem.icon.GrablyIcons
import com.elghazaly.grably.core.designsystem.pressable
import com.elghazaly.grably.core.designsystem.strings
import com.elghazaly.grably.core.downloadsheet.BulkDownloader
import com.elghazaly.grably.core.downloadsheet.BulkStatus
import com.elghazaly.grably.core.model.ContentType
import com.elghazaly.grably.core.model.DownloadStatus
import com.elghazaly.grably.core.model.DownloadTask
import com.elghazaly.grably.core.ui.ConfirmDialog
import com.elghazaly.grably.core.ui.EmptyBox
import com.elghazaly.grably.core.ui.TextInputDialog
import com.elghazaly.grably.core.ui.readableWidth
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import java.io.File

@Composable
fun LibraryScreen(onOpenDownloading: () -> Unit, modifier: Modifier = Modifier) {
    val str = strings()
    val vm = koinViewModel<LibraryViewModel>()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val speeds by vm.speeds.collectAsStateWithLifecycle()
    // Playlist/bulk queue: visible from the tap, while links are still being looked up —
    // otherwise Downloads looks empty until the first file starts.
    val bulkDownloader = koinInject<BulkDownloader>()
    val bulkJobs by bulkDownloader.jobs.collectAsStateWithLifecycle(emptyList())
    val bulkActive = bulkJobs.filter { j -> j.items.any { it.status == BulkStatus.PENDING || it.status == BulkStatus.CHECKING || it.status == BulkStatus.FAILED || it.status == BulkStatus.NOT_FOUND } }
    val context = LocalContext.current
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<DownloadTask?>(null) }
    var renameFor by remember { mutableStateOf<DownloadTask?>(null) }
    var confirmDelete by remember { mutableStateOf<List<Long>?>(null) }

    // Re-import files from the download folder; needs media read access after a reinstall (Android 11+).
    val scan = {
        vm.importExisting { n ->
            Toast.makeText(context, if (n > 0) "${str.foundFiles} ${str.files(n)}" else str.noFilesFound, Toast.LENGTH_SHORT).show()
        }
    }
    val mediaLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { scan() }

    // Files deleted by another app while Grably was away drop out of the list.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        vm.recheckFiles()
        onPauseOrDispose { }
    }

    BackHandler(selection != null || searching) {
        selection = null
        searching = false
        vm.query.value = ""
    }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        val sel = selection
        AnimatedContent(
            when {
                sel != null -> 1
                searching -> 2
                else -> 0
            },
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "header",
        ) { mode ->
            when (mode) {
                1 -> Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val s = selection.orEmpty()
                    GrablyIconButton(GrablyIcons.Close, str.close, { selection = null })
                    Text("${s.size} ${str.selected}", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 6.dp))
                    GrablyIconButton(GrablyIcons.SelectAll, str.selectAll, { selection = if (s.size == ui.done.size) emptySet() else ui.done.map { it.id }.toSet() })
                    GrablyIconButton(GrablyIcons.Share, str.share, { FileActions.share(context, ui.done.filter { it.id in s }) }, enabled = s.isNotEmpty())
                    GrablyIconButton(GrablyIcons.Delete, str.delete, { confirmDelete = s.toList() }, enabled = s.isNotEmpty(), tint = MaterialTheme.colorScheme.error)
                }
                2 -> {
                    val q by vm.query.collectAsStateWithLifecycle()
                    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GrablyIconButton(GrablyIcons.ArrowBack, str.back, {
                            searching = false
                            vm.query.value = ""
                        })
                        TextField(
                            q,
                            { vm.query.value = it },
                            Modifier.weight(1f).padding(end = 8.dp),
                            placeholder = { Text(str.searchDownloads) },
                            singleLine = true,
                            leadingIcon = { Icon(GrablyIcons.Search, null, Modifier.size(20.dp)) },
                            colors = TextFieldDefaults.colors(
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                            shape = RoundedCornerShape(50),
                        )
                    }
                }
                else -> Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 22.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(str.downloads, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    GrablyIconButton(GrablyIcons.Search, str.search, { searching = true })
                    GrablyIconButton(GrablyIcons.Checklist, str.select, { selection = emptySet() })
                }
            }
        }

        LazyColumn(Modifier.weight(1f).readableWidth(900.dp), contentPadding = PaddingValues(bottom = 16.dp + LocalBottomBarHeight.current)) {
            if (ui.active.isNotEmpty() && sel == null && !searching) {
                item {
                    ActiveCard(ui.active.first(), ui.active.size, speeds[ui.active.first().id] ?: 0, onOpenDownloading)
                }
            }
            if (sel == null && !searching) {
                items(bulkActive, key = { "bulk-${it.id}" }) { job ->
                    val done = job.items.count { it.status == BulkStatus.QUEUED || it.status == BulkStatus.SKIPPED }
                    val failed = job.items.count { it.status == BulkStatus.FAILED || it.status == BulkStatus.NOT_FOUND }
                    Column(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                            .padding(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(str.playlist, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Box(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                                Text("$done/${job.items.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        Text(
                            job.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        FlatProgress(
                            if (job.items.isEmpty()) 0f else done.toFloat() / job.items.size,
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (job.items.firstOrNull { it.message != null }?.message ?: str.waiting) + if (failed > 0) " · $failed" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (failed > 0) androidx.compose.material3.TextButton(onClick = { bulkDownloader.retry(job.id) }) { Text(str.retry) }
                        }
                    }
                }
            }
            if (sel == null) {
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LibraryFilter.entries) { f ->
                            GrablyChip(
                                when (f) {
                                    LibraryFilter.ALL -> str.all
                                    LibraryFilter.VIDEO -> str.video
                                    LibraryFilter.MUSIC -> str.audio
                                },
                                ui.filter == f,
                                { vm.filter.value = f },
                                icon = when (f) {
                                    LibraryFilter.ALL -> null
                                    LibraryFilter.VIDEO -> GrablyIcons.Movie
                                    LibraryFilter.MUSIC -> GrablyIcons.MusicNote
                                },
                            )
                        }
                    }
                }
            }
            if (ui.loaded && ui.done.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        EmptyBox(
                            if (ui.query.isNotBlank()) str.noMatches else str.noDownloadsYet,
                            if (ui.query.isNotBlank()) str.tryAnotherName else str.noDownloadsSub,
                            Modifier.fillMaxWidth().padding(top = 48.dp),
                            GrablyIcons.VideoLibrary,
                        )
                        if (ui.query.isBlank() && ui.filter == LibraryFilter.ALL) {
                            com.elghazaly.grably.core.designsystem.PillButton(
                                str.findMyDownloads,
                                onClick = {
                                    if (com.elghazaly.grably.core.common.Permissions.mediaUsable(context)) {
                                        scan()
                                    } else {
                                        mediaLauncher.launch(com.elghazaly.grably.core.common.Permissions.mediaRead)
                                    }
                                },
                                icon = GrablyIcons.Search,
                                secondary = true,
                            )
                        }
                    }
                }
            }
            if (ui.done.isNotEmpty()) {
                item {
                    Text(
                        "${str.files(ui.done.size)} · ${Format.bytes(ui.done.sumOf { it.totalBytes.coerceAtLeast(0) })}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 22.dp, top = 6.dp, bottom = 4.dp),
                    )
                }
            }
            items(ui.done, key = { it.id }) { task ->
                Box(Modifier.animateItem()) {
                    DoneRow(
                        task,
                        watched = ui.watched[task.filePath],
                        selected = sel?.contains(task.id),
                        onClick = {
                            if (sel != null) {
                                selection = if (task.id in sel) sel - task.id else sel + task.id
                            } else {
                                FileActions.openWith(context, task)
                            }
                        },
                        onLongClick = { if (sel == null) selection = setOf(task.id) },
                        onMore = { menuFor = task },
                    )
                }
            }
        }
    }

    menuFor?.let { task ->
        ItemMenu(
            task,
            onDismiss = { menuFor = null },
            onConvert = {
                Toast.makeText(context, str.converting, Toast.LENGTH_SHORT).show()
                vm.convertToAudio(task) { ok -> Toast.makeText(context, if (ok) str.savedAsAudio else str.conversionFailed, Toast.LENGTH_SHORT).show() }
            },
            onShare = { FileActions.share(context, listOf(task)) },
            onOpenWith = { FileActions.openWith(context, task) },
            onRename = { renameFor = task },
            onDelete = { confirmDelete = listOf(task.id) },
        )
    }
    renameFor?.let { task ->
        TextInputDialog(str.rename, task.title, str.fileName, str.save, onConfirm = { name ->
            vm.rename(task.id, name) { ok -> if (!ok) Toast.makeText(context, str.couldntRename, Toast.LENGTH_SHORT).show() }
        }, onDismiss = { renameFor = null })
    }
    confirmDelete?.let { ids ->
        ConfirmDialog(
            "${str.delete} ${str.files(ids.size)}؟",
            str.deleteConfirmBody,
            str.delete,
            onConfirm = {
                vm.delete(ids)
                selection = null
            },
            onDismiss = { confirmDelete = null },
        )
    }
}

/** Thin flat progress bar: solid mint fill on a solid dark track. */
@Composable
fun FlatProgress(progress: Float, modifier: Modifier = Modifier, indeterminate: Boolean = false) {
    Box(modifier.height(6.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        if (!indeterminate) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary))
        } else {
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun ActiveCard(task: DownloadTask, count: Int, speed: Long, onClick: () -> Unit) {
    val str = strings()
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .pressable(scaleDown = 0.98f, onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(str.downloading, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Box(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Icon(GrablyIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumb(task, Modifier.width(96.dp).aspectRatio(16f / 9f))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                FlatProgress(task.progress, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Row {
                    Text(
                        statusText(task, speed, str),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (task.status == DownloadStatus.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                    )
                    Text("${(task.progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** "1.0 / 5.7 GB" (one unit when both share it) so the status line fits small screens. */
private fun compactProgress(done: Long, total: Long?): String {
    val d = Format.bytes(done)
    if (total == null) return d
    val t = Format.bytes(total)
    val du = d.substringAfterLast(' ')
    return if (du == t.substringAfterLast(' ')) d.substringBeforeLast(' ') + " / " + t else "$d / $t"
}

fun statusText(task: DownloadTask, speed: Long, str: Strings): String = when (task.status) {
    DownloadStatus.RUNNING -> Format.speed(speed) + " · " +
        compactProgress(task.downloadedBytes + task.audioDownloadedBytes, task.totalBytes.takeIf { it > 0 }?.plus(task.audioTotalBytes.coerceAtLeast(0)))
    // "Download later" ones say when.
    DownloadStatus.QUEUED -> when {
        task.startAfter > System.currentTimeMillis() ->
            "${str.scheduled} · " +
                java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(task.startAfter)) + if (task.wifiOnly) " ${str.onWifi}" else ""
        task.wifiOnly -> str.waitingWifi
        else -> str.waiting
    }
    DownloadStatus.PAUSED -> str.paused
    DownloadStatus.WAITING_NETWORK -> str.waitingNetwork
    DownloadStatus.MERGING -> when (task.filePath.substringAfterLast('.').lowercase()) {
        "mp3" -> str.convertingMp3
        "flac", "wav", "aac", "opus" -> str.convertingAudio
        else -> str.processingVideo
    }
    DownloadStatus.FAILED -> com.elghazaly.grably.core.common.DownloadErrors.friendly(task.error)
    DownloadStatus.COMPLETED -> str.completed
}

@Composable
fun FileThumb(task: DownloadTask, modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val file = File(task.filePath)
        val model: Any? = when {
            task.type == ContentType.IMAGE && file.exists() -> file
            task.thumbnail != null -> task.thumbnail
            task.type == ContentType.VIDEO && file.exists() -> file
            else -> null
        }
        Icon(if (task.type == ContentType.AUDIO) GrablyIcons.MusicNote else GrablyIcons.PlayCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (model != null) AsyncImage(model, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (task.type == ContentType.AUDIO && model != null) {
            Box(
                Modifier.align(Alignment.BottomStart).padding(5.dp).size(20.dp).clip(CircleShape).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) { Icon(GrablyIcons.MusicNote, null, tint = Color.White, modifier = Modifier.size(13.dp)) }
        }
        if (task.durationSec > 0 && task.type == ContentType.VIDEO) {
            Text(
                Format.duration(task.durationSec),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp))
                    .background(Color.Black).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun DoneRow(task: DownloadTask, watched: Float?, selected: Boolean?, onClick: () -> Unit, onLongClick: () -> Unit, onMore: () -> Unit) {
    val str = strings()
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(task, Modifier.width(124.dp).aspectRatio(16f / 9f))
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Row(Modifier.padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                task.quality?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    listOf(if (task.type == ContentType.AUDIO) Format.duration(task.durationSec) else "", Format.bytes(task.totalBytes))
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val progress = watched ?: if (task.lastPlayedPositionMs > 0 && task.durationSec > 0) task.lastPlayedPositionMs / 1000f / task.durationSec else null
            if (progress != null && progress > 0f) {
                FlatProgress(
                    progress.coerceIn(0f, 1f),
                    Modifier.padding(top = 8.dp).fillMaxWidth(0.6f).height(3.dp),
                )
            }
        }
        if (selected != null) {
            Box(
                Modifier.padding(end = 10.dp).size(24.dp).clip(CircleShape)
                    .border(2.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) { if (selected) Icon(GrablyIcons.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp)) }
        } else {
            GrablyIconButton(GrablyIcons.MoreVert, str.more, onMore, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ItemMenu(
    task: DownloadTask,
    onDismiss: () -> Unit,
    onConvert: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    val str = strings()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumb(task, Modifier.width(100.dp).aspectRatio(16f / 9f))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                task.sourceHost?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
            GrablyIconButton(GrablyIcons.Edit, str.rename, {
                onRename()
                onDismiss()
            }, container = MaterialTheme.colorScheme.surfaceContainerHigh)
        }
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
        fun go(a: () -> Unit) = {
            a()
            onDismiss()
        }
        if (task.type == ContentType.VIDEO) {
            MenuRow(GrablyIcons.AudioFile, str.convertToAudio, Color(0xFFFF8A3D), go(onConvert))
        }
        MenuRow(GrablyIcons.Share, str.share, GrablyColors.Success, go(onShare))
        MenuRow(GrablyIcons.OpenInNew, str.openWith, Color(0xFF4C8DFF), go(onOpenWith))
        MenuRow(GrablyIcons.Delete, str.deleteFile, MaterialTheme.colorScheme.error, go(onDelete))
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).pressable(scaleDown = 0.98f, onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint = tint, size = 38.dp)
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp))
    }
}
