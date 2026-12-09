package com.poseidon.browser.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT :limit")
    fun recent(limit: Int = 500): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history WHERE url LIKE '%' || :q || '%' OR title LIKE '%' || :q || '%' ORDER BY visitedAt DESC LIMIT :limit")
    suspend fun search(q: String, limit: Int = 8): List<HistoryEntity>

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 1")
    suspend fun last(): HistoryEntity?

    @Insert
    suspend fun insert(e: HistoryEntity): Long

    @Query("UPDATE history SET title = :title, visitedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, title: String, at: Long)

    @Query("UPDATE history SET title = :title WHERE id = (SELECT id FROM history WHERE url = :url ORDER BY visitedAt DESC LIMIT 1)")
    suspend fun updateTitle(url: String, title: String)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM history")
    suspend fun clear()

    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visitedAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun all(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    suspend fun byUrl(url: String): BookmarkEntity?

    @Query("SELECT COUNT(*) FROM bookmarks WHERE url = :url")
    fun isBookmarked(url: String): Flow<Int>

    @Query("SELECT * FROM bookmarks WHERE url LIKE '%' || :q || '%' OR title LIKE '%' || :q || '%' LIMIT :limit")
    suspend fun search(q: String, limit: Int = 5): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET title = :title, url = :url WHERE id = :id")
    suspend fun update(id: Long, title: String, url: String)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)
}

data class HostTotal(val host: String, val total: Long)
data class ModuleTotal(val module: String, val total: Long)

@Dao
interface BlockStatsDao {
    @Query("UPDATE block_stats SET count = count + :n WHERE host = :host AND module = :module")
    suspend fun increment(host: String, module: String, n: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: BlockStatEntity)

    @Transaction
    suspend fun add(host: String, module: String, n: Long) {
        if (increment(host, module, n) == 0) insert(BlockStatEntity(host, module, n))
    }

    @Query("SELECT COALESCE(SUM(count), 0) FROM block_stats")
    fun total(): Flow<Long>

    @Query("SELECT module, SUM(count) AS total FROM block_stats GROUP BY module ORDER BY total DESC")
    fun byModule(): Flow<List<ModuleTotal>>

    @Query("SELECT host, SUM(count) AS total FROM block_stats GROUP BY host ORDER BY total DESC LIMIT :limit")
    fun topHosts(limit: Int = 50): Flow<List<HostTotal>>

    @Query("SELECT module, SUM(count) AS total FROM block_stats WHERE host = :host GROUP BY module")
    fun forHost(host: String): Flow<List<ModuleTotal>>

    @Query("DELETE FROM block_stats")
    suspend fun clear()
}

@Dao
interface SiteConfigDao {
    @Query("SELECT * FROM site_config")
    fun all(): Flow<List<SiteConfigEntity>>

    @Upsert
    suspend fun upsert(e: SiteConfigEntity)

    @Delete
    suspend fun delete(e: SiteConfigEntity)
}

@Dao
interface ArianeDao {
    @Query("SELECT * FROM ariane ORDER BY updatedAt DESC")
    fun all(): Flow<List<ArianeEntity>>

    @Query("SELECT * FROM ariane WHERE host = :host ORDER BY manual DESC, updatedAt DESC")
    suspend fun forHost(host: String): List<ArianeEntity>

    @Query("SELECT * FROM ariane WHERE host = :host AND seriesSlug = :slug LIMIT 1")
    suspend fun find(host: String, slug: String): ArianeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(e: ArianeEntity): Long

    @Query("UPDATE ariane SET summaryUrl = :url, title = :title, manual = 1, updatedAt = :at WHERE id = :id")
    suspend fun edit(id: Long, url: String, title: String, at: Long)

    @Query("DELETE FROM ariane WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM ariane")
    suspend fun clear()
}

@Dao
interface TabSessionDao {
    @Query("SELECT * FROM tab_session ORDER BY position")
    suspend fun all(): List<TabSessionEntity>

    @Query("DELETE FROM tab_session")
    suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<TabSessionEntity>)

    @Transaction
    suspend fun replace(list: List<TabSessionEntity>) {
        clear()
        insertAll(list)
    }
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun all(): Flow<List<DownloadEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(e: DownloadEntity)

    @Query("DELETE FROM downloads WHERE downloadId = :id")
    suspend fun delete(id: Long)
}

@Dao
interface ReaderPositionDao {
    @Query("SELECT * FROM reader_position WHERE chapterKey = :key")
    suspend fun get(key: String): ReaderPositionEntity?

    @Upsert
    suspend fun upsert(e: ReaderPositionEntity)

    /** Ne conserve que les [keep] positions les plus récentes. */
    @Query("DELETE FROM reader_position WHERE chapterKey NOT IN (SELECT chapterKey FROM reader_position ORDER BY updatedAt DESC LIMIT :keep)")
    suspend fun trim(keep: Int = 2000)

    @Query("DELETE FROM reader_position")
    suspend fun clear()
}

@Dao
interface GlossaryDao {
    @Query("SELECT * FROM hermes_glossary WHERE seriesKey = :key ORDER BY source")
    fun observe(key: String): kotlinx.coroutines.flow.Flow<List<GlossaryEntity>>

    @Query("SELECT * FROM hermes_glossary WHERE seriesKey = :key ORDER BY source")
    suspend fun all(key: String): List<GlossaryEntity>

    @Upsert
    suspend fun upsert(e: GlossaryEntity)

    @Query("DELETE FROM hermes_glossary WHERE seriesKey = :key AND source = :source")
    suspend fun delete(key: String, source: String)
}
