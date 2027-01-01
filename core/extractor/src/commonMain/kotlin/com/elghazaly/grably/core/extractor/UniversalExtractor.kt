package com.elghazaly.grably.core.extractor

import com.elghazaly.grably.core.model.DownloadOption

/** Everything needed to download a video from an arbitrary web page. */
data class ExtractedPage(
    val title: String,
    val thumbnail: String?,
    val durationSec: Double?,
    val options: List<DownloadOption>,
    val headers: Map<String, String>,
)

/**
 * Site-specific extraction by Grably's native readers (Facebook, Instagram, TikTok, X, Reddit,
 * Vimeo, Pinterest, Dailymotion, Bilibili). No yt-dlp and no Python runtime are bundled.
 */
interface UniversalExtractor {
    /** False on platforms without this reader. */
    val isReady: Boolean
    suspend fun extract(url: String, headers: Map<String, String> = emptyMap()): ExtractedPage?

    /** Pulls the latest site support (like SnapTube's server-side rules). Returns the new version, if any. */
    suspend fun update(): String?
}
