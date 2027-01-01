package com.elghazaly.grably.core.downloadsheet

/** Badge beside a quality everywhere (chips + All formats): 720p is HD, 1080p is FHD. */
internal fun qualityBadge(height: Int): String? = when (height) {
    720 -> "HD"
    1080 -> "FHD"
    1440 -> "2K"
    2160 -> "4K"
    else -> null
}
