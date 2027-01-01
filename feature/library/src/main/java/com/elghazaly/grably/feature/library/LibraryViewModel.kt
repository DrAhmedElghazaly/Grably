package com.elghazaly.grably.feature.library
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.elghazaly.grably.core.data.LibraryRepository
import com.elghazaly.grably.core.download.DownloadManager
import com.elghazaly.grably.core.download.MediaMerger
import com.elghazaly.grably.core.model.ContentType
import com.elghazaly.grably.core.model.DownloadStatus
import com.elghazaly.grably.core.model.DownloadTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
enum class LibraryFilter(val label: String) { ALL("All"), VIDEO("Video"), MUSIC("Audio") }
data class LibraryUi(
    val active: List<DownloadTask> = emptyList(),
    val done: List<DownloadTask> = emptyList(),
    val filter: LibraryFilter = LibraryFilter.ALL,
    val query: String = "",
    val loaded: Boolean = false,
    val watched: Map<String, Float> = emptyMap(),
)
class LibraryViewModel(
    private val library: LibraryRepository,
    private val settings: com.elghazaly.grably.core.data.SettingsRepository,
    private val downloads: DownloadManager,
) : ViewModel() {
    val filter = MutableStateFlow(LibraryFilter.ALL)
    val query = MutableStateFlow("")
    private val diskCheck = MutableStateFlow(0)
    private val present = combine(library.downloads, diskCheck) { all, _ ->
        all.filter { it.status != DownloadStatus.COMPLETED || File(it.filePath).exists() }
    }.flowOn(Dispatchers.IO)
    val speeds: StateFlow<Map<Long, Long>> = downloads.speeds
    val ui: StateFlow<LibraryUi> = combine(present, filter, query) { all, f, q ->
        val visible = all.filter { !it.inVault }
        val done = visible.filter { it.status == DownloadStatus.COMPLETED }.filter {
            when (f) {
                LibraryFilter.ALL -> true
                LibraryFilter.MUSIC -> it.type == ContentType.AUDIO
                LibraryFilter.VIDEO -> it.type == ContentType.VIDEO
            }
        }
            .filter { q.isBlank() || it.title.contains(q, ignoreCase = true) }
        LibraryUi(visible.filter { it.status != DownloadStatus.COMPLETED }, done, f, q, true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LibraryUi())
    val active = library.downloads.map { l -> l.filter { it.status != DownloadStatus.COMPLETED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun recheckFiles() = diskCheck.update { it + 1 }
    fun importExisting(done: (Int) -> Unit) = viewModelScope.launch { done(library.importFolder(settings.current().downloadDir)) }
    fun delete(ids: List<Long>) = viewModelScope.launch { downloads.remove(ids) }
    fun rename(id: Long, title: String, done: (Boolean) -> Unit) = viewModelScope.launch { done(library.rename(id, title)) }
    fun pause(id: Long) = downloads.pause(id)
    fun resume(id: Long) = downloads.resume(id)
    fun pauseAll() = downloads.pauseAll()
    fun resumeAll() = downloads.resumeAll()
    fun convertToAudio(task: DownloadTask, done: (Boolean) -> Unit) = viewModelScope.launch {
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val src = File(task.filePath)
                var out = File(src.parentFile, src.nameWithoutExtension + ".m4a")
                var n = 1
                while (out.exists()) out = File(src.parentFile, src.nameWithoutExtension + " ($n).m4a").also { n++ }
                MediaMerger.extractAudio(src, out)
                library.addLocalFile(
                    task.copy(
                        id = 0, filePath = out.absolutePath, mimeType = "audio/mp4", type = ContentType.AUDIO,
                        quality = "M4A", totalBytes = out.length(), downloadedBytes = out.length(),
                        createdAt = System.currentTimeMillis(), completedAt = System.currentTimeMillis(), audioUrl = null, lastPlayedPositionMs = 0,
                    ),
                )
            }.isSuccess
        }
        done(ok)
    }
}
