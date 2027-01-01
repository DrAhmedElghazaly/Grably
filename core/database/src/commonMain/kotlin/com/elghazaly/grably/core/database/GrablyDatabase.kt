package com.elghazaly.grably.core.database

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor
import org.koin.dsl.module

@Database(
    entities = [
        DownloadEntity::class, SiteEntity::class, HistoryEntity::class, BookmarkEntity::class, SearchQueryEntity::class,
        DeletedHistoryEntity::class, PlayHistoryEntity::class, SavedVideoEntity::class,
        BulkJobEntity::class, BulkItemEntity::class, LocalPlaylistEntity::class, LocalPlaylistItemEntity::class,
        SubscriptionEntity::class,
    ],
    version = 13,
    exportSchema = false,
)
@ConstructedBy(GrablyDatabaseConstructor::class)
abstract class GrablyDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun siteDao(): SiteDao
    abstract fun historyDao(): HistoryDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun deletedHistoryDao(): DeletedHistoryDao
    abstract fun playHistoryDao(): PlayHistoryDao
    abstract fun savedVideoDao(): SavedVideoDao
    abstract fun bulkDao(): BulkDao
    abstract fun localPlaylistDao(): LocalPlaylistDao
    abstract fun subscriptionDao(): SubscriptionDao
}

/** Room's generated constructor for each platform. */
@Suppress("NO_ACTUAL_FOR_EXPECT", "KotlinNoActualForExpect")
expect object GrablyDatabaseConstructor : RoomDatabaseConstructor<GrablyDatabase> {
    override fun initialize(): GrablyDatabase
}

/** Opens the app database: Android keeps its file and migrations, desktop stores it in the app's data folder. */
internal expect fun buildDatabase(scope: org.koin.core.scope.Scope): GrablyDatabase

val databaseModule = module {
    single { buildDatabase(this) }
    single { get<GrablyDatabase>().downloadDao() }
    single { get<GrablyDatabase>().bulkDao() }
    single { get<GrablyDatabase>().localPlaylistDao() }
    single { get<GrablyDatabase>().subscriptionDao() }
    single { get<GrablyDatabase>().siteDao() }
    single { get<GrablyDatabase>().historyDao() }
    single { get<GrablyDatabase>().bookmarkDao() }
    single { get<GrablyDatabase>().searchHistoryDao() }
    single { get<GrablyDatabase>().deletedHistoryDao() }
    single { get<GrablyDatabase>().playHistoryDao() }
    single { get<GrablyDatabase>().savedVideoDao() }
}
