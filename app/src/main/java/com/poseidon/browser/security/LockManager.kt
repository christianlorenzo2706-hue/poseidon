package com.poseidon.browser.security

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.poseidon.browser.data.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Gestionnaire de verrouillage : écoute l'extinction de l'écran, le passage en arrière-plan
 * (cycle de vie du processus) et le démarrage à froid.
 */
class LockManager(private val context: Context, val credentials: CredentialStore) {
    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked

    @Volatile var settings: AppSettings = AppSettings()
        private set
    private var settingsLoaded = false
    private var backgroundSince: Long? = null
    private var deviceLockedWhileAway = false

    val isEnabled: Boolean get() = settings.lockEnabled && credentials.hasCredential()

    fun onSettings(s: AppSettings) {
        val first = !settingsLoaded
        settings = s
        settingsLoaded = true
        if (first) apply(LockPolicy.Event.APP_START)
        if (!isEnabled) _locked.value = false
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> apply(LockPolicy.Event.SCREEN_OFF)
            }
        }
    }

    fun start() {
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(screenReceiver, filter)
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                backgroundSince = SystemClock.elapsedRealtime()
                deviceLockedWhileAway = false
            }

            override fun onStart(owner: LifecycleOwner) {
                val km = context.getSystemService(KeyguardManager::class.java)
                if (deviceLockedWhileAway || km?.isKeyguardLocked == true) apply(LockPolicy.Event.DEVICE_LOCKED)
                apply(LockPolicy.Event.RETURN_FROM_BACKGROUND)
                backgroundSince = null
            }
        })
    }

    /** Appelé quand l'utilisateur ferme complètement l'application (activité terminée). */
    fun onTaskClosed() = apply(LockPolicy.Event.TASK_REMOVED)

    fun apply(event: LockPolicy.Event) {
        if (event == LockPolicy.Event.SCREEN_OFF) deviceLockedWhileAway = true
        if (!settingsLoaded) return
        if (LockPolicy.shouldLock(isEnabled, event, SystemClock.elapsedRealtime(), backgroundSince,
                settings.lockDelaySec, settings.lockOnBackground)) {
            _locked.value = true
        }
    }

    fun unlock() { _locked.value = false }

    /** Durée restante avant de pouvoir réessayer (ms), 0 si autorisé. */
    fun lockoutRemaining(): Long {
        val wait = LockPolicy.lockoutMillis(credentials.failedAttempts())
        if (wait == 0L) return 0
        val elapsed = System.currentTimeMillis() - credentials.lastFailureAt()
        return (wait - elapsed).coerceAtLeast(0)
    }

    fun tryUnlock(secret: String): Boolean {
        if (lockoutRemaining() > 0) return false
        val ok = credentials.verify(secret)
        if (ok) unlock()
        return ok
    }
}
