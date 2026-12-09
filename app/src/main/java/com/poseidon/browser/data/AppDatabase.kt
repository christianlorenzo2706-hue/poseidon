package com.poseidon.browser.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        HistoryEntity::class, BookmarkEntity::class, BlockStatEntity::class, SiteConfigEntity::class,
        ArianeEntity::class, TabSessionEntity::class, DownloadEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun blockStats(): BlockStatsDao
    abstract fun siteConfig(): SiteConfigDao
    abstract fun ariane(): ArianeDao
    abstract fun tabSession(): TabSessionDao
    abstract fun downloads(): DownloadDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "poseidon.db").build()
    }
}
