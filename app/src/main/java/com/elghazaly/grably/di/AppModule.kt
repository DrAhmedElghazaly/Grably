package com.elghazaly.grably.di
import com.elghazaly.grably.core.extractor.*
import org.koin.dsl.module
val appModule = module {
 // Native readers only; no yt-dlp, no Python runtime.
 single<UniversalExtractor> { ChainExtractor(listOf(FacebookReader(get()), DailymotionReader(get(), get()), VimeoReader(get(), get()), BilibiliReader(get()))) }
}
