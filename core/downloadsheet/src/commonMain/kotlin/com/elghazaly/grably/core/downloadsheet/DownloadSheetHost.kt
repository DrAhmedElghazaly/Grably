package com.elghazaly.grably.core.downloadsheet

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.elghazaly.grably.core.common.Format
import com.elghazaly.grably.core.designsystem.Badge
import com.elghazaly.grably.core.designsystem.GrablyIconButton
import com.elghazaly.grably.core.designsystem.PillButton
import com.elghazaly.grably.core.designsystem.Strings
import com.elghazaly.grably.core.designsystem.flatPlaceholder
import com.elghazaly.grably.core.designsystem.icon.GrablyIcons
import com.elghazaly.grably.core.designsystem.ltr
import com.elghazaly.grably.core.designsystem.pressable
import com.elghazaly.grably.core.designsystem.strings
import com.elghazaly.grably.core.model.DownloadOption
import com.elghazaly.grably.core.model.FormatKind
import com.elghazaly.grably.core.ui.CornerLabel
import com.elghazaly.grably.core.ui.ErrorBox
import com.elghazaly.grably.core.ui.Thumbnail
import com.elghazaly.grably.core.ui.rememberStorageAccess
import com.elghazaly.grably.core.ui.rememberToaster
import com.elghazaly.grably.core.ui.show
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** Place once near the root; shows the format picker whenever [DownloadSheetController.open] is called. */
@Composable
fun DownloadSheetHost(
    onDownloadStarted: () -> Unit = {},
    onOpenInBrowser: ((String) -> Unit)? = null,
    /**
     * Called when the quick lookup found nothing: the caller loads the page in a real (invisible) browser, the
     * same way a pasted link is opened, and reopens the sheet with what it finds.
     */
    onDeepSearch: ((String) -> Unit)? = null,
    /** "Open" in the "already downloaded" dialog: show that download (Play tab, or Downloading if unfinished). */
    onOpenExisting: (com.elghazaly.grably.core.model.DownloadTask) -> Unit = {},
) {
    val str = strings()
    val controller = koinInject<DownloadSheetController>()
    val target by controller.target.collectAsStateWithLifecycle()
    val t = target ?: return
    val vm = koinViewModel<DownloadSheetViewModel>()
    LaunchedEffect(t) { vm.load(t) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val toast = rememberToaster()
    val playlist = t as? SheetTarget.Playlist
    val bulk = koinInject<BulkDownloader>()
    val hostScope = androidx.compose.runtime.rememberCoroutineScope()
    val storage = rememberStorageAccess()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showAll by remember(t) { mutableStateOf(false) }
    // Optional cut (YouTube): the part of the video to download, in ms; null = all of it.
    var cut by remember(t) { mutableStateOf<LongRange?>(null) }
    val durationMs = ui.durationSec * 1000
    var deepSearching by remember(t) { mutableStateOf(t is SheetTarget.Page && t.browserFirst && onDeepSearch != null) }
    val notFound = !ui.loading && ui.options.isEmpty() && ui.error != null && !ui.isLive && !ui.gone && t is SheetTarget.Page
    LaunchedEffect(t, notFound) {
        val page = ui.pageUrl ?: (t as? SheetTarget.Page)?.url
        if (!notFound || onDeepSearch == null || page == null) return@LaunchedEffect
        deepSearching = true
        onDeepSearch(page)
        // The browser reopens the sheet with a new target when it finds the video; otherwise show the error.
        kotlinx.coroutines.delay(35_000)
        deepSearching = false
    }
    // Subtitle languages ticked in the sheet; saved as .srt beside the video.
    var pickedSubs by remember(t) { mutableStateOf<Set<String>>(emptySet()) }
    // Quality the user explicitly tapped in this sheet; committed to the session only when they download.
    var userPickedHeight by remember(t) { mutableStateOf<Int?>(null) }
    // Auto subtitles (Settings, off by default): Arabic original, Arabic auto, English original, English auto.
    val sheetPrefs = koinInject<com.elghazaly.grably.core.data.SettingsRepository>()
    val autoSubs by remember(sheetPrefs) { sheetPrefs.settings.map { it.autoSubtitles } }.collectAsStateWithLifecycle(false)
    var autoSubsApplied by remember(t) { mutableStateOf(false) }
    LaunchedEffect(autoSubs, ui.subtitles) {
        if (!autoSubs || autoSubsApplied || ui.subtitles.isEmpty()) return@LaunchedEffect
        autoSubsApplied = true
        fun lang(tr: com.elghazaly.grably.core.model.SubtitleTrack) = tr.language.substringBefore('-').lowercase()
        val pick = listOf("ar" to false, "ar" to true, "en" to false, "en" to true)
            .firstNotNullOfOrNull { (l, auto) -> ui.subtitles.firstOrNull { lang(it) == l && it.autoGenerated == auto } }
        if (pick != null && pickedSubs.isEmpty()) pickedSubs = setOf(pick.language)
    }
    // Android 10 and older need storage permission before saving into Downloads.
    var pending by remember { mutableStateOf<DownloadOption?>(null) }
    val askStorage = {
        storage.request { granted ->
            val o = pending
            pending = null
            if (!granted) {
                toast.show(str.noLinkFound, true)
            } else if (o != null) {
                vm.download(o, cut, subtitleLanguages = pickedSubs.toList())
                toast.show(str.addedToDownloads)
                controller.dismiss()
                onDownloadStarted()
            }
        }
    }

    // Optional multi-language audio track override (e.g. MrBeast Bangla/Hindi/English dubbed tracks).
    var selectedAudioTrack by remember(t) { mutableStateOf<com.elghazaly.grably.core.model.AudioTrackOption?>(null) }
    val applyAudioTrack = { o: DownloadOption ->
        val track = selectedAudioTrack
        if (track == null) {
            o
        } else if (o.kind == FormatKind.AUDIO) {
            o.copy(url = track.url, title = "${o.title} (${track.label})")
        } else if (o.audioUrl != null) {
            o.copy(audioUrl = track.url, label = listOfNotNull(o.label, track.label).joinToString(" · "))
        } else {
            o
        }
    }

    var playlistDup by remember(t) { mutableStateOf<Pair<Int, DownloadOption>?>(null) }
    val downloadNow = start@{ o: DownloadOption, forceDuplicates: Boolean ->
        userPickedHeight?.let { SessionQuality.height = it }
        if (playlist != null) {
            val quality = when {
                o.kind == FormatKind.AUDIO -> BatchQuality.AUDIO
                o.height > 0 -> BatchQuality.entries.firstOrNull { it.height == o.height } ?: BatchQuality.BEST
                else -> BatchQuality.BEST
            }
            bulk.start(
                name = playlist.title,
                urls = playlist.urls,
                quality = quality,
                positions = playlist.positions,
                numbered = true,
                subtitleLanguages = pickedSubs.toList(),
                audioTrackLabel = selectedAudioTrack?.label,
                forceDuplicates = forceDuplicates,
            )
            toast.show(str.addedToDownloads)
            controller.dismiss()
            playlist.onDownloadStarted()
            onDownloadStarted()
            return@start
        }
        val finalOpt = applyAudioTrack(o)
        if (!storage.granted()) {
            pending = finalOpt
            askStorage()
            return@start
        }
        vm.download(finalOpt, cut, subtitleLanguages = pickedSubs.toList())
        toast.show(str.addedToDownloads)
        controller.dismiss()
        onDownloadStarted()
    }
    var later by remember(t) { mutableStateOf<DownloadOption?>(null) }
    later?.let { o ->
        DownloadLaterDialog(onDismiss = { later = null }) { startAfter, wifiOnly ->
            userPickedHeight?.let { SessionQuality.height = it }
            later = null
            if (!storage.granted()) {
                pending = o
                askStorage()
                return@DownloadLaterDialog
            }
            vm.download(o, cut, startAfter, wifiOnly, pickedSubs.toList())
            toast.show(if (wifiOnly && startAfter == 0L) str.waitingWifi else str.scheduled + " " + clockTime(startAfter))
            controller.dismiss()
            onDownloadStarted()
        }
    }
    // Same video in the same quality already saved (or still downloading): ask before downloading it again.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var duplicate by remember(t) { mutableStateOf<Pair<com.elghazaly.grably.core.model.DownloadTask, DownloadOption>?>(null) }
    val startDownload = { o: DownloadOption ->
        scope.launch {
            // A cut is its own file: no "already downloaded" question.
            val existing = if (cut != null || playlist != null) null else vm.existing(o)
            if (playlist != null) {
                val quality = when {
                    o.kind == FormatKind.AUDIO -> BatchQuality.AUDIO
                    o.height > 0 -> BatchQuality.entries.firstOrNull { it.height == o.height } ?: BatchQuality.BEST
                    else -> BatchQuality.BEST
                }
                val existingUrls = bulk.existingUrls(playlist.urls, quality)
                if (existingUrls.isEmpty()) downloadNow(o, false) else playlistDup = existingUrls.size to o
            } else if (existing != null) {
                duplicate = existing to o
            } else {
                downloadNow(o, false)
            }
        }
        Unit
    }
    duplicate?.let { (task, option) ->
        AlreadyDownloadedDialog(
            task = task,
            onOpen = {
                duplicate = null
                controller.dismiss()
                onOpenExisting(task)
            },
            onDownloadAgain = {
                duplicate = null
                downloadNow(option, true)
            },
            onDismiss = { duplicate = null },
        )
    }
    playlistDup?.let { (n, option) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { playlistDup = null },
            title = { Text(str.alreadyDownloaded) },
            text = { Text(str.duplicatesFound(n)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    playlistDup = null
                    downloadNow(option, false)
                }) { Text(str.skipDuplicates) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    playlistDup = null
                    downloadNow(option, true)
                }) { Text(str.downloadAgain) }
            },
        )
    }
    // A sensible choice is ready: ~720p video (or the best below it), else the first format.
    var selectedId by remember(t) { mutableStateOf<String?>(null) }
    val pick = { o: DownloadOption ->
        selectedId = o.id
        userPickedHeight = if (o.kind == FormatKind.VIDEO && o.height > 0) o.height else null
    }
    val musicOnly = (t as? SheetTarget.Page)?.audioOnly == true
    val platform = com.elghazaly.grably.core.common.Urls.platformOf(ui.pageUrl ?: (t as? SheetTarget.Page)?.url)
    val isYouTube = platform == com.elghazaly.grably.core.common.Platform.YOUTUBE
    // Entry-point audit log (paste / share / Morphe external): which door, which layout.
    LaunchedEffect(t, ui.pageUrl, ui.options.size) {
        if (ui.options.isNotEmpty()) {
            com.elghazaly.grably.core.common.GrablyLog.i(
                "Sheet",
                "target=$t pageUrl=${ui.pageUrl} platform=$platform isYouTube=$isYouTube options=${ui.options.size}",
            )
        }
    }
    // Formats of one video get an MP3 choice too (a post's photos and videos don't).
    val options = remember(ui.options, ui.items, ui.durationSec, musicOnly) {
        val base = if (ui.items) ui.options else withMp3(ui.options, ui.durationSec)
        if (musicOnly) base.filter { it.kind == FormatKind.AUDIO }.ifEmpty { base } else base
    }
    val cuttableOptions = options.filter { it.protocol == com.elghazaly.grably.core.model.StreamProtocol.HTTP && !it.extractAudio && it.ext != "mp3" }
    val choices = if (cut != null) cuttableOptions else options
    val prefs = koinInject<com.elghazaly.grably.core.data.SettingsRepository>()
    val preferred by remember(prefs) { prefs.settings.map { it.defaultQuality } }.collectAsStateWithLifecycle("P720")
    val fallbackToLower by remember(prefs) { prefs.settings.map { it.fallbackToLower } }.collectAsStateWithLifecycle(true)
    // Session quality (changed + downloaded earlier this process) wins over the settings default.
    val effectiveQuality = SessionQuality.height?.let { "P$it" } ?: preferred
    val selected = choices.firstOrNull { it.id == selectedId }
        ?: if (musicOnly) {
            choices.firstOrNull { it.ext != "mp3" } ?: choices.firstOrNull()
        } else {
            defaultChoice(choices, effectiveQuality, fallbackToLower)
        }
    // A post's photos and videos: all of them ticked to start with.
    var picked by remember(t, ui.options) { mutableStateOf(ui.options.map { it.id }.toSet()) }
    val downloadPicked = start@{
        val chosen = ui.options.filter { it.id in picked }
        if (chosen.isEmpty()) return@start
        if (!storage.granted()) {
            askStorage()
            return@start
        }
        vm.downloadItems(chosen)
        toast.show(str.addedToDownloads)
        controller.dismiss()
        onDownloadStarted()
    }

    ModalBottomSheet(
        onDismissRequest = controller::dismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            AnimatedContent(showAll, label = "formats") { all ->
                Column(Modifier.fillMaxWidth()) {
                    if (all) {
                        Row(Modifier.padding(start = 8.dp, end = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            GrablyIconButton(GrablyIcons.ArrowBack, str.back, { showAll = false })
                            Text(
                                str.allFormats,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    } else if (!ui.loading && !deepSearching) {
                        if (playlist != null) {
                            Row(
                                Modifier.padding(start = 8.dp, end = 20.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GrablyIconButton(GrablyIcons.ArrowBack, str.back, {
                                    controller.dismiss()
                                    playlist.onBack()
                                })
                                Text(
                                    "${str.playlist} · ${str.videos(playlist.urls.size)}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Header(
                            ui,
                            onCut = if (ui.cuttable && ui.options.isNotEmpty() && durationMs > 0) {
                                (
                                    {
                                        cut = if (cut == null) 0L..durationMs else null
                                    }
                                    )
                            } else {
                                null
                            },
                            cutting = cut != null,
                        )
                        cut?.let { c -> CutPanel(c, durationMs, onChange = { cut = it }, onClose = { cut = null }) }
                    }
                    when {
                        ui.loading -> SheetSkeleton(null)
                        deepSearching -> SheetSkeleton(null)
                        ui.options.isEmpty() -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            ErrorBox(
                                str.noVideoFound,
                                if (ui.isLive) null else vm::retry,
                                Modifier.fillMaxWidth().heightIn(min = 180.dp),
                            )
                            if (ui.report.isNotEmpty()) TechDetails(ui.report)
                            val page = ui.pageUrl
                            if (onOpenInBrowser != null && page != null && !ui.isLive) {
                                PillButton(
                                    "Open in browser",
                                    {
                                        controller.dismiss()
                                        onOpenInBrowser(page)
                                    },
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                )
                            }
                        }
                        ui.items -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            item { SectionLabel(if (ui.options.size > 1) "${ui.options.size} items in this post" else "In this post") }
                            items(ui.options, key = { it.id }) { o ->
                                ItemRow(o, o.id in picked) { picked = if (o.id in picked) picked - o.id else picked + o.id }
                            }
                        }
                        else -> {
                            // One quality grid for every video whose heights are known, whatever site or
                            // entry point (paste, share, Morphe external). The old list layout remains only
                            // for music-only and unknown-height files (e.g. Facebook SD/HD), where a
                            // height grid would lie. Layout must never depend on platform detection:
                            // a missed detection used to render the pre-fix sheet (top qualities,
                            // unsorted audio, no subtitles) from Morphe's external-downloader intent.
                            val list = if (all) ordered(choices) else quickPicks(choices)
                            val videoAll = ordered(
                                choices,
                            ).filter { it.kind == FormatKind.VIDEO }.distinctBy { it.height }.sortedByDescending { it.height }
                            val audioQuick = audioChips(choices)
                            if (!musicOnly && !all && videoAll.isNotEmpty() && videoAll.all { it.height > 0 }) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                                    Text(
                                        str.quality,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                                    )
                                    // Window anchored low: the 6 lowest qualities, descending top-left to
                                    // bottom-right (1080..144, or 1440..240 when 144 is missing).
                                    // Anything higher lives in All formats.
                                    val gridItems = videoAll.takeLast(6)
                                    gridItems.chunked(3).forEach { row ->
                                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            row.forEach { o ->
                                                val active = o.id == selected?.id
                                                val sz = o.shownSize()
                                                Column(
                                                    Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(16.dp))
                                                        .background(
                                                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        )
                                                        .pressable(scaleDown = 0.95f, onClick = { pick(o) })
                                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        Text(
                                                            "${o.height}p",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (active) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        qualityBadge(o.height)?.let { badge ->
                                                            Text(
                                                                badge,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (active) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        if (sz > 0) ltr("~${Format.bytes(sz)}") else o.ext.uppercase(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (active) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(top = 2.dp),
                                                    )
                                                }
                                            }
                                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                        }
                                    }
                                    if (ui.audioTracks.size > 1) {
                                        Text(
                                            str.audioLanguage,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                                        )
                                        androidx.compose.foundation.lazy.LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                        ) {
                                            items(ui.audioTracks, key = { it.id }) { tr ->
                                                val isPicked = selectedAudioTrack?.id == tr.id || (selectedAudioTrack == null && tr.isOriginal)
                                                Box(
                                                    Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .background(
                                                            if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        )
                                                        .pressable(scaleDown = 0.94f, onClick = { selectedAudioTrack = tr })
                                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                                ) {
                                                    Text(
                                                        tr.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isPicked) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (audioQuick.isNotEmpty()) {
                                        Text(
                                            str.audio,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
                                        )
                                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            audioQuick.forEach { o ->
                                                val active = o.id == selected?.id
                                                val sz = o.shownSize()
                                                Column(
                                                    Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(
                                                            if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        )
                                                        .pressable(scaleDown = 0.95f, onClick = { pick(o) })
                                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                                ) {
                                                    Text(
                                                        shortName(o, str),
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (active) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                    )
                                                    if (sz > 0) {
                                                        Text(
                                                            ltr("~${Format.bytes(sz)}"),
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = if (active) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    if (ui.subtitles.isNotEmpty()) {
                                        Text(
                                            str.subtitles,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                                        )
                                        // One chip per language (own captions before auto), horizontal scroll, tap adds/removes.
                                        val subTracks = ui.subtitles.groupBy { it.language }
                                            .map { (_, tracks) -> tracks.minByOrNull { it.autoGenerated }!! }
                                            .sortedWith(
                                                compareBy(
                                                    { it.language.substringBefore('-').lowercase() !in setOf("ar", "en") },
                                                    { it.label.lowercase() },
                                                ),
                                            )
                                        androidx.compose.foundation.lazy.LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                        ) {
                                            items(subTracks, key = { it.language }) { track ->
                                                val isPicked = track.language in pickedSubs
                                                Box(
                                                    Modifier
                                                        .clip(RoundedCornerShape(50))
                                                        .background(
                                                            if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                                        )
                                                        .pressable(scaleDown = 0.94f, onClick = {
                                                            pickedSubs = if (isPicked) pickedSubs - track.language else pickedSubs + track.language
                                                        })
                                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                                ) {
                                                    Text(
                                                        track.label + if (track.autoGenerated) " (${str.auto})" else "",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (isPicked) androidx.compose.ui.graphics.Color.Black else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().pressable(scaleDown = 0.99f, onClick = { showAll = true }).padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${str.allFormats} (${ordered(choices).size})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            GrablyIcons.ChevronRight,
                                            null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            } else {
                                LazyColumn(Modifier.heightIn(max = if (all) 470.dp else 380.dp)) {
                                    val audio = list.filter { it.kind == FormatKind.AUDIO }
                                    val video = list.filter { it.kind == FormatKind.VIDEO }
                                    if (audio.isNotEmpty()) {
                                        item { SectionLabel(str.audio) }
                                        items(audio, key = { it.id }) { OptionRow(it, all, it.id == selected?.id) { pick(it) } }
                                    }
                                    if (video.isNotEmpty() && !musicOnly) {
                                        item { SectionLabel(str.video) }
                                        items(video, key = { it.id }) { OptionRow(it, all, it.id == selected?.id) { pick(it) } }
                                    }
                                    if (!all && choices.size > list.size) {
                                        item {
                                            Row(
                                                Modifier.fillMaxWidth().padding(top = 4.dp).pressable(scaleDown = 0.99f, onClick = { showAll = true })
                                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    str.moreFormats,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    "${str.all} ${ordered(choices).size}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Icon(
                                                    GrablyIcons.ChevronRight,
                                                    null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (!ui.loading && !deepSearching && ui.items && ui.options.isNotEmpty()) {
                val n = picked.size
                PillButton(
                    when {
                        ui.options.size == 1 -> str.download
                        n == ui.options.size -> "${str.downloadAll} ($n)"
                        else -> "${str.download} $n ${str.items}"
                    },
                    { downloadPicked() },
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp),
                    icon = GrablyIcons.Download,
                    enabled = n > 0,
                )
            } else if (!ui.loading && !deepSearching && selected != null) {
                val size = selected.shownSize()
                val c = cut
                val shown = if (c != null && durationMs > 0 && size > 0) (size * ((c.last - c.first).toDouble() / durationMs)).toLong() else size
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillButton(
                        // The cut's times are in the panel above; the button only says it's a cut.
                        (
                            if (playlist != null) {
                                "${str.download} · ${str.videos(playlist.urls.size)} · "
                            } else if (c != null) {
                                "${str.downloadCut} · "
                            } else {
                                "${str.download} · "
                            }
                            ) + shortName(selected, str) +
                            (if (shown > 0) " · " + (if (c != null) "~" else "") + Format.bytes(shown) else ""),
                        { startDownload(selected) },
                        Modifier.weight(1f),
                        icon = GrablyIcons.Download,
                    )
                    if (playlist == null) {
                        GrablyIconButton(
                            GrablyIcons.Schedule,
                            str.downloadLater,
                            { later = selected },
                            Modifier.padding(start = 8.dp),
                            container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The format the sheet starts on, from Settings → Download → Default quality ("P144".."P1080", "BEST")
 * or the session quality. Exact height if present; otherwise [fallbackToLower] picks the nearest lower
 * (nearest higher when there is no lower), unchecked picks the nearest higher (nearest lower when there
 * is no higher). Video only — audio is never a default. Unknown heights fall back to the middle video.
 */
internal fun defaultChoice(all: List<DownloadOption>, preference: String = "P720", fallbackToLower: Boolean = true): DownloadOption? {
    val video = ordered(all).filter { it.kind == FormatKind.VIDEO }
    if (video.isEmpty()) return all.firstOrNull()
    if (preference == "BEST") return video.maxByOrNull { it.height } ?: video.last()
    val wanted = preference.removePrefix("P").toIntOrNull() ?: 720
    val known = video.filter { it.height > 0 }
    if (known.isEmpty()) return video[video.size / 2]
    known.lastOrNull { it.height == wanted }?.let { return it }
    val lower = known.filter { it.height < wanted }.maxByOrNull { it.height }
    val higher = known.filter { it.height > wanted }.minByOrNull { it.height }
    return if (fallbackToLower) lower ?: higher else higher ?: lower
}

/**
 * Quality changed + downloaded in this process; the next sheet preselects it.
 * In-memory only — process death resets to the settings default.
 */
object SessionQuality {
    var height: Int? = null
}

/** "Audio only" from a video shows about an eighth of the video's size; formats made from it carry their own estimate. */
private fun DownloadOption.shownSize(): Long = if (extractAudio && totalSize > 0 && ext !in setOf("mp3", "flac", "wav", "aac", "opus")) totalSize / 8 else totalSize

/** "720p", "HD", "M4A" — what the Download button says. */
private fun shortName(o: DownloadOption, str: Strings): String = when {
    o.kind == FormatKind.VIDEO && o.height > 0 -> "${o.height}p"
    o.title == "Fast" && o.bitrate > 0 -> "${str.fast} (${o.bitrate}K)"
    o.title == "Fast" -> str.fast
    else -> o.title.substringAfterLast('(', "").substringBefore(')').takeIf { it.isNotBlank() && it.length <= 8 }
        ?: o.title.substringBefore(" (").take(14)
}

/** Flat solid placeholder shaped like the sheet while it loads. */
@Composable
private fun SheetSkeleton(caption: String?) {
    val bone = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(104.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(bone).flatPlaceholder())
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Box(Modifier.fillMaxWidth(0.9f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(bone).flatPlaceholder())
                Box(Modifier.padding(top = 8.dp).fillMaxWidth(0.6f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(bone).flatPlaceholder())
            }
        }
        Spacer(Modifier.height(18.dp))
        repeat(4) { i ->
            Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(bone).flatPlaceholder())
                Box(
                    Modifier.padding(
                        start = 14.dp,
                    ).width(if (i % 2 == 0) 120.dp else 150.dp).height(13.dp).clip(RoundedCornerShape(7.dp)).background(bone).flatPlaceholder(),
                )
                Spacer(Modifier.weight(1f))
                Box(Modifier.width(48.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(bone).flatPlaceholder())
                Box(Modifier.padding(start = 14.dp).size(20.dp).clip(CircleShape).background(bone).flatPlaceholder())
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(bone).flatPlaceholder())
        caption?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp),
            )
        }
    }
}

/**
 * Lowest to highest quality. Some sites don't say a file's resolution (Facebook's SD/HD files), so when every
 * video's size is known, size decides; otherwise resolution does.
 */
private fun ordered(all: List<DownloadOption>): List<DownloadOption> {
    val audio = sortedAudio(all)
    val video = all.filter { it.kind == FormatKind.VIDEO }
    val sorted = if (video.isNotEmpty() && video.all { it.totalSize > 0 }) video.sortedBy { it.totalSize } else video.sortedBy { it.height }
    return audio + sorted
}

/** Like SnapTube: the two best audio formats and three videos (low, middle, best — up to 4K). "More formats" lists all. */
private fun quickPicks(all: List<DownloadOption>): List<DownloadOption> {
    val audio = audioChips(all)
    val video = ordered(all).filter { it.kind == FormatKind.VIDEO }
    if (video.size <= 3) return audio + video
    val byHeight = video.all { it.height > 0 }
    val low = if (byHeight) video.lastOrNull { it.height <= 360 } ?: video.first() else video.first()
    val mid = if (byHeight) video.lastOrNull { it.height in 361..720 } ?: video[video.size / 2] else video[video.size / 2]
    val picks = listOf(low, mid, video.last()).distinct()
    val filled = if (picks.size < 3) picks + (video - picks.toSet()).take(3 - picks.size) else picks
    return audio + filled.sortedBy { video.indexOf(it) }
}

/** Collapsible diagnostics so users can tell us exactly why a site failed. */
@Composable
private fun TechDetails(report: List<String>) {
    val str = strings()
    var open by remember { mutableStateOf(false) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val toast = rememberToaster()
    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).pressable(onClick = { open = !open }).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(GrablyIcons.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(str.techDetails, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
            Icon(GrablyIcons.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) {
            val text = report.joinToString("\n")
            Text(
                text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().clip(
                    RoundedCornerShape(12.dp),
                ).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp),
            )
            Text(
                str.copyDetails,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).pressable(onClick = {
                    clipboard.setText(androidx.compose.ui.text.AnnotatedString(text))
                    toast.show(str.copied)
                }).padding(8.dp),
            )
        }
    }
}

@Composable
private fun Header(ui: SheetUi, onCut: (() -> Unit)? = null, cutting: Boolean = false) {
    Row(
        Modifier.padding(start = 20.dp, end = if (onCut != null) 8.dp else 20.dp, top = 2.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(ui.thumbnail, Modifier.width(104.dp).aspectRatio(16f / 9f), corner = 12) { CornerLabel(Format.duration(ui.durationSec)) }
        Column(Modifier.padding(start = 14.dp).weight(1f)) {
            Text(
                ui.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            ui.pageUrl?.let { u ->
                com.elghazaly.grably.core.common.Urls.host(u)?.removePrefix("www.")?.let { host ->
                    Text(
                        host,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
        }
        // Small and quiet on purpose: cutting is an extra, not the main action.
        if (onCut != null) {
            GrablyIconButton(
                GrablyIcons.ContentCut,
                if (cutting) "Download the whole video" else "Cut: download only a part",
                onCut,
                tint = if (cutting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                container = if (cutting) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                size = 40.dp,
                iconSize = 20.dp,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 10.dp, bottom = 2.dp),
    )
}

/** Extractor titles are English; Arabic UI shows quality numbers / سريع instead. */
private fun displayTitle(o: DownloadOption, str: Strings): String = when {
    o.title == "Fast" && o.bitrate > 0 -> "${str.fast} (${o.bitrate}K)"
    o.title == "Fast" -> str.fast
    o.kind == FormatKind.VIDEO && o.height > 0 && str !== com.elghazaly.grably.core.designsystem.EnStrings -> "${o.height}p"
    else -> o.title
}

/** One-line hint under a format in the full list (what it's good for). */
@Composable
private fun hint(o: DownloadOption): String = when {
    o.kind == FormatKind.AUDIO -> when (o.ext) {
        "m4a" -> strings().hintM4a
        "mp3" -> strings().hintMp3
        else -> "${o.ext.uppercase()} ${strings().audio}"
    }
    o.height in 1..480 -> strings().hintLow
    o.height in 481..720 -> strings().hintMid
    o.height in 721..1100 -> strings().hintHigh
    o.height > 1100 -> strings().hintBest
    else -> o.info
}

@Composable
private fun OptionRow(o: DownloadOption, detailed: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val audio = o.kind == FormatKind.AUDIO
    val tint = if (audio) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent
    Row(
        Modifier.fillMaxWidth().background(bg).pressable(scaleDown = 0.99f, haptic = true, onClick = onSelect)
            .heightIn(min = if (detailed) 58.dp else 50.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (audio) GrablyIcons.MusicNote else GrablyIcons.PlayCircle, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    displayTitle(o, strings()),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                qualityBadge(o.height)?.let { Badge(it, Modifier.padding(start = 6.dp), color = MaterialTheme.colorScheme.primary) }
            }
            if (detailed) {
                Text(
                    hint(o),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val size = o.shownSize()
        Text(
            if (size > 0) ltr((if (o.extractAudio) "~" else "") + Format.bytes(size)) else "",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        // Radio mark: filled with a check when chosen.
        Box(
            Modifier.size(
                20.dp,
            ).clip(CircleShape).background(if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                .then(if (selected) Modifier else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(GrablyIcons.Check, null, tint = androidx.compose.ui.graphics.Color.Black, modifier = Modifier.size(14.dp))
        }
    }
}

/** One photo or video of a post, with its picture and a tick box. */
@Composable
private fun ItemRow(o: DownloadOption, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(scaleDown = 0.99f, haptic = true, onClick = onToggle).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(o.thumbnail, Modifier.size(56.dp), corner = 10) {
            if (o.kind == FormatKind.VIDEO) {
                Icon(
                    GrablyIcons.PlayCircle,
                    null,
                    tint = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier.align(Alignment.Center).size(22.dp),
                )
            }
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(displayTitle(o, strings()), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(o.info, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(
            Modifier.size(
                22.dp,
            ).clip(
                RoundedCornerShape(6.dp),
            ).background(if (checked) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                .then(if (checked) Modifier else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))),
            contentAlignment = Alignment.Center,
        ) { if (checked) Icon(GrablyIcons.Check, null, tint = androidx.compose.ui.graphics.Color.Black, modifier = Modifier.size(16.dp)) }
    }
}

/** "Already downloaded — download it again?" with the existing file shown, like other downloaders. */
@Composable
private fun AlreadyDownloadedDialog(
    task: com.elghazaly.grably.core.model.DownloadTask,
    onOpen: () -> Unit,
    onDownloadAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val done = task.status == com.elghazaly.grably.core.model.DownloadStatus.COMPLETED
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 0.dp,
        ) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (done) strings().alreadyDownloaded else strings().alreadyDownloading,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    if (done) "Do you want to download it again?" else "It's in your downloads now. Download another copy?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
                Row(
                    Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumbnail(task.thumbnail, Modifier.width(88.dp).aspectRatio(16f / 9f), corner = 10)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(
                            task.title + (task.quality?.let { " ($it)" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(
                            task.durationSec.takeIf { it > 0 }?.let { Format.duration(it) },
                            task.totalBytes.takeIf { it > 0 }?.let { Format.bytes(it) },
                        ).joinToString("  ·  ")
                        if (meta.isNotEmpty()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
                Row(
                    Modifier.padding(top = 18.dp).fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                ) {
                    PillButton(if (done) strings().open else strings().view, onOpen, Modifier.weight(1f), secondary = true)
                    PillButton(strings().downloadAgain, onDownloadAgain, Modifier.weight(1.9f))
                }
            }
        }
    }
}

/**
 * Choosing the part of the video to download: a range slider over the whole video, and the start and end as times that
 * can be typed exactly (1:23, 1:02:03).
 */
@Composable
private fun CutPanel(range: LongRange, durationMs: Long, onChange: (LongRange) -> Unit, onClose: () -> Unit) {
    val minLen = minOf(1000L, durationMs)
    Column(
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(GrablyIcons.ContentCut, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Text(
                "${strings().cut} · ${clipTime(range.last - range.first)}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            GrablyIconButton(
                GrablyIcons.Close,
                strings().cancel,
                onClose,
                size = 36.dp,
                iconSize = 18.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        androidx.compose.material3.RangeSlider(
            value = range.first.toFloat()..range.last.toFloat(),
            onValueChange = { v ->
                val a = v.start.toLong().coerceIn(0, durationMs - minLen)
                val b = v.endInclusive.toLong().coerceIn(a + minLen, durationMs)
                onChange(a..b)
            },
            valueRange = 0f..durationMs.toFloat(),
            modifier = Modifier.padding(end = 8.dp),
        )
        Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeField(strings().start, range.first, Modifier.weight(1f)) { ms -> onChange(ms.coerceIn(0, range.last - minLen)..range.last) }
            Text("–", modifier = Modifier.padding(horizontal = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TimeField(strings().end, range.last, Modifier.weight(1f)) { ms -> onChange(range.first..ms.coerceIn(range.first + minLen, durationMs)) }
        }
    }
}

/** A time the user can type ("1:23"); applied when it's a valid time, reset to [ms] when left invalid. */
@Composable
private fun TimeField(label: String, ms: Long, modifier: Modifier, onSet: (Long) -> Unit) {
    var text by remember { mutableStateOf(clipTime(ms)) }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(ms) { if (!editing) text = clipTime(ms) }
    androidx.compose.material3.OutlinedTextField(
        value = text,
        onValueChange = { v ->
            text = v.filter { it.isDigit() || it == ':' }.take(9)
            parseClipTime(text)?.let(onSet)
        },
        label = { Text(label) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        modifier = modifier.onFocusChanged { f ->
            editing = f.isFocused
            if (!f.isFocused) text = clipTime(ms)
        },
    )
}

private fun clockTime(at: Long) = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(at))

/** "Download later": when on Wi-Fi, in an hour, tonight at 1:00, or at a time picked on a clock. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DownloadLaterDialog(onDismiss: () -> Unit, onPick: (startAfter: Long, wifiOnly: Boolean) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    var wifi by remember { mutableStateOf(false) }
    if (picking) {
        val now = java.util.Calendar.getInstance()
        val state = androidx.compose.material3.rememberTimePickerState(now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE))
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(strings().startAt) },
            text = { androidx.compose.material3.TimePicker(state) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    onPick(com.elghazaly.grably.core.model.DownloadLater.at(state.hour, state.minute), wifi)
                }) { Text(strings().schedule) }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(strings().cancel) } },
        )
        return
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings().downloadLater) },
        text = {
            Column {
                LaterRow(strings().whenOnWifi, strings().savesMobileData) { onPick(0, true) }
                LaterRow(strings().inOneHour, null) { onPick(System.currentTimeMillis() + 3_600_000L, wifi) }
                LaterRow(strings().tonightAt + " " + clockTime(com.elghazaly.grably.core.model.DownloadLater.tonight()), strings().whileYouSleep) {
                    onPick(com.elghazaly.grably.core.model.DownloadLater.tonight(), wifi)
                }
                LaterRow(strings().pickTime, null) { picking = true }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(strings().onlyOnWifi, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(wifi, { wifi = it })
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(strings().cancel) } },
    )
}

@Composable
private fun LaterRow(title: String, hint: String?, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(
            RoundedCornerShape(12.dp),
        ).pressable(scaleDown = 0.98f, onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
