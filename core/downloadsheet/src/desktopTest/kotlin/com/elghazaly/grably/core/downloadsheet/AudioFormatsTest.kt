package com.elghazaly.grably.core.downloadsheet

import com.elghazaly.grably.core.model.DownloadOption
import com.elghazaly.grably.core.model.FormatKind
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFormatsTest {
    private fun audio(id: String, ext: String, kbps: Int, extract: Boolean = false) =
        DownloadOption(id, FormatKind.AUDIO, id, "", ext, "audio/$ext", "https://x/$id", bitrate = kbps, extractAudio = extract)
    private fun video(id: String) = DownloadOption(id, FormatKind.VIDEO, id, "", "mp4", "video/mp4", "https://x/$id", height = 720)

    @Test
    fun mp3ComesFromTheBestAacAndSitsSecond() {
        val out = withMp3(listOf(audio("opus", "webm", 160), audio("aac", "m4a", 128), audio("aac-low", "m4a", 48), video("v")))
        assertEquals(
            listOf("opus", "mp3-aac", "aac", "aac-low", "mp3320-aac", "mp3128-aac", "aac-aac", "opus-opus", "flac-aac", "wav-aac", "v"),
            out.map { it.id },
        )
        // Seven formats made on the phone besides the site's own.
        val made = listOf(out[1]) + out.subList(4, 10)
        assertEquals(listOf("mp3", "mp3", "mp3", "aac", "opus", "flac", "wav"), made.map { it.ext })
        assertEquals(listOf(192, 320, 128, 128, 160, 0, 0), made.map { it.bitrate })
        val mp3 = out[1]
        assertEquals("mp3", mp3.ext)
        assertEquals("audio/mpeg", mp3.mimeType)
        assertEquals("https://x/aac", mp3.url)
        assertEquals(MP3_KBPS, mp3.bitrate)
    }

    @Test
    fun websiteVideosGetMp3FromTheirAudioOnlyChoice() {
        val out = withMp3(listOf(audio("x", "m4a", 0, extract = true), video("v")))
        // No AAC / Opus stream of its own to repackage: MP3s, FLAC and WAV from the video's sound.
        assertEquals(listOf("x", "mp3-x", "mp3320-x", "mp3128-x", "flac-x", "wav-x", "v"), out.map { it.id })
        assertEquals(true, out[1].extractAudio)
    }

    @Test
    fun sizesFromTheVideosLength() {
        // A 62-second video: MP3 192K ≈ 1.49 MB, WAV ≈ 10.9 MB.
        val out = withMp3(listOf(audio("x", "m4a", 0, extract = true), video("v")), durationSec = 62)
        assertEquals(1_488_000L, out.first { it.id == "mp3-x" }.sizeBytes)
        assertEquals(10_935_250L, out.first { it.id == "wav-x" }.sizeBytes)
    }

    @Test
    fun nothingAddedWithoutAudioOrWhenMp3Exists() {
        assertEquals(listOf("v"), withMp3(listOf(video("v"))).map { it.id })
        assertEquals(listOf("m", "v"), withMp3(listOf(audio("m", "mp3", 128), video("v"))).map { it.id })
    }
}

class DefaultChoiceTest {
    private fun v(h: Int) = DownloadOption("v$h", FormatKind.VIDEO, "${h}p", "", "mp4", "video/mp4", "https://x/$h", height = h, sizeBytes = h * 1000L)
    private fun a(id: String, ext: String) = DownloadOption(id, FormatKind.AUDIO, id, "", ext, "audio/$ext", "https://x/$id")
    private val all = listOf(a("m4a", "m4a"), a("mp3", "mp3"), v(144), v(360), v(720), v(1080), v(2160))

    @org.junit.Test
    fun followsTheDefaultQualitySetting() {
        org.junit.Assert.assertEquals("v720", defaultChoice(all)!!.id)
        org.junit.Assert.assertEquals("v360", defaultChoice(all, "P360")!!.id)
        org.junit.Assert.assertEquals("v1080", defaultChoice(all, "P1080")!!.id)
        org.junit.Assert.assertEquals("v2160", defaultChoice(all, "BEST")!!.id)
        // Legacy audio defaults are gone: they land on 720p video, never audio.
        org.junit.Assert.assertEquals("v720", defaultChoice(all, "AUDIO")!!.id)
        org.junit.Assert.assertEquals("v720", defaultChoice(all, "MP3")!!.id)
    }

    @org.junit.Test
    fun fallbackToLowerCheckedAndUnchecked() {
        val ladder = listOf(v(144), v(360), v(720))
        // 240p missing, checked (default): nearest lower 144p. Unchecked: nearest higher 360p.
        org.junit.Assert.assertEquals("v144", defaultChoice(ladder, "P240", fallbackToLower = true)!!.id)
        org.junit.Assert.assertEquals("v360", defaultChoice(ladder, "P240", fallbackToLower = false)!!.id)
        // No lower exists: checked still goes higher.
        org.junit.Assert.assertEquals("v360", defaultChoice(listOf(v(360), v(720)), "P240", fallbackToLower = true)!!.id)
        // No higher exists: unchecked still goes lower.
        org.junit.Assert.assertEquals("v360", defaultChoice(listOf(v(144), v(360)), "P1080", fallbackToLower = false)!!.id)
        org.junit.Assert.assertEquals("v360", defaultChoice(listOf(v(144), v(360)), "P1080", fallbackToLower = true)!!.id)
        // Exact match wins either way.
        org.junit.Assert.assertEquals("v360", defaultChoice(ladder, "P360", fallbackToLower = false)!!.id)
    }
}

class AudioSortingTest {
    private fun a(id: String, title: String, ext: String, kbps: Int, url: String = "https://x/$id") =
        DownloadOption(id, FormatKind.AUDIO, title, "", ext, "audio/$ext", url, bitrate = kbps)

    // Real YouTube shape: Fast 128K M4A, low 48K M4A, Opus 160K, made MP3s, AAC/Opus repackages, lossless.
    private val all = listOf(
        a("fast", "Fast", "m4a", 128, "https://x/m4a128"),
        a("mp3-192", "MP3 (192K)", "mp3", 192, "https://x/m4a128"),
        a("low", "M4A (48K)", "m4a", 48),
        a("opus", "Opus (160K)", "webm", 160, "https://x/opus160"),
        a("mp3-320", "MP3 (320K)", "mp3", 320, "https://x/m4a128"),
        a("mp3-128", "MP3 (128K)", "mp3", 128, "https://x/m4a128"),
        a("aac", "AAC (.aac)", "aac", 128, "https://x/m4a128"),
        a("opus-file", "Opus (.opus)", "opus", 160, "https://x/opus160"),
        a("flac", "FLAC (lossless)", "flac", 0, "https://x/m4a128"),
        a("wav", "WAV (uncompressed)", "wav", 0, "https://x/m4a128"),
    )

    @org.junit.Test
    fun chipsAscending48Fast192() {
        org.junit.Assert.assertEquals(listOf("low", "fast", "mp3-192"), audioChips(all).map { it.id })
    }

    @org.junit.Test
    fun allFormatsSortedBitrateNoDuplicates() {
        val sorted = sortedAudio(all)
        org.junit.Assert.assertEquals(
            listOf("low", "fast", "mp3-128", "opus", "mp3-192", "mp3-320", "flac", "wav"),
            sorted.map { it.id },
        )
        // AAC duplicate of Fast and Opus duplicate dropped; MP3 128K (different file) kept.
        org.junit.Assert.assertTrue(sorted.none { it.ext == "aac" || it.ext == "opus" })
        val kbps = sorted.map { it.effectiveKbps() }
        org.junit.Assert.assertEquals(kbps.sorted(), kbps)
    }
}
