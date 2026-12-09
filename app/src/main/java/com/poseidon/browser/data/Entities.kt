package com.poseidon.browser.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "history", indices = [Index("visitedAt"), Index("url")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val visitedAt: Long
)

@Entity(tableName = "bookmarks", indices = [Index(value = ["url"], unique = true)])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val createdAt: Long
)

/** Compteur réel de blocages, par site (page) et par module. */
@Entity(tableName = "block_stats", primaryKeys = ["host", "module"])
data class BlockStatEntity(
    val host: String,
    val module: String,
    val count: Long
)

/** Configuration propre à un site : liste blanche et modules désactivés. */
@Entity(tableName = "site_config")
data class SiteConfigEntity(
    @PrimaryKey val host: String,
    val whitelisted: Boolean = false,
    val disabledModules: String = ""
) {
    fun disabledSet(): Set<String> = disabledModules.split(',').filter { it.isNotBlank() }.toSet()
}

/** Sommaire mémorisé par Ariane pour une série (hôte + identifiant de série). */
@Entity(tableName = "ariane", indices = [Index(value = ["host", "seriesSlug"], unique = true)])
data class ArianeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val host: String,
    val seriesSlug: String,
    val summaryUrl: String,
    val title: String,
    val manual: Boolean,
    val updatedAt: Long
)

/** Session : onglets normaux uniquement (les onglets privés ne sont jamais écrits ici). */
@Entity(tableName = "tab_session")
data class TabSessionEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val position: Int,
    val scrollY: Int,
    val selected: Boolean,
    val arianeUrl: String?
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val downloadId: Long,
    val fileName: String,
    val url: String,
    val mimeType: String?,
    val createdAt: Long
)

/** Position de lecture mémorisée par chapitre (clé = ReaderMath.chapterKey). Jamais écrit pour les onglets privés. */
@Entity(tableName = "reader_position")
data class ReaderPositionEntity(
    @PrimaryKey val chapterKey: String,
    val imageIndex: Int,
    /** Avancement dans l'image courante (0..1), utilisé en mode webtoon. */
    val fraction: Float,
    val total: Int,
    val updatedAt: Long
)

/** Glossaire Hermès par série (manga) : terme d'origine → terme imposé dans la traduction. */
@Entity(tableName = "hermes_glossary", primaryKeys = ["seriesKey", "source"])
data class GlossaryEntity(
    val seriesKey: String,
    val source: String,
    val target: String,
    val updatedAt: Long
)
