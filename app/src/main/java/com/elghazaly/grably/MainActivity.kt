package com.elghazaly.grably

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.elghazaly.grably.core.common.Permissions
import com.elghazaly.grably.core.common.Urls
import com.elghazaly.grably.core.data.LibraryRepository
import com.elghazaly.grably.core.data.SettingsRepository
import com.elghazaly.grably.core.designsystem.GrablyCard
import com.elghazaly.grably.core.designsystem.GrablyIconButton
import com.elghazaly.grably.core.designsystem.GrablyTopBar
import com.elghazaly.grably.core.designsystem.IconTile
import com.elghazaly.grably.core.designsystem.LocalStrings
import com.elghazaly.grably.core.designsystem.PillButton
import com.elghazaly.grably.core.designsystem.icon.GrablyIcons
import com.elghazaly.grably.core.designsystem.pressable
import com.elghazaly.grably.core.designsystem.strings
import com.elghazaly.grably.core.designsystem.stringsFor
import com.elghazaly.grably.core.downloadsheet.BatchQuality
import com.elghazaly.grably.core.downloadsheet.BulkDownloader
import com.elghazaly.grably.core.downloadsheet.DownloadSheetController
import com.elghazaly.grably.core.downloadsheet.DownloadSheetHost
import com.elghazaly.grably.core.downloadsheet.SessionQuality
import com.elghazaly.grably.core.model.AppSettings
import com.elghazaly.grably.core.model.DownloadStatus
import com.elghazaly.grably.core.model.ThemeMode
import com.elghazaly.grably.feature.library.DownloadingScreen
import com.elghazaly.grably.feature.library.LibraryScreen
import com.elghazaly.grably.ui.AppTheme
import com.elghazaly.grably.ui.FolderPickerDialog
import com.elghazaly.grably.ui.PlaylistSheet
import com.elghazaly.grably.ui.folderLabel
import com.elghazaly.grably.update.UpdateHost
import com.elghazaly.grably.update.UpdateManualCheck
import com.elghazaly.grably.update.Updater
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject

class MainActivity : ComponentActivity() {
    private val settings: SettingsRepository by inject()
    private val sheet: DownloadSheetController by inject()
    private var pending by mutableStateOf<Intent?>(null)
    private var playlistUrl by mutableStateOf<String?>(null)
    private var tab by mutableIntStateOf(0)
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val perms = (Permissions.notifications + Permissions.storageWrite).filterNot { Permissions.granted(this, arrayOf(it)) }
        if (perms.isNotEmpty()) permLauncher.launch(perms.toTypedArray())
        if (savedInstanceState == null) pending = intent
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
            AppTheme(s) {
                CompositionLocalProvider(
                    LocalStrings provides stringsFor(s.language),
                    LocalLayoutDirection provides if (s.language == "en") LayoutDirection.Ltr else LayoutDirection.Rtl,
                ) {
                    val str = strings()
                    // Flat solid bottom bar with real icons; no glass, no indicator pill.
                    val tabs = listOf(
                        Triple(str.download, GrablyIcons.Download, GrablyIcons.Download),
                        Triple(str.downloads, GrablyIcons.Library, GrablyIcons.LibraryFilled),
                        Triple(str.settings, GrablyIcons.Settings, GrablyIcons.SettingsFilled),
                    )
                    Scaffold(bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, tonalElevation = 0.dp) {
                            tabs.forEachIndexed { i, (label, icon, filled) ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { Icon(if (tab == i) filled else icon, label, Modifier.size(24.dp)) },
                                    label = { Text(label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        indicatorColor = Color.Transparent,
                                    ),
                                )
                            }
                        }
                    }) { pad ->
                        Box(Modifier.padding(pad)) {
                            when (tab) {
                                0 -> HomeScreen(onStarted = { tab = 1 }, onPlaylist = { playlistUrl = it })
                                1 -> DownloadsTab()
                                else -> SettingsScreen()
                            }
                        }
                    }
                    DownloadSheetHost(onDownloadStarted = { tab = 1 }, onOpenExisting = { tab = 1 })
                    UpdateHost()
                    playlistUrl?.let { u ->
                        PlaylistSheet(u, onDismiss = { playlistUrl = null }, onStarted = { tab = 1 })
                    }
                }
            }
            LaunchedEffect(pending) {
                val i = pending ?: return@LaunchedEffect
                pending = null
                handle(i)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pending = intent
    }

    private fun handle(intent: Intent) {
        // E2E-only loopback override for the updater endpoint (see Updater.testApiUrl).
        // Debug builds only: a public release must ignore this extra entirely.
        if (BuildConfig.DEBUG) {
            intent.getStringExtra("grably_update_api")?.let { Updater.testApiUrl = it }
        }
        if (intent.getStringExtra("open") == "downloads") {
            tab = 1
            return
        }
        intent.getStringExtra(EXTRA_PLAYLIST)?.let {
            playlistUrl = it
            return
        }
        val text = intent.getStringExtra(EXTRA_BULK) ?: intent.getStringExtra(Intent.EXTRA_TEXT) ?: intent.dataString ?: return
        val urls = Urls.extractUrls(text)
        when {
            urls.size > 1 -> {
                tab = 0
                BulkLinks.value = urls.joinToString("\n")
            }
            urls.size == 1 && Urls.youtubePlaylistId(urls[0]) != null -> playlistUrl = Urls.normalize(urls[0])
            urls.size == 1 -> sheet.open(Urls.normalize(urls[0]))
        }
    }

    companion object {
        const val EXTRA_BULK = "bulk_links"
        const val EXTRA_SHOW_SHEET = "show_sheet"
        const val EXTRA_PLAYLIST = "playlist_url"
    }
}

object BulkLinks {
    var value by mutableStateOf("")
}

@Composable
private fun HomeScreen(onStarted: () -> Unit, onPlaylist: (String) -> Unit) {
    val str = strings()
    val sheet = koinInject<DownloadSheetController>()
    val bulk = koinInject<BulkDownloader>()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf(BulkLinks.value) }
    val library = koinInject<LibraryRepository>()
    val settingsRepo = koinInject<SettingsRepository>()
    val appSettings by settingsRepo.settings.collectAsStateWithLifecycle(AppSettings())
    val allDownloads by library.downloads.collectAsStateWithLifecycle(emptyList())
    val recent = allDownloads.filter { it.status == DownloadStatus.COMPLETED && it.id !in appSettings.recentClearedIds }.take(5)
    LaunchedEffect(BulkLinks.value) { if (BulkLinks.value.isNotBlank()) link = BulkLinks.value }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(com.elghazaly.grably.R.drawable.ic_launcher_foreground),
                null,
                Modifier.size(36.dp),
            )
            Text(
                "Grably",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        OutlinedTextField(
            link,
            { link = it },
            Modifier.fillMaxWidth(),
            placeholder = { Text(str.pasteLink) },
            leadingIcon = { Icon(GrablyIcons.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            shape = RoundedCornerShape(16.dp),
            maxLines = 4,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    link = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                },
                Modifier.weight(1f).height(50.dp),
                shape = RoundedCornerShape(50),
            ) {
                Icon(GrablyIcons.ContentPaste, null, Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(str.paste)
            }
            PillButton(str.download, {
                val urls = Urls.extractUrls(link)
                when {
                    urls.isEmpty() -> Toast.makeText(context, str.noLinkFound, Toast.LENGTH_SHORT).show()
                    urls.size == 1 && Urls.youtubePlaylistId(urls[0]) != null -> onPlaylist(Urls.normalize(urls[0]))
                    urls.size == 1 -> sheet.open(Urls.normalize(urls[0]))
                    else -> {
                        // Bulk quality: session quality wins over the Settings default (never hardcoded).
                        val q = SessionQuality.height?.let { h -> BatchQuality.entries.firstOrNull { it.height == h } }
                            ?: runCatching { BatchQuality.valueOf(appSettings.defaultQuality) }.getOrDefault(BatchQuality.P720)
                        bulk.start(str.download, urls.map { Urls.normalize(it) }, q)
                        onStarted()
                    }
                }
            }, Modifier.weight(1f), icon = GrablyIcons.Download)
        }
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(str.recent, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                GrablyIconButton(
                    GrablyIcons.DeleteSweep,
                    str.clearRecent,
                    {
                        scope.launch {
                            settingsRepo.update { s ->
                                s.copy(recentClearedIds = (s.recentClearedIds + recent.map { it.id }).distinct().takeLast(200))
                            }
                        }
                    },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 36.dp,
                    iconSize = 20.dp,
                )
            }
            recent.forEach { task ->
                GrablyCard {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(task.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOfNotNull(
                                task.quality?.takeIf { it.isNotBlank() },
                                task.totalBytes.takeIf { it > 0 }?.let { "%.1f MB".format(it / 1048576.0) },
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DownloadsTab() {
    var downloading by remember { mutableStateOf(false) }
    if (downloading) DownloadingScreen { downloading = false } else LibraryScreen(onOpenDownloading = { downloading = true })
}

// ---- Settings: grouped, flat solid, download-only ----

@Composable
private fun SettingsScreen() {
    var page by remember { mutableStateOf<String?>(null) }
    BackHandler(page != null) { page = null }
    when (page) {
        "download" -> DownloadSettingsPage { page = null }
        "notifications" -> NotificationSettingsPage { page = null }
        "appearance" -> AppearanceSettingsPage { page = null }
        else -> SettingsHome { page = it }
    }
}

@Composable
private fun SettingsHome(open: (String) -> Unit) {
    val str = strings()
    val settings = koinInject<SettingsRepository>()
    val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Text(
            str.settings,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp),
        )
        GroupLabel(str.general)
        GrablyCard {
            NavRow(GrablyIcons.Download, str.downloadSettings, str.downloadSettingsSub) { open("download") }
            RowDivider()
            NavRow(GrablyIcons.Notifications, str.notificationSettings, null) { open("notifications") }
            RowDivider()
            NavRow(GrablyIcons.Palette, str.appearance, themeLabel(s.themeMode)) { open("appearance") }
        }
        GroupLabel(str.about)
        GrablyCard {
            Column(Modifier.padding(16.dp)) {
                Text("Grably " + com.elghazaly.grably.BuildConfig.VERSION_NAME, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    str.credit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RowDivider()
            NavRow(GrablyIcons.Refresh, str.checkForUpdates, null) { UpdateManualCheck.request() }
        }
    }
}

@Composable
private fun DownloadSettingsPage(onBack: () -> Unit) {
    val str = strings()
    val settings = koinInject<SettingsRepository>()
    val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var dialog by remember { mutableStateOf<String?>(null) }
    fun update(f: (AppSettings) -> AppSettings) = scope.launch { settings.update(f) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        GrablyTopBar(str.downloadSettings, onBack)
        GroupLabel(str.storage)
        GrablyCard {
            NavRow(GrablyIcons.Folder, str.downloadPath, folderLabel(context, s.downloadDir)) { dialog = "path" }
        }
        GroupLabel(str.downloads)
        GrablyCard {
            NavRow(GrablyIcons.Hd, str.defaultQuality, qualityLabel(s.defaultQuality)) { dialog = "quality" }
            RowDivider()
            SwitchRow(GrablyIcons.Hd, str.fallbackToLower, s.fallbackToLower) { v -> update { it.copy(fallbackToLower = v) } }
            RowDivider()
            SwitchRow(GrablyIcons.Subtitles, str.autoSubtitles, s.autoSubtitles, str.autoSubtitlesSub) { v -> update { it.copy(autoSubtitles = v) } }
        }
        GroupLabel(str.network)
        GrablyCard {
            NavRow(GrablyIcons.Downloading, str.maxTasks, "${str.tasksWifi}: ${s.maxTasksWifi} · ${str.tasksMobile}: ${s.maxTasksMobile}") { dialog = "tasks" }
            RowDivider()
            NavRow(GrablyIcons.Speed, str.speedLimit, speedLabel(s.speedLimitKbps)) { dialog = "speed" }
            RowDivider()
            NavRow(GrablyIcons.Downloading, str.connectionsPerFile, if (s.connectionsPerFile == 0) str.connectionsAuto else "${s.connectionsPerFile}") { dialog = "connections" }
            RowDivider()
            SwitchRow(GrablyIcons.SignalCellular, str.viaMobileData, s.allowMobileData) { v -> update { it.copy(allowMobileData = v) } }
        }
    }
    when (dialog) {
        "path" -> FolderPickerDialog(s.downloadDir, onPick = { p ->
            update { it.copy(downloadDir = p) }
            dialog = null
        }, onDismiss = { dialog = null })
        "quality" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(str.defaultQuality) },
            text = {
                Column {
                    qualityChoices.forEach { q ->
                        RadioRow(qualityLabel(q), s.defaultQuality == q) {
                            update { it.copy(defaultQuality = q) }
                            dialog = null
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialog = null }) { Text(str.close) } },
        )
        "tasks" -> {
            var wifi by remember { mutableFloatStateOf(s.maxTasksWifi.toFloat()) }
            var mobile by remember { mutableFloatStateOf(s.maxTasksMobile.toFloat()) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(str.maxTasks) },
                text = {
                    Column {
                        Text("${str.tasksWifi}: ${wifi.toInt()}")
                        Slider(wifi, { wifi = it }, valueRange = 1f..8f, steps = 6)
                        Text("${str.tasksMobile}: ${mobile.toInt()}")
                        Slider(mobile, { mobile = it }, valueRange = 1f..8f, steps = 6)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        update { it.copy(maxTasksWifi = wifi.toInt(), maxTasksMobile = mobile.toInt()) }
                        dialog = null
                    }) { Text(str.ok) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(str.cancel) } },
            )
        }
        "connections" -> {
            var conn by remember { mutableFloatStateOf(s.connectionsPerFile.toFloat()) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(str.connectionsPerFile) },
                text = {
                    Column {
                        Text(if (conn.toInt() == 0) str.connectionsAuto else "${conn.toInt()}", style = MaterialTheme.typography.titleMedium)
                        Slider(conn, { conn = it }, valueRange = 0f..16f, steps = 15)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        update { it.copy(connectionsPerFile = conn.toInt()) }
                        dialog = null
                    }) { Text(str.ok) }
                },
                dismissButton = {
                    TextButton(onClick = { dialog = null }) { Text(str.cancel) }
                },
            )
        }
        "speed" -> {
            var idx by remember { mutableFloatStateOf(speedSteps.indexOf(s.speedLimitKbps).coerceAtLeast(0).toFloat()) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text(str.speedLimit) },
                text = {
                    Column {
                        Text(speedLabel(speedSteps[idx.toInt()]), style = MaterialTheme.typography.titleMedium)
                        Slider(idx, { idx = it }, valueRange = 0f..(speedSteps.size - 1).toFloat(), steps = speedSteps.size - 2)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        update { it.copy(speedLimitKbps = speedSteps[idx.toInt()]) }
                        dialog = null
                    }) { Text(str.ok) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(str.cancel) } },
            )
        }
    }
}

@Composable
private fun NotificationSettingsPage(onBack: () -> Unit) {
    val str = strings()
    val settings = koinInject<SettingsRepository>()
    val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        GrablyTopBar(str.notifications, onBack)
        GroupLabel(str.downloadNotifications)
        GrablyCard {
            SwitchRow(GrablyIcons.Downloading, str.notifyProgress, s.notifyProgress) { v ->
                scope.launch { settings.update { it.copy(notifyProgress = v) } }
            }
            RowDivider()
            SwitchRow(GrablyIcons.CheckCircle, str.notifyCompleted, s.notifyCompleted) { v ->
                scope.launch { settings.update { it.copy(notifyCompleted = v) } }
            }
        }
    }
}

@Composable
private fun AppearanceSettingsPage(onBack: () -> Unit) {
    val str = strings()
    val settings = koinInject<SettingsRepository>()
    val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        GrablyTopBar(str.appearance, onBack)
        GroupLabel(str.theme)
        GrablyCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                ThemeMode.entries.forEach { mode ->
                    RadioRow(themeLabel(mode), s.themeMode == mode) {
                        scope.launch { settings.update { it.copy(themeMode = mode) } }
                    }
                }
            }
        }
        GroupLabel(str.language)
        GrablyCard {
            Column(Modifier.padding(vertical = 6.dp)) {
                RadioRow("العربية", s.language != "en") {
                    scope.launch { settings.update { it.copy(language = "ar") } }
                }
                RadioRow("English", s.language == "en") {
                    scope.launch { settings.update { it.copy(language = "en") } }
                }
            }
        }
    }
}

@Composable
private fun themeLabel(mode: ThemeMode) = when (mode) {
    ThemeMode.SYSTEM -> strings().themeSystem
    ThemeMode.LIGHT -> strings().themeLight
    ThemeMode.DARK -> strings().themeDark
}

private val qualityChoices = listOf("P144", "P240", "P360", "P480", "P720", "P1080", "BEST")

@Composable
private fun qualityLabel(q: String) = when (q) {
    "BEST" -> strings().bestAvailable
    "P720" -> "720p HD"
    "P1080" -> "1080p FHD"
    else -> "${q.removePrefix("P").toIntOrNull() ?: 720}p"
}

private val speedSteps = listOf(0, 128, 256, 512, 1024, 2048, 5120)

@Composable
private fun speedLabel(kbps: Int) = when {
    kbps <= 0 -> strings().unlimited
    kbps >= 1024 -> "${kbps / 1024} MB/s"
    else -> "$kbps KB/s"
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun RowDivider() {
    HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun NavRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(scaleDown = 0.99f, onClick = onClick).padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(GrablyIcons.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).then(if (LocalLayoutDirection.current == LayoutDirection.Rtl) Modifier.graphicsLayer(scaleX = -1f) else Modifier))
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pressable(scaleDown = 0.99f, onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 6.dp))
    }
}
