package com.poseidon.browser.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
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
    val keepScreenOn: Boolean = false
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
            keepScreenOn = p[K.keepScreenOn] ?: false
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
}
