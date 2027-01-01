package com.elghazaly.grably.core.extractor
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
class RealYouTubeTest {
    @Test fun realVideoOptionsWithSizes() = runBlocking {
        val ex = NewPipeMediaExtractor(OkHttpClient(), "en", "US")
        val d = ex.details("https://www.youtube.com/watch?v=jNQXAC9IVRw")
        println("TITLE=" + d.item.title)
        d.options.forEach {
            println(
                "OPTION " + it.kind + " " + it.title + " " + it.info + " size=" + it.sizeBytes + " audioSize=" + it.audioSizeBytes,
            )
        }
        assertTrue(d.options.isNotEmpty())
        assertTrue(d.options.any { it.sizeBytes > 0 })
        Unit
    }
}
