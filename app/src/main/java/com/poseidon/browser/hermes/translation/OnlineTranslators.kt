package com.poseidon.browser.hermes.translation

import com.poseidon.browser.hermes.GlossaryTerm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException

/** Requête HTTP minimale (texte uniquement). Les erreurs réseau deviennent des [TranslationException] lisibles. */
internal object Http {
    fun post(url: String, headers: Map<String, String>, body: String, contentType: String, timeoutMs: Int = 30_000): String {
        val c = (URL(url).openConnection() as HttpURLConnection)
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = timeoutMs
            c.doOutput = true
            c.setRequestProperty("Content-Type", contentType)
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = when (code) {
                    401, 403 -> "clé API refusée ($code)"
                    429 -> "trop de requêtes (429), réessayez plus tard"
                    456 -> "quota de caractères épuisé (456)"
                    else -> "erreur du service ($code)"
                }
                throw TranslationException("Service en ligne : $msg.")
            }
            return text
        } catch (e: UnknownHostException) {
            throw TranslationException("Pas de connexion au service en ligne.", offline = true)
        } catch (e: java.net.SocketTimeoutException) {
            throw TranslationException("Le service en ligne ne répond pas (délai dépassé).", offline = true)
        } catch (e: IOException) {
            throw TranslationException("Connexion interrompue : ${e.javaClass.simpleName}.", offline = true)
        } finally {
            c.disconnect()
        }
    }
}

/**
 * DeepL (clé personnelle ; les clés gratuites se terminent par « :fx »). Seul le texte reconnu est envoyé.
 * Contexte : le texte des pages précédentes est passé dans le paramètre « context » (non traduit, non facturé).
 * Glossaire : chaque terme est remplacé par sa forme imposée, entourée d'une balise ignorée par DeepL.
 */
class DeepLTranslator(private val apiKey: String) : TranslationEngine {
    override val label = "En ligne · DeepL"
    override val online = true

    override suspend fun translate(req: TranslationRequest): List<String> = withContext(Dispatchers.IO) {
        val host = if (apiKey.trim().endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        val body = JSONObject()
        val texts = JSONArray()
        req.texts.forEach { texts.put(protect(xmlEscape(it), req.glossary)) }
        body.put("text", texts)
        body.put("target_lang", deeplTarget(req.targetLang))
        if (req.sourceLang.isNotBlank() && req.sourceLang != "und") body.put("source_lang", req.sourceLang.substringBefore('-').uppercase())
        body.put("tag_handling", "xml")
        body.put("ignore_tags", JSONArray().put("keep"))
        if (req.context.isNotEmpty()) body.put("context", req.context.takeLast(2).joinToString("\n") { it.first }.take(4000))
        val resp = Http.post("$host/v2/translate", mapOf("Authorization" to "DeepL-Auth-Key ${apiKey.trim()}"), body.toString(), "application/json")
        val arr = JSONObject(resp).getJSONArray("translations")
        List(arr.length()) { i -> xmlUnescape(arr.getJSONObject(i).getString("text").replace(Regex("</?keep>"), "")) }
    }

    private fun protect(text: String, glossary: List<GlossaryTerm>): String {
        var out = text
        glossary.filter { it.source.isNotBlank() }.sortedByDescending { it.source.length }.forEach {
            out = out.replace(xmlEscape(it.source), "<keep>${xmlEscape(it.target.ifBlank { it.source })}</keep>", ignoreCase = true)
        }
        return out
    }

    private fun deeplTarget(lang: String) = when (lang.lowercase()) {
        "en" -> "EN-US"; "pt" -> "PT-PT"; "zh" -> "ZH"; else -> lang.substringBefore('-').uppercase()
    }

    companion object {
        fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        fun xmlUnescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
    }
}

/**
 * Service de discussion compatible OpenAI (OpenAI, OpenRouter, Mistral, serveur local…) avec votre clé.
 * Traduction contextuelle : consigne de traduction de manga, glossaire, pages précédentes, longueur
 * maximale par bulle (le modèle raccourcit si nécessaire). Réponse attendue : tableau JSON de chaînes.
 */
class OpenAiTranslator(private val baseUrl: String, private val model: String, private val apiKey: String) : TranslationEngine {
    override val label = "En ligne · ${model.ifBlank { "IA" }}"
    override val online = true

    fun buildPrompt(req: TranslationRequest): Pair<String, String> {
        val target = Languages.name(req.targetLang)
        val sys = buildString {
            append("You translate manga/comic speech bubbles into ").append(target).append(" (").append(req.targetLang).append("). ")
            append("Keep the tone, register and character voice; translate naturally, not literally. ")
            append("Keep proper nouns unless the glossary says otherwise. Do not add notes or explanations. ")
            append("Answer ONLY with a JSON array of strings, one per input bubble, same order and same count.")
        }
        val user = buildString {
            if (req.glossary.isNotEmpty()) {
                append("Glossary (source => required translation):\n")
                req.glossary.forEach { append("- ").append(it.source).append(" => ").append(it.target.ifBlank { it.source }).append('\n') }
                append('\n')
            }
            if (req.context.isNotEmpty()) {
                append("Previous pages of the same chapter, for context only (do not translate again):\n")
                req.context.takeLast(2).forEach { (o, t) -> append("Original: ").append(o.take(1500)).append("\nTranslation: ").append(t.take(1500)).append("\n") }
                append('\n')
            }
            append("Source language: ").append(req.sourceLang).append('\n')
            append("Bubbles to translate (JSON):\n")
            val arr = JSONArray()
            req.texts.forEachIndexed { i, t ->
                val o = JSONObject().put("id", i).put("text", t)
                req.maxChars?.getOrNull(i)?.let { o.put("max_chars", it) }
                arr.put(o)
            }
            append(arr.toString())
            if (req.maxChars != null) append("\nIf a translation would exceed max_chars, shorten it while keeping the meaning.")
        }
        return sys to user
    }

    override suspend fun translate(req: TranslationRequest): List<String> = withContext(Dispatchers.IO) {
        val (sys, user) = buildPrompt(req)
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", sys))
                .put(JSONObject().put("role", "user").put("content", user)))
        val url = baseUrl.trimEnd('/') + "/chat/completions"
        val resp = Http.post(url, mapOf("Authorization" to "Bearer ${apiKey.trim()}"), body.toString(), "application/json", timeoutMs = 60_000)
        val content = JSONObject(resp).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        parseArray(content, req.texts.size)
    }

    companion object {
        /** Extrait le tableau JSON de la réponse (éventuellement entourée de ```json). */
        fun parseArray(content: String, expected: Int): List<String> {
            val start = content.indexOf('['); val end = content.lastIndexOf(']')
            if (start < 0 || end <= start) throw TranslationException("Réponse du service illisible (pas de tableau JSON).")
            val arr = try { JSONArray(content.substring(start, end + 1)) } catch (e: Exception) {
                throw TranslationException("Réponse du service illisible (JSON invalide).")
            }
            val out = List(arr.length()) { i ->
                when (val v = arr.get(i)) { is JSONObject -> v.optString("text", v.optString("translation")); else -> v.toString() }
            }
            if (out.size != expected) throw TranslationException("Réponse du service incomplète (${out.size}/$expected bulles).")
            return out
        }
    }
}

@Suppress("unused")
private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
