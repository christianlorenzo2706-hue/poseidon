package com.poseidon.browser.data

import com.poseidon.browser.reader.FitMode
import com.poseidon.browser.reader.ReaderMode
import com.poseidon.browser.reader.ReadingDirection

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.poseidon.browser.adblock.BlockModule
import com.poseidon.browser.browser.SearchEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("Automatique"), LIGHT("Clair"), DARK("Sombre") }
enum class LockMethod(val label: String) { PIN("Code PIN"), PASSWORD("Mot de passe") }

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val homePage: String = "",
    val restoreSession: Boolean = true,
    val maxLiveTabs: Int = 3,
    val modulesEnabled: Map<BlockModule, Boolean> = BlockModule.entries.associateWith { true },
    val modulesPausedUntil: Map<BlockModule, Long> = emptyMap(),
    val filterLastUpdate: Long = 0,
    val autoUpdateFilters: Boolean = true,
    val lockEnabled: Boolean = false,
    val lockMethod: LockMethod = LockMethod.PIN,
    val lockBiometric: Boolean = false,
    val lockDelaySec: Int = 0,
    val lockOnBackground: Boolean = true,
    val arianeEnabled: Boolean = true,
    val arianeButton: Boolean = true,
    val arianeAutoDetect: Boolean = true,
    val arianeX: Float = 1f,
    val arianeY: Float = 0.7f,
    val arianeSizeDp: Int = 52,
    val arianeAlpha: Float = 0.85f,
    val cacheMaxMb: Int = 256,
    val keepScreenOn: Boolean = false,
    val readerMode: ReaderMode = ReaderMode.AUTO,
    val readerDirection: ReadingDirection = ReadingDirection.LTR,
    val readerFit: FitMode = FitMode.AUTO,
    val readerPreload: Int = 2,
    /** Luminosité de la fenêtre du lecteur, -1 = luminosité système. */
    val readerBrightness: Float = -1f,
    val readerRememberPosition: Boolean = true,
    val readerTapZones: Boolean = true,
    /** « Version pour ordinateur » par défaut pour les sites sans choix mémorisé. */
    val desktopDefault: Boolean = false,
    val developerMode: Boolean = false,
    val desktopHosts: Set<String> = emptySet(),
    val mobileHosts: Set<String> = emptySet(),
    // --- Hermès (traduction des images dans le lecteur) ---
    val hermesEnabled: Boolean = false,
    val hermesMode: com.poseidon.browser.hermes.HermesMode = com.poseidon.browser.hermes.HermesMode.AUTO,
    val hermesTarget: String = "fr",
    /** "auto" ou code de langue (ja, ko, zh, en…) : détermine aussi le modèle d'OCR utilisé. */
    val hermesSource: String = "auto",
    val hermesEngine: com.poseidon.browser.hermes.HermesEngine = com.poseidon.browser.hermes.HermesEngine.OFFLINE,
    val hermesOpenAiUrl: String = "https://api.openai.com/v1",
    val hermesOpenAiModel: String = "gpt-4o-mini",
    val hermesOutsideBubbles: Boolean = false,
    /** Nombre de pages suivantes préparées à l'avance (réduit automatiquement sur appareil à faible mémoire). */
    val hermesPreload: Int = 2,
    val hermesCacheMaxMb: Int = 64,
    val hermesWifiOnlyModels: Boolean = true
) {
    /** Module actif globalement (activé et non suspendu temporairement) à l'instant [now]. */
    fun moduleActive(m: BlockModule, now: Long): Boolean =
        (modulesEnabled[m] ?: true) && (modulesPausedUntil[m] ?: 0L) <= now
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "poseidon_settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val engine = stringPreferencesKey("search_engine")
        val home = stringPreferencesKey("home_page")
        val restore = booleanPreferencesKey("restore_session")
        val maxLive = intPreferencesKey("max_live_tabs")
        fun module(m: BlockModule) = booleanPreferencesKey("module_${m.key}")
        fun paused(m: BlockModule) = longPreferencesKey("module_paused_${m.key}")
        val filterUpdate = longPreferencesKey("filter_last_update")
        val autoUpdate = booleanPreferencesKey("filter_auto_update")
        val lockEnabled = booleanPreferencesKey("lock_enabled")
        val lockMethod = stringPreferencesKey("lock_method")
        val lockBio = booleanPreferencesKey("lock_biometric")
        val lockDelay = intPreferencesKey("lock_delay")
        val lockBg = booleanPreferencesKey("lock_background")
        val arianeEnabled = booleanPreferencesKey("ariane_enabled")
        val arianeButton = booleanPreferencesKey("ariane_button")
        val arianeAuto = booleanPreferencesKey("ariane_auto")
        val arianeX = floatPreferencesKey("ariane_x")
        val arianeY = floatPreferencesKey("ariane_y")
        val arianeSize = intPreferencesKey("ariane_size")
        val arianeAlpha = floatPreferencesKey("ariane_alpha")
        val cacheMax = intPreferencesKey("cache_max_mb")
        val keepScreenOn = booleanPreferencesKey("keep_screen_on")
        val readerMode = stringPreferencesKey("reader_mode")
        val readerDir = stringPreferencesKey("reader_direction")
        val readerFit = stringPreferencesKey("reader_fit")
        val readerPreload = intPreferencesKey("reader_preload")
        val readerBrightness = floatPreferencesKey("reader_brightness")
        val readerRemember = booleanPreferencesKey("reader_remember")
        val readerTapZones = booleanPreferencesKey("reader_tap_zones")
        val desktopDefault = booleanPreferencesKey("desktop_default")
        val developerMode = booleanPreferencesKey("developer_mode")
        val desktopHosts = stringSetPreferencesKey("desktop_hosts")
        val mobileHosts = stringSetPreferencesKey("mobile_hosts")
        val hEnabled = booleanPreferencesKey("hermes_enabled")
        val hMode = stringPreferencesKey("hermes_mode")
        val hTarget = stringPreferencesKey("hermes_target")
        val hSource = stringPreferencesKey("hermes_source")
        val hEngine = stringPreferencesKey("hermes_engine")
        val hUrl = stringPreferencesKey("hermes_openai_url")
        val hModel = stringPreferencesKey("hermes_openai_model")
        val hOutside = booleanPreferencesKey("hermes_outside_bubbles")
        val hPreload = intPreferencesKey("hermes_preload")
        val hCache = intPreferencesKey("hermes_cache_mb")
        val hWifi = booleanPreferencesKey("hermes_wifi_models")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        val d = AppSettings()
        AppSettings(
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            searchEngine = p[K.engine]?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() } ?: d.searchEngine,
            homePage = p[K.home] ?: d.homePage,
            restoreSession = p[K.restore] ?: d.restoreSession,
            maxLiveTabs = p[K.maxLive] ?: d.maxLiveTabs,
            modulesEnabled = BlockModule.entries.associateWith { p[K.module(it)] ?: true },
            modulesPausedUntil = BlockModule.entries.associateWith { p[K.paused(it)] ?: 0L },
            filterLastUpdate = p[K.filterUpdate] ?: 0L,
            autoUpdateFilters = p[K.autoUpdate] ?: d.autoUpdateFilters,
            lockEnabled = p[K.lockEnabled] ?: false,
            lockMethod = p[K.lockMethod]?.let { runCatching { LockMethod.valueOf(it) }.getOrNull() } ?: d.lockMethod,
            lockBiometric = p[K.lockBio] ?: false,
            lockDelaySec = p[K.lockDelay] ?: 0,
            lockOnBackground = p[K.lockBg] ?: true,
            arianeEnabled = p[K.arianeEnabled] ?: true,
            arianeButton = p[K.arianeButton] ?: true,
            arianeAutoDetect = p[K.arianeAuto] ?: true,
            arianeX = p[K.arianeX] ?: d.arianeX,
            arianeY = p[K.arianeY] ?: d.arianeY,
            arianeSizeDp = p[K.arianeSize] ?: d.arianeSizeDp,
            arianeAlpha = p[K.arianeAlpha] ?: d.arianeAlpha,
            cacheMaxMb = p[K.cacheMax] ?: d.cacheMaxMb,
            keepScreenOn = p[K.keepScreenOn] ?: false,
            readerMode = p[K.readerMode]?.let { runCatching { ReaderMode.valueOf(it) }.getOrNull() } ?: d.readerMode,
            readerDirection = p[K.readerDir]?.let { runCatching { ReadingDirection.valueOf(it) }.getOrNull() } ?: d.readerDirection,
            readerFit = p[K.readerFit]?.let { runCatching { FitMode.valueOf(it) }.getOrNull() } ?: d.readerFit,
            readerPreload = p[K.readerPreload] ?: d.readerPreload,
            readerBrightness = p[K.readerBrightness] ?: d.readerBrightness,
            readerRememberPosition = p[K.readerRemember] ?: d.readerRememberPosition,
            readerTapZones = p[K.readerTapZones] ?: d.readerTapZones,
            desktopDefault = p[K.desktopDefault] ?: d.desktopDefault,
            developerMode = p[K.developerMode] ?: d.developerMode,
            desktopHosts = p[K.desktopHosts] ?: emptySet(),
            mobileHosts = p[K.mobileHosts] ?: emptySet(),
            hermesEnabled = p[K.hEnabled] ?: d.hermesEnabled,
            hermesMode = p[K.hMode]?.let { runCatching { com.poseidon.browser.hermes.HermesMode.valueOf(it) }.getOrNull() } ?: d.hermesMode,
            hermesTarget = p[K.hTarget] ?: d.hermesTarget,
            hermesSource = p[K.hSource] ?: d.hermesSource,
            hermesEngine = p[K.hEngine]?.let { runCatching { com.poseidon.browser.hermes.HermesEngine.valueOf(it) }.getOrNull() } ?: d.hermesEngine,
            hermesOpenAiUrl = p[K.hUrl] ?: d.hermesOpenAiUrl,
            hermesOpenAiModel = p[K.hModel] ?: d.hermesOpenAiModel,
            hermesOutsideBubbles = p[K.hOutside] ?: d.hermesOutsideBubbles,
            hermesPreload = p[K.hPreload] ?: d.hermesPreload,
            hermesCacheMaxMb = p[K.hCache] ?: d.hermesCacheMaxMb,
            hermesWifiOnlyModels = p[K.hWifi] ?: d.hermesWifiOnlyModels
        )
    }

    private suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun setTheme(v: ThemeMode) = set(K.theme, v.name)
    suspend fun setSearchEngine(v: SearchEngine) = set(K.engine, v.name)
    suspend fun setHomePage(v: String) = set(K.home, v)
    suspend fun setRestoreSession(v: Boolean) = set(K.restore, v)
    suspend fun setMaxLiveTabs(v: Int) = set(K.maxLive, v)
    suspend fun setModuleEnabled(m: BlockModule, v: Boolean) = context.dataStore.edit {
        it[K.module(m)] = v
        if (v) it[K.paused(m)] = 0L
    }
    suspend fun pauseModule(m: BlockModule, until: Long) = set(K.paused(m), until)
    suspend fun setFilterLastUpdate(v: Long) = set(K.filterUpdate, v)
    suspend fun setAutoUpdateFilters(v: Boolean) = set(K.autoUpdate, v)
    suspend fun setLock(enabled: Boolean, method: LockMethod) = context.dataStore.edit {
        it[K.lockEnabled] = enabled
        it[K.lockMethod] = method.name
        if (!enabled) it[K.lockBio] = false
    }
    suspend fun setLockBiometric(v: Boolean) = set(K.lockBio, v)
    suspend fun setLockDelay(v: Int) = set(K.lockDelay, v)
    suspend fun setLockOnBackground(v: Boolean) = set(K.lockBg, v)
    suspend fun setArianeEnabled(v: Boolean) = set(K.arianeEnabled, v)
    suspend fun setArianeButton(v: Boolean) = set(K.arianeButton, v)
    suspend fun setArianeAutoDetect(v: Boolean) = set(K.arianeAuto, v)
    suspend fun setArianePosition(x: Float, y: Float) = context.dataStore.edit {
        it[K.arianeX] = x
        it[K.arianeY] = y
    }
    suspend fun setArianeSize(v: Int) = set(K.arianeSize, v)
    suspend fun setArianeAlpha(v: Float) = set(K.arianeAlpha, v)
    suspend fun setCacheMax(v: Int) = set(K.cacheMax, v)
    suspend fun setKeepScreenOn(v: Boolean) = set(K.keepScreenOn, v)
    suspend fun setReaderMode(v: ReaderMode) = set(K.readerMode, v.name)
    suspend fun setReaderDirection(v: ReadingDirection) = set(K.readerDir, v.name)
    suspend fun setReaderFit(v: FitMode) = set(K.readerFit, v.name)
    suspend fun setReaderPreload(v: Int) = set(K.readerPreload, v)
    suspend fun setReaderBrightness(v: Float) = set(K.readerBrightness, v)
    suspend fun setReaderRememberPosition(v: Boolean) = set(K.readerRemember, v)
    suspend fun setReaderTapZones(v: Boolean) = set(K.readerTapZones, v)
    suspend fun setDesktopDefault(v: Boolean) = set(K.desktopDefault, v)
    suspend fun setDeveloperMode(v: Boolean) = set(K.developerMode, v)
    suspend fun setHermesEnabled(v: Boolean) = set(K.hEnabled, v)
    suspend fun setHermesMode(v: com.poseidon.browser.hermes.HermesMode) = set(K.hMode, v.name)
    suspend fun setHermesTarget(v: String) = set(K.hTarget, v)
    suspend fun setHermesSource(v: String) = set(K.hSource, v)
    suspend fun setHermesEngine(v: com.poseidon.browser.hermes.HermesEngine) = set(K.hEngine, v.name)
    suspend fun setHermesOpenAi(url: String, model: String) = context.dataStore.edit {
        it[K.hUrl] = url
        it[K.hModel] = model
    }
    suspend fun setHermesOutsideBubbles(v: Boolean) = set(K.hOutside, v)
    suspend fun setHermesPreload(v: Int) = set(K.hPreload, v)
    suspend fun setHermesCacheMax(v: Int) = set(K.hCache, v)
    suspend fun setHermesWifiOnlyModels(v: Boolean) = set(K.hWifi, v)
    suspend fun rememberDesktop(host: String, desktop: Boolean) = context.dataStore.edit {
        val (d, m) = com.poseidon.browser.browser.DesktopPolicy.remember(host, desktop, it[K.desktopHosts] ?: emptySet(), it[K.mobileHosts] ?: emptySet())
        it[K.desktopHosts] = d
        it[K.mobileHosts] = m
    }
    suspend fun clearDesktopSites() = context.dataStore.edit {
        it.remove(K.desktopHosts)
        it.remove(K.mobileHosts)
    }
}
