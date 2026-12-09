package com.poseidon.browser.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        HistoryEntity::class, BookmarkEntity::class, BlockStatEntity::class, SiteConfigEntity::class,
        ArianeEntity::class, TabSessionEntity::class, DownloadEntity::class, ReaderPositionEntity::class,
        GlossaryEntity::class
    ],
    version = 3,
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
    abstract fun readerPositions(): ReaderPositionDao
    abstract fun glossary(): GlossaryDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "poseidon.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()

        /** v0.2.0 : table des positions de lecture (les données de la v0.1.0 sont conservées). */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reader_position` (`chapterKey` TEXT NOT NULL, `imageIndex` INTEGER NOT NULL, " +
                        "`fraction` REAL NOT NULL, `total` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`chapterKey`))"
                )
            }
        }
    
        /** v0.3.0 : glossaire Hermès par série. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `hermes_glossary` (`seriesKey` TEXT NOT NULL, `source` TEXT NOT NULL, " +
                        "`target` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`seriesKey`, `source`))"
                )
            }
        }
    }
}
