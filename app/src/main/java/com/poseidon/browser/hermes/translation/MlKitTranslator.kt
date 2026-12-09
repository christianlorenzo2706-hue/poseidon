package com.poseidon.browser.hermes.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.poseidon.browser.hermes.Placeholders
import kotlinx.coroutines.tasks.await

/**
 * Traduction hors ligne sur l'appareil (ML Kit Translate). Les modèles de langue (~30 Mo chacun selon
 * Google) se téléchargent depuis l'écran « Modèles » ; ici, aucun téléchargement implicite : un modèle
 * manquant est signalé. Les termes du glossaire et noms propres sont protégés par des jetons.
 */
class MlKitTranslator : TranslationEngine {
    override val label = "Hors ligne · ML Kit"
    override val online = false
    private val translators = HashMap<String, Translator>()
    private val manager = RemoteModelManager.getInstance()

    suspend fun isDownloaded(lang: String): Boolean {
        val code = TranslateLanguage.fromLanguageTag(lang) ?: return false
        return manager.isModelDownloaded(TranslateRemoteModel.Builder(code).build()).await()
    }

    suspend fun downloaded(): Set<String> =
        manager.getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet()

    suspend fun download(lang: String, wifiOnly: Boolean) {
        val code = TranslateLanguage.fromLanguageTag(lang) ?: throw TranslationException("Langue non prise en charge : $lang")
        val cond = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        manager.download(TranslateRemoteModel.Builder(code).build(), cond).await()
    }

    suspend fun delete(lang: String) {
        val code = TranslateLanguage.fromLanguageTag(lang) ?: return
        synchronized(translators) {
            translators.keys.filter { it.startsWith("$code>") || it.endsWith(">$code") }.forEach { translators.remove(it)?.close() }
        }
        manager.deleteDownloadedModel(TranslateRemoteModel.Builder(code).build()).await()
    }

    private fun translator(src: String, dst: String): Translator = synchronized(translators) {
        translators.getOrPut("$src>$dst") {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(src).setTargetLanguage(dst).build())
        }
    }

    override suspend fun translate(req: TranslationRequest): List<String> {
        val src = TranslateLanguage.fromLanguageTag(req.sourceLang)
            ?: throw TranslationException("Langue d'origine « ${req.sourceLang} » non prise en charge hors ligne.")
        val dst = TranslateLanguage.fromLanguageTag(req.targetLang)
            ?: throw TranslationException("Langue cible « ${req.targetLang} » non prise en charge hors ligne.")
        if (src == dst) return req.texts
        for (l in listOf(src, dst)) {
            if (l != TranslateLanguage.ENGLISH && !isDownloaded(l)) {
                throw TranslationException("Modèle hors ligne « ${Languages.name(l)} » non installé.", missingModel = l)
            }
        }
        val t = translator(src, dst)
        return req.texts.map { text ->
            // lettrage en majuscules : ML Kit le laisse souvent tel quel
            val p = Placeholders.protect(com.poseidon.browser.hermes.Lettering.sentenceCase(text), req.glossary)
            val out = t.translate(p.text).await()
            val r = Placeholders.restore(out, p.tokens)
            // jeton altéré par le moteur : le terme imposé est ajouté pour ne pas perdre le nom propre
            if (r.lost.isEmpty()) r.text else r.text + " (" + r.lost.joinToString(", ") + ")"
        }
    }

    override fun release() = synchronized(translators) {
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
    }
}
