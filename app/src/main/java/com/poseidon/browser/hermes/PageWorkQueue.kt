package com.poseidon.browser.hermes

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/**
 * File de traitement des pages : un seul traitement lourd à la fois (OCR + traduction), la page affichée
 * d'abord, puis les pages préchargées dans l'ordre de proximité. Quand l'utilisateur change de page,
 * [retain] retire de la file les pages qui ne sont plus voulues et annule le traitement en cours s'il
 * concerne une page abandonnée : un changement rapide de page ne laisse aucune traduction tardive
 * s'appliquer à la mauvaise page (le résultat est de toute façon vérifié par clé avant affichage).
 */
class PageWorkQueue(private val scope: CoroutineScope, private val work: suspend (Task) -> Unit) {

    data class Task(val index: Int, val key: String, val priority: Int)

    private val lock = Any()
    private val pending = LinkedHashMap<Int, Task>()
    private var running: Task? = null
    private var runningJob: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var loop: Job? = null
    /** Journal (pour les tests) des tâches réellement terminées / annulées. */
    val completed = mutableListOf<Task>()
    val cancelled = mutableListOf<Task>()

    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch {
            for (u in wake) {
                while (true) {
                    val next = synchronized(lock) {
                        val t = pending.values.minByOrNull { it.priority } ?: return@synchronized null
                        pending.remove(t.index); running = t; t
                    } ?: break
                    val job = scope.launch {
                        try { work(next); synchronized(lock) { completed += next } }
                        catch (e: CancellationException) { synchronized(lock) { cancelled += next }; throw e }
                    }
                    synchronized(lock) { runningJob = job }
                    job.join()
                    synchronized(lock) { running = null; runningJob = null }
                }
            }
        }
    }

    /** Ajoute ou met à jour une page ; une même page avec la même clé n'est pas dupliquée. */
    fun submit(task: Task) {
        synchronized(lock) {
            val r = running
            if (r != null && r.index == task.index && r.key == task.key) return
            pending[task.index] = task
        }
        wake.trySend(Unit)
    }

    /** Ne garde que les pages [wanted] ; annule le traitement en cours s'il n'est plus voulu. */
    fun retain(wanted: Set<Int>) {
        synchronized(lock) {
            pending.keys.retainAll(wanted)
            val r = running
            if (r != null && r.index !in wanted) runningJob?.cancel()
        }
    }

    fun cancelAll() {
        synchronized(lock) { pending.clear(); runningJob?.cancel() }
    }

    fun stop() { cancelAll(); loop?.cancel(); loop = null }

    fun pendingIndexes(): List<Int> = synchronized(lock) { pending.values.sortedBy { it.priority }.map { it.index } }
}
