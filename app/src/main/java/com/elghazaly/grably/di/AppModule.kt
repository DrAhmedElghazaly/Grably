package com.elghazaly.grably.di
import com.elghazaly.grably.core.extractor.BilibiliReader
import com.elghazaly.grably.core.extractor.ChainExtractor
import com.elghazaly.grably.core.extractor.DailymotionReader
import com.elghazaly.grably.core.extractor.FacebookReader
import com.elghazaly.grably.core.extractor.UniversalExtractor
import com.elghazaly.grably.core.extractor.VimeoReader
import org.koin.dsl.module
val appModule = module {
    // Native readers only; no yt-dlp, no Python runtime.
    single<UniversalExtractor> { ChainExtractor(listOf(FacebookReader(get()), DailymotionReader(get(), get()), VimeoReader(get(), get()), BilibiliReader(get()))) }
}
