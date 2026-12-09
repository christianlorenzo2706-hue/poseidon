package com.poseidon.browser

import android.Manifest
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.snapshotFlow
import com.poseidon.browser.ui.PoseidonRoot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val container get() = (application as PoseidonApp).container
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val cb = pendingFileCallback
        pendingFileCallback = null
        cb?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val browser = container.browser
        container.tabs.webViewFactory = { tab -> browser.createWebView(this, tab) }
        browser.fileChooser = { cb, params ->
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = cb
            try {
                fileLauncher.launch(params.createIntent()); true
            } catch (e: Exception) {
                pendingFileCallback = null; cb.onReceiveValue(null); false
            }
        }
        browser.requestStoragePermission = { storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) }

        setContent { PoseidonRoot(container, this) }

        // Masquer le contenu dans les applications récentes (protection activée ou onglet privé),
        // garder l'écran allumé si demandé, et gérer le mode immersif.
        lifecycleScope.launch {
            snapshotFlow {
                val s = browser.settings
                Triple(s.lockEnabled || container.tabs.current?.isPrivate == true, s.keepScreenOn,
                    browser.fullscreen || browser.customView != null || container.reader.session != null)
            }.collect { (hide, keepOn, immersive) ->
                applySecure(hide)
                if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                applyImmersive(immersive)
            }
        }
        handleIntent(intent, coldStart = savedInstanceState == null)
    }

    private fun applySecure(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) {
            // Android 13+ : aperçu masqué dans les récents, captures d'écran toujours possibles.
            setRecentsScreenshotEnabled(!hide)
        } else {
            if (hide) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun applyImmersive(on: Boolean) {
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctrl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, coldStart = false)
    }

    private fun handleIntent(intent: Intent?, coldStart: Boolean) {
        // Version de développement uniquement : ouverture d'un dossier de test dans le lecteur (tests sur émulateur).
        if (BuildConfig.DEBUG) intent?.getStringExtra("poseidon.test.openDir")?.let { name ->
            val dir = java.io.File(filesDir, name).takeIf { it.isDirectory } ?: java.io.File(getExternalFilesDir(null), name)
            val files = dir.listFiles()?.filter { it.isFile }?.sortedWith { a, b -> com.poseidon.browser.reader.ReaderMath.naturalCompare(a.name, b.name) }.orEmpty()
            if (files.isNotEmpty()) container.reader.openLocal(files.map { android.net.Uri.fromFile(it) }, name)
            return
        }
        intent ?: return
        val browser = container.browser
        val url: String = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            Intent.ACTION_WEB_SEARCH -> intent.getStringExtra(SearchManager.QUERY)?.let {
                com.poseidon.browser.browser.UrlInput.toUrl(it, browser.settings.searchEngine)
            }
            else -> null
        } ?: return
        // Le lien est ouvert dans un nouvel onglet une fois la session restaurée.
        lifecycleScope.launch {
            snapshotFlow { browser.ready }.first { it }
            container.tabs.newTab(url, isPrivate = false)
        }
        if (coldStart) intent.action = null
    }

    override fun onStop() {
        super.onStop()
        val c = container
        c.scope.launch {
            c.browser.saveSessionNow()
            c.adBlock.flushStats()
            c.cache.enforceLimit(c.browser.settings.cacheMaxMb, c.tabs.current?.webView)
        }
    }

    override fun onDestroy() {
        if (isFinishing) container.lock.onTaskClosed()
        container.browser.fileChooser = null
        container.browser.requestStoragePermission = null
        if (container.browser.customView != null) container.browser.hideCustomView()
        container.tabs.suspendAll()
        container.tabs.webViewFactory = null
        super.onDestroy()
    }
}
