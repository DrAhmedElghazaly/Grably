package com.elghazaly.grably.share
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.elghazaly.grably.MainActivity
import com.elghazaly.grably.core.common.Urls
import com.elghazaly.grably.core.data.SettingsRepository
import com.elghazaly.grably.core.designsystem.LocalStrings
import com.elghazaly.grably.core.designsystem.stringsFor
import com.elghazaly.grably.core.downloadsheet.DownloadSheetController
import com.elghazaly.grably.core.downloadsheet.DownloadSheetHost
import com.elghazaly.grably.core.model.AppSettings
import com.elghazaly.grably.ui.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
class ShareActivity : ComponentActivity() {
    private val sheet: DownloadSheetController by inject()
    private val settings: SettingsRepository by inject()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (!openFrom(intent)) return
        setContent {
            val s by settings.settings.collectAsStateWithLifecycle(AppSettings())
            val target by sheet.target.collectAsStateWithLifecycle()
            AppTheme(s) {
                CompositionLocalProvider(
                    LocalStrings provides stringsFor(s.language),
                    LocalLayoutDirection provides if (s.language == "en") LayoutDirection.Ltr else LayoutDirection.Rtl,
                ) { DownloadSheetHost(onOpenExisting = { openDownloads() }) }
            }
            LaunchedEffect(target) { if (target == null) finish() }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }
    private fun openFrom(intent: Intent): Boolean {
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val all = text?.let(Urls::extractUrls).orEmpty()
        if (all.size > 1) {
            startActivity(
                Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_BULK, all.joinToString("\n"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            finish()
            return false
        }
        val url = Urls.extractUrl(text)
        if (url == null) {
            // Toast in the language the user picked, not always Arabic.
            lifecycleScope.launch {
                val language = settings.settings.first().language
                Toast.makeText(this@ShareActivity, stringsFor(language).noLinkFound, Toast.LENGTH_SHORT).show()
                finish()
            }
            return false
        }
        // Playlist share works like paste: selection sheet in MainActivity, not the single-video sheet.
        if (Urls.youtubePlaylistId(url) != null) {
            startActivity(
                Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLAYLIST, Urls.normalize(url))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            finish()
            return false
        }
        sheet.open(Urls.normalize(url))
        return true
    }
    private fun openDownloads() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("open", "downloads"))
        finish()
    }
}
