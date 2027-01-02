package com.elghazaly.grably.core.common

/** What Grably writes into saved files: the end of every file name, and the files' description / tags. */
object Branding {
    const val APP = "Grably"
    const val DOMAIN = "github.com/DrAhmedElghazaly/Grably"
    const val URL = "https://github.com/DrAhmedElghazaly/Grably"

    /**
     * Added to the end of every file name, before the extension. Letters, digits, spaces, a dash and dots only, so the
     * name stays valid on every phone, SD card (FAT32/exFAT), computer and cloud drive.
     */
    const val FILE_SUFFIX = " - $APP"

    const val DESCRIPTION = "Downloaded with $APP"
    const val ENCODER = APP

    val KEYWORDS = listOf(APP, "video downloader", "YouTube downloader")

    /** File names stay clean: "Song (720p)" is saved exactly like that, no app-name suffix. */
    fun fileName(base: String): String = base.removeSuffix(FILE_SUFFIX)
}
