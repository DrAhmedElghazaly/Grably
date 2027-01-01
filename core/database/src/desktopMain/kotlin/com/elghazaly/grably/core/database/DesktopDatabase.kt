package com.elghazaly.grably.core.database

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import com.elghazaly.grably.core.common.DesktopDirs
import java.io.File

internal actual fun buildDatabase(scope: org.koin.core.scope.Scope): GrablyDatabase =
    Room.databaseBuilder<GrablyDatabase>(File(DesktopDirs.data, "grably.db").absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .fallbackToDestructiveMigrationOnDowngrade(true)
        .build()
