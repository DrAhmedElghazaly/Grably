package com.elghazaly.grably
import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.crossfade
import com.elghazaly.grably.core.data.LibraryRepository
import com.elghazaly.grably.core.data.SettingsRepository
import com.elghazaly.grably.core.data.dataModule
import com.elghazaly.grably.core.download.DownloadManager
import com.elghazaly.grably.core.download.downloadModule
import com.elghazaly.grably.core.downloadsheet.BulkDownloader
import com.elghazaly.grably.core.downloadsheet.downloadSheetModule
import com.elghazaly.grably.core.extractor.NewPipeMediaExtractor
import com.elghazaly.grably.core.extractor.detectCountry
import com.elghazaly.grably.di.featureModules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
class GrablyApplication :
    Application(),
    SingletonImageLoader.Factory {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@GrablyApplication)
            modules(dataModule, downloadModule, downloadSheetModule)
            modules(featureModules)
        }
        get<DownloadManager>().start()
        scope.launch { get<LibraryRepository>().importFolder(get<SettingsRepository>().current().downloadDir) }
        scope.launch { get<BulkDownloader>() }
        scope.launch {
            get<SettingsRepository>().settings.map { it.contentRegion }.distinctUntilChanged().collect { region ->
                val country = region.ifBlank { detectCountry(this@GrablyApplication) }
                get<NewPipeMediaExtractor>().setRegion(java.util.Locale.getDefault().language.ifBlank { "en" }, country)
            }
        }
    }
    override fun newImageLoader(context: PlatformContext) = ImageLoader.Builder(context).crossfade(true).build()
}
