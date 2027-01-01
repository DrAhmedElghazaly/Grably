package com.elghazaly.grably.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PartFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun everyTempFileOfADownloadIsFound() {
        val dir = tmp.newFolder("dl")
        val parts = tmp.newFolder("parts")
        val path = "${dir.path}/Song.mp4"
        val made = listOf("$path.part", "$path.part.idx", "$path.part.chunks", "$path.part.merging", "$path.audio.part", "$path.audio.part.chunks")
            .map { java.io.File(it).apply { writeText("x") } } +
            listOf(java.io.File(parts, "task-7.video"), java.io.File(parts, "task-7.audio")).onEach { it.writeText("x") }
        val other = java.io.File(parts, "task-70.video").apply { writeText("x") }
        PartFiles.delete(path, 7, parts)
        assertTrue(made.none { it.exists() })
        assertTrue(other.exists())
        assertEquals(1, parts.listFiles()!!.size)
    }
}
