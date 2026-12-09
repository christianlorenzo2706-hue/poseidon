package com.poseidon.browser

import android.app.Application
import android.content.ComponentCallbacks2
import com.poseidon.browser.adblock.AdBlockManager
import com.poseidon.browser.ariane.ArianeManager
import com.poseidon.browser.browser.BrowserController
import com.poseidon.browser.browser.DownloadHelper
import com.poseidon.browser.cache.CacheManager
import com.poseidon.browser.data.AppDatabase
import com.poseidon.browser.data.SettingsRepository
import com.poseidon.browser.reader.ReaderController
import com.poseidon.browser.security.CredentialStore
import com.poseidon.browser.security.LockManager
import com.poseidon.browser.tabs.TabManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Conteneur des composants de l'application (injection manuelle, sans framework). */
class AppContainer(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db = AppDatabase.create(app)
    val settings = SettingsRepository(app)
    val credentials = CredentialStore(app)
    val lock = LockManager(app, credentials)
    val adBlock = AdBlockManager(app, scope, db.blockStats(), db.siteConfig(), settings)
    val ariane = ArianeManager(db.ariane(), scope)
    val tabs = TabManager(db.tabSession())
    val downloads = DownloadHelper(app, db.downloads())
    val cache = CacheManager(app)
    val browser = BrowserController(app, scope, db, settings, adBlock, ariane, tabs, downloads, cache, lock)
    val reader = ReaderController(app, scope, db.readerPositions(), browser, adBlock)
    val hermes = com.poseidon.browser.hermes.HermesController(app, scope, browser, db.glossary(), com.poseidon.browser.security.SecretStore(app))

    fun start() {
        lock.start()
        adBlock.start()
        browser.start()
        browser.onOnline = { reader.onOnline(); hermes.onOnline() }
    }
}

class PoseidonApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // Version de développement uniquement : inspection des pages depuis un ordinateur (jamais en version publiée).
        if (BuildConfig.DEBUG) android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        container = AppContainer(this)
        container.start()
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Mémoire faible : on met en veille tous les onglets en arrière-plan.
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            container.tabs.suspendBackground()
            container.hermes.trimMemory()
        }
    }
}
