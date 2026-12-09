package com.poseidon.browser.security

/**
 * Règles de verrouillage pures (testables sans Android). Les temps sont en millisecondes
 * d'horloge monotone (SystemClock.elapsedRealtime) pour ne pas dépendre de l'heure système.
 */
object LockPolicy {
    val DELAY_CHOICES = listOf(0 to "Immédiatement", 30 to "Après 30 secondes", 60 to "Après 1 minute", 300 to "Après 5 minutes")

    enum class Event { APP_START, SCREEN_OFF, DEVICE_LOCKED, TASK_REMOVED, RETURN_FROM_BACKGROUND }

    /**
     * @param backgroundSince instant de passage en arrière-plan (null si l'app n'y est pas allée)
     */
    fun shouldLock(
        enabled: Boolean,
        event: Event,
        now: Long,
        backgroundSince: Long?,
        delaySec: Int,
        lockOnBackground: Boolean
    ): Boolean {
        if (!enabled) return false
        return when (event) {
            // Démarrage à froid (redémarrage du téléphone, fermeture complète), écran éteint,
            // téléphone verrouillé ou tâche fermée : verrouillage immédiat, sans délai.
            Event.APP_START, Event.SCREEN_OFF, Event.DEVICE_LOCKED, Event.TASK_REMOVED -> true
            Event.RETURN_FROM_BACKGROUND -> {
                if (!lockOnBackground || backgroundSince == null) false
                else now - backgroundSince >= delaySec * 1000L
            }
        }
    }

    /** Délai d'attente imposé après des échecs successifs (anti force brute). */
    fun lockoutMillis(failedAttempts: Int): Long = when {
        failedAttempts < 5 -> 0L
        failedAttempts < 10 -> 30_000L
        else -> 5 * 60_000L
    }

    fun isValidPin(pin: String) = pin.length in 4..12 && pin.all { it.isDigit() }
    fun isValidPassword(pw: String) = pw.length >= 6
}
