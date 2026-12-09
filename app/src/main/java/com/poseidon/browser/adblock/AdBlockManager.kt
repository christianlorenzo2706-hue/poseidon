package com.poseidon.browser.adblock

import android.content.Context
import android.util.Log
import com.poseidon.browser.data.AppSettings
import com.poseidon.browser.data.BlockStatsDao
import com.poseidon.browser.data.SiteConfigEntity
import com.poseidon.browser.data.SiteConfigDao
import com.poseidon.browser.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Moteur de blocage publicitaire : charge les listes (embarquées ou mises à jour),
 * applique la configuration globale / par site et enregistre les statistiques réelles.
 */
class AdBlockManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val statsDao: BlockStatsDao,
    private val siteDao: SiteConfigDao,
    private val settingsRepo: SettingsRepository
) {
    val engine = FilterEngine()

    data class ListInfo(val adsRules: Int = 0, val trackerRules: Int = 0, val scriptRules: Int = 0, val fromUpdate: Boolean = false)
    private val _listInfo = MutableStateFlow(ListInfo())
    val listInfo: StateFlow<ListInfo> = _listInfo
    private val _updating = MutableStateFlow(false)
    val updating: StateFlow<Boolean> = _updating

    @Volatile private var settings = AppSettings()
    @Volatile private var siteConfigs: Map<String, SiteConfigEntity> = emptyMap()
    private val pending = ConcurrentHashMap<String, AtomicLong>()

    private val filterDir get() = File(context.filesDir, "filters")

    fun start() {
        scope.launch(Dispatchers.IO) { loadLists() }
        scope.launch { siteDao.all().collect { list -> siteConfigs = list.associateBy { it.host } } }
        scope.launch(Dispatchers.IO) {
            while (true) {
                delay(3000)
                flushStats()
            }
        }
    }

    fun onSettings(s: AppSettings) {
        settings = s
    }

    private fun readList(name: String): String {
        val updated = File(filterDir, name)
        if (updated.exists() && updated.length() > 0) return updated.readText()
        return context.assets.open("filters/$name").bufferedReader().use { it.readText() }
    }

    private fun loadLists() {
        try {
            val ads = FilterParser.parse(readList("ads.txt"), keepScripts = false)
            val trackers = FilterParser.parse(readList("trackers.txt"), keepScripts = false)
            val scripts = FilterParser.parse(readList("scripts.txt"), keepScripts = true)
            engine.ads = ads
            engine.trackers = trackers
            engine.scripts = scripts
            _listInfo.value = ListInfo(ads.size, trackers.size, scripts.scriptPatterns.size, File(filterDir, "ads.txt").exists())
        } catch (e: Exception) {
            Log.e(TAG, "Chargement des listes impossible", e)
        }
    }

    /** Configuration du site (recherche sur l'hôte puis ses domaines parents). */
    fun siteConfig(host: String?): SiteConfigEntity? {
        if (host == null) return null
        var result: SiteConfigEntity? = null
        DomainUtils.forEachSuffix(host) { h -> siteConfigs[h]?.also { result = it } != null }
        return result
    }

    /** Le module est-il actif pour la page [pageHost] ? (global + pause temporaire + liste blanche + réglage du site) */
    fun isActive(module: BlockModule, pageHost: String?): Boolean {
        if (!settings.moduleActive(module, System.currentTimeMillis())) return false
        val cfg = siteConfig(pageHost) ?: return true
        if (cfg.whitelisted) return false
        return module.key !in cfg.disabledSet()
    }

    fun pageConfigJson(pageHost: String?): String = JSONObject().apply {
        put("overlay", isActive(BlockModule.ANTI_OVERLAY, pageHost))
        put("clickbait", isActive(BlockModule.ANTI_CLICKBAIT, pageHost))
        put("popup", isActive(BlockModule.ANTI_POPUP, pageHost))
    }.toString()

    fun record(pageHost: String?, module: BlockModule, n: Long = 1) {
        val key = (pageHost ?: "inconnu") + "\u0000" + module.key
        pending.getOrPut(key) { AtomicLong() }.addAndGet(n)
    }

    suspend fun flushStats() {
        if (pending.isEmpty()) return
        val snapshot = HashMap<String, Long>()
        for (k in pending.keys.toList()) {
            val v = pending.remove(k)?.get() ?: 0
            if (v > 0) snapshot[k] = v
        }
        for ((k, v) in snapshot) {
            val (host, module) = k.split('\u0000')
            statsDao.add(host, module, v)
        }
    }

    suspend fun setSiteConfig(cfg: SiteConfigEntity) {
        if (!cfg.whitelisted && cfg.disabledModules.isBlank()) siteDao.delete(cfg) else siteDao.upsert(cfg)
    }

    // ---------- Mise à jour des listes ----------

    data class Source(val name: String, val url: String)
    companion object {
        private const val TAG = "AdBlock"
        val ADS_SOURCES = listOf(
            Source("EasyList", "https://easylist.to/easylist/easylist.txt"),
            Source("Peter Lowe", "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=nohtml&showintro=0&mimetype=plaintext")
        )
        val TRACKER_SOURCES = listOf(Source("EasyPrivacy", "https://easylist.to/easylist/easyprivacy.txt"))
        const val UPDATE_INTERVAL_MS = 7L * 24 * 3600 * 1000
    }

    /** Télécharge et recompile les listes. Renvoie un message à afficher. */
    suspend fun updateLists(): Result<String> = withContext(Dispatchers.IO) {
        if (_updating.value) return@withContext Result.failure(IllegalStateException("Mise à jour déjà en cours"))
        _updating.value = true
        try {
            val adTexts = ADS_SOURCES.map { download(it.url) }
            val trackerTexts = TRACKER_SOURCES.map { download(it.url) }
            val adsParsed = adTexts.map { FilterParser.parse(it, keepScripts = true) }
            val ads = FilterSet.merge(adsParsed.map { FilterSet(it.hosts, it.thirdPartyHosts, it.exceptions, emptyList()) })
            val scripts = FilterSet(emptySet(), emptySet(), emptySet(), adsParsed.flatMap { it.scriptPatterns }.distinctBy { it.raw })
            val trackers = FilterSet.merge(trackerTexts.map { FilterParser.parse(it, keepScripts = false) })
            if (ads.hosts.size < 1000 || trackers.hosts.size < 1000) error("Listes téléchargées incomplètes")
            filterDir.mkdirs()
            val date = java.text.DateFormat.getDateTimeInstance().format(java.util.Date())
            writeAtomic("ads.txt", ads.toCompactText("Mise à jour $date\nSources : EasyList, Peter Lowe"))
            writeAtomic("trackers.txt", trackers.toCompactText("Mise à jour $date\nSource : EasyPrivacy"))
            writeAtomic("scripts.txt", scripts.toCompactText("Mise à jour $date\nSource : EasyList"))
            loadLists()
            settingsRepo.setFilterLastUpdate(System.currentTimeMillis())
            Result.success("Listes mises à jour : ${ads.size + trackers.size + scripts.size} règles")
        } catch (e: Exception) {
            Log.w(TAG, "Mise à jour échouée", e)
            Result.failure(e)
        } finally {
            _updating.value = false
        }
    }

    /** Revient aux listes embarquées dans l'application. */
    suspend fun resetToBundled() = withContext(Dispatchers.IO) {
        filterDir.deleteRecursively()
        loadLists()
        settingsRepo.setFilterLastUpdate(0)
    }

    private fun writeAtomic(name: String, text: String) {
        val tmp = File(filterDir, "$name.tmp")
        tmp.writeText(text)
        tmp.renameTo(File(filterDir, name))
    }

    private fun download(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 30000
        conn.setRequestProperty("User-Agent", "Poseidon/0.1 (Android)")
        try {
            if (conn.responseCode !in 200..299) error("HTTP ${conn.responseCode} pour $url")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
