package com.elghazaly.grably.core.data

import com.elghazaly.grably.core.database.databaseModule
import com.elghazaly.grably.core.datastore.datastoreModule
import com.elghazaly.grably.core.extractor.extractorModule
import org.koin.dsl.module

val dataModule = module {
    includes(databaseModule, datastoreModule, extractorModule, platformDataModule)
    // Native readers stand in when NewPipe can't read a video; resolved lazily, it isn't bound in tests.
    single<MediaRepository> { MediaRepositoryImpl(get()) { getKoin().getOrNull<com.elghazaly.grably.core.extractor.UniversalExtractor>() } }
    single<SettingsRepository> { SettingsRepositoryImpl(get()) }
    single<SearchHistoryRepository> { SearchHistoryRepositoryImpl(get()) }
    single<PlaybackHistoryRepository> { PlaybackHistoryRepositoryImpl(get()) }
    single<SavedVideosRepository> { SavedVideosRepositoryImpl(get()) }
    single<LocalPlaylistRepository> { LocalPlaylistRepositoryImpl(get(), get()) }
    single<SubscriptionRepository> { SubscriptionRepositoryImpl(get(), get()) }
    single { BackupManager(get(), get(), get(), get(), get(), get(), get(), get()) }
}
