package com.poseidon.browser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import com.poseidon.browser.AppContainer
import com.poseidon.browser.ui.screens.BrowserScreen
import com.poseidon.browser.ui.screens.LockScreen
import com.poseidon.browser.ui.theme.PoseidonTheme

@Composable
fun PoseidonRoot(container: AppContainer, activity: FragmentActivity) {
    val browser = container.browser
    val locked by container.lock.locked.collectAsState()
    PoseidonTheme(browser.settings.theme) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // Tant que le verrou n'est pas levé, aucun contenu web n'est composé ni affiché.
            LaunchedEffect(locked) {
                container.tabs.tabs.forEach { t -> t.webView?.let { if (locked) it.onPause() else it.onResume() } }
            }
            when {
                !browser.ready -> Unit
                locked -> LockScreen(container, activity)
                else -> BrowserScreen(container, activity)
            }
        }
    }
}
