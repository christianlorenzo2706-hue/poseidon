package com.poseidon.browser.hermes

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.poseidon.browser.adblock.DomainUtils
import com.poseidon.browser.browser.BrowserController
import com.poseidon.browser.data.AppSettings
import com.poseidon.browser.data.GlossaryDao
import com.poseidon.browser.data.GlossaryEntity
import com.poseidon.browser.hermes.ocr.OcrEngine
import com.poseidon.browser.hermes.rendering.HermesOverlay
import com.poseidon.browser.hermes.rendering.PageAnalyzer
import com.poseidon.browser.hermes.translation.DeepLTranslator
import com.poseidon.browser.hermes.translation.MlKitTranslator
import com.poseidon.browser.hermes.translation.OpenAiTranslator
import com.poseidon.browser.hermes.translation.TranslationEngine
import com.poseidon.browser.hermes.translation.TranslationException
import com.poseidon.browser.hermes.translation.TranslationRequest
import com.poseidon.browser.reader.ImageInfo
import com.poseidon.browser.reader.PageState
import com.poseidon.browser.reader.ReaderSession
import com.poseidon.browser.reader.ReaderSource
import com.poseidon.browser.reader.ReadingDirection
import com.poseidon.browser.security.SecretStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Hermès : traduction des pages du lecteur plein écran.
 *
 * Chaîne : fichier d'origine → OCR local → regroupement en bulles + contour → identification de la langue
 * → traduction (hors ligne, ou en ligne avec votre clé : texte uniquement) → nettoyage des pixels d'encre
 * → mise en page dans la bulle → calque réversible au-dessus de l'image.
 *
 * Ressources : une seule page traitée à la fois, hors du fil principal ; page affichée prioritaire ;
 * N pages suivantes préparées (N réduit sur appareil à faible mémoire) ; annulation au changement de page ;
 * aucune analyse quand Hermès est désactivé ou en mode Original (modèles libérés) ; caches mémoire et disque bornés.
 */
class HermesController(
    private val app: Context,
    private val scope: CoroutineScope,
    private val browser: BrowserController,
    private val glossaryDao: GlossaryDao,
    val secrets: SecretStore
) {
    private val settings: AppSettings get() = browser.settings

    val lowRam: Boolean by lazy {
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.isLowRamDevice || am.memoryClass <= 192
    }
    private val am by lazy { app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager }

    val rootDir get() = File(app.cacheDir, "hermes").apply { mkdirs() }
    private val patchDir get() = File(rootDir, "patches").apply { mkdirs() }

    private var ocrEngine: OcrEngine? = null
    private fun ocr(): OcrEngine = ocrEngine ?: OcrEngine(
        maxWidth = if (lowRam) 1600 else 2400, tileHeight = if (lowRam) 1600 else 2400
    ).also { ocrEngine = it }
    private val analyzer by lazy { PageAnalyzer(patchDir) }
    val offline by lazy { MlKitTranslator() }
    private val languageId by lazy { LanguageIdentification.getClient() }

    /** Afficher l'image d'origine au lieu du calque traduit (bascule instantanée, rien n'est recalculé). */
    var showOriginal by mutableStateOf(false)

    /** Session de lecture suivie (une seule à la fois). */
    var current: HermesSession? = null
        private set

    private val memory = object : LruCache<String, Cached>(if (lowRam) 6 else 16) {}
    private data class Cached(val bubbles: List<RenderedBubble>, val engineLabel: String, val lang: String, val skipped: Int)

    class HermesSession(val session: ReaderSession) {
        val states = mutableStateMapOf<Int, HermesPageState>()
        val overlays = mutableStateMapOf<Int, HermesOverlay>()
        internal val analyses = HashMap<String, PageAnalysis>()
        internal var script: OcrScript? = null
        internal val pageTexts = HashMap<Int, Pair<String, String>>()
        internal val selected = HashMap<Int, MutableSet<Int>>()
        internal val pendingTaps = HashMap<Int, MutableList<Pair<Float, Float>>>()
        internal val zones = HashMap<Int, MutableList<Box>>()
        internal val forced = HashSet<Int>()
        internal lateinit var queue: PageWorkQueue
        internal var activeLabel by mutableStateOf<String?>(null)
        val label: String? get() = activeLabel
    }

    private var releaseJob: Job? = null

    // ---------------------------------------------------------------- cycle de vie

    fun attach(session: ReaderSession): HermesSession {
        current?.let { if (it.session === session) return it }
        detach()
        releaseJob?.cancel()
        val hs = HermesSession(session)
        hs.queue = PageWorkQueue(scope) { task -> process(hs, task) }
        hs.queue.start()
        current = hs
        showOriginal = false
        return hs
    }

    /** Lecteur fermé : annulation, libération des calques ; les modèles sont libérés peu après. */
    fun detach() {
        val hs = current ?: return
        current = null
        hs.queue.stop()
        hs.overlays.values.forEach { it.release() }
        hs.overlays.clear()
        scheduleRelease()
    }

    private fun scheduleRelease(delayMs: Long = 20_000) {
        releaseJob?.cancel()
        releaseJob = scope.launch {
            delay(delayMs)
            if (current == null || !active()) releaseModels()
        }
    }

    fun releaseModels() {
        ocrEngine?.release(); ocrEngine = null
        offline.release()
    }

    /** Mémoire faible (onTrimMemory) : cache mémoire vidé, modèles libérés si rien n'est en cours. */
    fun trimMemory() {
        memory.evictAll()
        current?.analyses?.clear()
        if (current == null || !active()) releaseModels()
    }

    fun active() = settings.hermesEnabled && settings.hermesMode != HermesMode.ORIGINAL

    /** Hermès désactivé ou mode Original : plus aucune analyse, calques retirés, modèles libérés. */
    fun onSettingsChanged() {
        val hs = current ?: return
        if (!active()) {
            hs.queue.cancelAll()
            hs.states.keys.toList().forEach { if (hs.states[it] is HermesPageState.Working) hs.states[it] = HermesPageState.Idle }
            scheduleRelease(5_000)
        }
    }

    // ---------------------------------------------------------------- planification

    fun preloadCount(): Int {
        val base = settings.hermesPreload.coerceIn(0, 3)
        val info = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        return when {
            info.lowMemory -> 0
            lowRam -> minOf(base, 1)
            else -> base
        }
    }

    private fun pageKey(s: ReaderSession, i: Int): String? = (s.states[i] as? PageState.Ready)?.info?.file?.path

    /** Page affichée (ou chargée) : en mode Automatique, traite la page puis prépare les suivantes. */
    fun onPage(session: ReaderSession, index: Int) {
        val hs = current?.takeIf { it.session === session } ?: return
        if (!active()) return
        val wanted = LinkedHashSet<Int>()
        if (settings.hermesMode == HermesMode.AUTO) {
            wanted += index
            for (k in 1..preloadCount()) if (index + k < session.pages.size) wanted += index + k
        }
        wanted += hs.forced.filter { it == index }
        hs.queue.retain(wanted + hs.forced)
        wanted.forEachIndexed { prio, i ->
            val key = pageKey(session, i) ?: return@forEachIndexed
            if (hs.states[i] is HermesPageState.Done || hs.states[i] is HermesPageState.Failed) return@forEachIndexed
            hs.queue.submit(PageWorkQueue.Task(i, key, prio))
        }
    }

    /** « Traduire la page » (modes Manuel / Sélectif) et « Nouvelle tentative ». */
    fun translatePage(session: ReaderSession, index: Int, retry: Boolean = false) {
        val hs = current?.takeIf { it.session === session } ?: return
        if (!settings.hermesEnabled) { browser.message("Activez Hermès d'abord."); return }
        val key = pageKey(session, index) ?: run { browser.message("Image pas encore chargée."); return }
        if (retry) clearPage(hs, index, keepAnalysis = false)
        hs.forced += index
        hs.states[index] = HermesPageState.Working("En file d'attente…")
        hs.queue.submit(PageWorkQueue.Task(index, key + if (retry) "#${System.nanoTime()}" else "", 0))
    }

    /** Mode Sélectif : appui sur un point de l'image (coordonnées d'origine). */
    fun selectAt(session: ReaderSession, index: Int, sx: Float, sy: Float) {
        val hs = current?.takeIf { it.session === session } ?: return
        hs.pendingTaps.getOrPut(index) { mutableListOf() } += sx to sy
        translatePage(session, index)
    }

    /** Mode Sélectif : zone tracée (coordonnées d'origine). */
    fun selectZone(session: ReaderSession, index: Int, zone: Box) {
        val hs = current?.takeIf { it.session === session } ?: return
        hs.zones.getOrPut(index) { mutableListOf() } += zone
        translatePage(session, index)
    }

    private fun clearPage(hs: HermesSession, index: Int, keepAnalysis: Boolean) {
        hs.overlays.remove(index)?.release()
        hs.states.remove(index)
        hs.pageTexts.remove(index)
        val path = pageKey(hs.session, index)
        if (!keepAnalysis && path != null) hs.analyses.keys.removeAll { it.startsWith(path) }
    }

    /** Changement de langue / moteur / mode : les calques existants sont recalculés à la demande. */
    fun invalidateAll() {
        val hs = current ?: return
        hs.queue.cancelAll()
        hs.overlays.values.forEach { it.release() }
        hs.overlays.clear(); hs.states.clear(); hs.pageTexts.clear(); hs.forced.clear()
        hs.selected.clear(); hs.zones.clear(); hs.pendingTaps.clear()
        onPage(hs.session, hs.session.index)
    }

    // ---------------------------------------------------------------- traitement d'une page

    private fun engine(): Pair<TranslationEngine, String?> = when (settings.hermesEngine) {
        HermesEngine.OFFLINE -> offline to null
        HermesEngine.DEEPL -> secrets.get(SecretStore.DEEPL)?.let { DeepLTranslator(it) to null }
            ?: (offline to "Clé DeepL absente : traduction hors ligne.")
        HermesEngine.OPENAI -> secrets.get(SecretStore.OPENAI)?.let { OpenAiTranslator(settings.hermesOpenAiUrl, settings.hermesOpenAiModel, it) to null }
            ?: (offline to "Clé du service en ligne absente : traduction hors ligne.")
    }

    fun seriesKey(s: ReaderSession): String = when {
        s.source == ReaderSource.LOCAL -> s.pageUrl
        s.tab?.arianeTarget != null -> s.tab.arianeTarget!!.url
        else -> DomainUtils.hostOf(s.pageUrl) ?: s.pageUrl
    }

    suspend fun glossary(s: ReaderSession): List<GlossaryTerm> =
        withContext(Dispatchers.IO) { glossaryDao.all(seriesKey(s)).map { GlossaryTerm(it.source, it.target) } }

    suspend fun addGlossary(s: ReaderSession, source: String, target: String) = withContext(Dispatchers.IO) {
        glossaryDao.upsert(GlossaryEntity(seriesKey(s), source.trim(), target.trim(), System.currentTimeMillis()))
    }

    suspend fun removeGlossary(s: ReaderSession, source: String) = withContext(Dispatchers.IO) { glossaryDao.delete(seriesKey(s), source) }

    fun observeGlossary(s: ReaderSession) = glossaryDao.observe(seriesKey(s))

    private fun stillValid(hs: HermesSession, index: Int, info: ImageInfo): Boolean =
        current === hs && (hs.session.states[index] as? PageState.Ready)?.info?.file?.path == info.file.path

    private suspend fun process(hs: HermesSession, task: PageWorkQueue.Task) {
        val index = task.index
        val info = (hs.session.states[index] as? PageState.Ready)?.info ?: return
        if (!settings.hermesEnabled) return
        val mode = settings.hermesMode
        val selective = mode == HermesMode.SELECTIVE
        hs.states[index] = HermesPageState.Working("Analyse du texte…")
        try {
            val hash = withContext(Dispatchers.IO) { HermesKeys.contentHash(info.file) }
            val target = settings.hermesTarget
            val (engine, engineNote) = engine()
            val terms = glossary(hs.session)
            val outside = settings.hermesOutsideBubbles
            // ---------- cache (pages complètes uniquement)
            val scriptHint = settings.hermesSource.takeIf { it != "auto" }?.let { OcrScript.forLanguage(it) } ?: hs.script
            if (!selective && scriptHint != null) {
                val trKey = HermesKeys.translation(hash, scriptHint.name, settings.hermesSource, target, engine.label, Placeholders.hashOf(terms), outside)
                val cached = memory.get(trKey) ?: withContext(Dispatchers.IO) { readDisk(trKey) }
                if (cached != null) {
                    show(hs, index, info, trKey, cached, engineNote)
                    return
                }
            }
            // ---------- OCR + bulles
            val analysis = analyze(hs, info, hash)
            coroutineContext.ensureActive()
            val rtl = analysis.script == OcrScript.JAPANESE || browser.settings.readerDirection == ReadingDirection.RTL
            val groups: List<TextGroup> = if (!selective) analysis.groups else {
                val sel = hs.selected.getOrPut(index) { mutableSetOf() }
                hs.pendingTaps.remove(index)?.forEach { (x, y) ->
                    val hit = analysis.groups.firstOrNull { (it.bubble ?: it.textBox.inflate(it.textBox.width / 5, it.textBox.height / 5)).contains(x, y) }
                        ?: analysis.groups.minByOrNull { kotlin.math.hypot(it.textBox.centerX - x, it.textBox.centerY - y) }
                            ?.takeIf { kotlin.math.hypot(it.textBox.centerX - x, it.textBox.centerY - y) < maxOf(it.textBox.width, it.textBox.height) * 1.5f }
                    if (hit != null) sel += hit.id else browser.message("Aucun texte reconnu à cet endroit.")
                }
                val zoneGroups = hs.zones[index].orEmpty().flatMapIndexed { zi, z ->
                    hs.states[index] = HermesPageState.Working("Lecture de la zone…")
                    val lines = ocr().recognize(info, analysis.script, z)
                    withContext(Dispatchers.Default) { analyzer.groups(info, lines, rtl) }.map { it.copy(id = 10_000 + zi * 100 + it.id) }
                }
                analysis.groups.filter { it.id in sel } + zoneGroups
            }
            val candidates = groups.filter { BubbleGrouper.isTranslatable(it.text) && !it.sfx && (it.inBubble || outside || selective) }
            val skipped = groups.size - candidates.size
            if (candidates.isEmpty()) {
                val note = when {
                    analysis.groups.isEmpty() -> "Aucun texte reconnu sur cette page."
                    selective -> "Touchez une bulle ou tracez une zone à traduire."
                    else -> "Aucune bulle à traduire (texte hors bulle ou onomatopées ignorés)."
                }
                if (stillValid(hs, index, info)) hs.states[index] = HermesPageState.Done("", emptyList(), engine.label, analysis.language, skipped, note)
                return
            }
            // ---------- traduction (texte uniquement)
            hs.states[index] = HermesPageState.Working(if (engine.online) "Traduction en ligne…" else "Traduction hors ligne…")
            val context = (1..2).mapNotNull { hs.pageTexts[index - it] }.reversed()
            val maxChars = if (engine is OpenAiTranslator) candidates.map { analyzer.let { a -> com.poseidon.browser.hermes.TextFitter.capacity(a.area(it), a.minFontSize(info.width)) } } else null
            val req = TranslationRequest(analysis.language, target, candidates.map { it.text }, terms, context, maxChars)
            var usedLabel = engine.label
            var note = engineNote
            val translated = try {
                engine.translate(req)
            } catch (e: TranslationException) {
                if (engine.online && e.offline) {
                    // connexion perdue : repli hors ligne si les modèles sont installés
                    usedLabel = offline.label
                    note = "Service en ligne injoignable : traduit hors ligne."
                    offline.translate(req)
                } else throw e
            }
            coroutineContext.ensureActive()
            // ---------- rendu
            hs.states[index] = HermesPageState.Working("Mise en page…")
            val bubbles = withContext(Dispatchers.Default) {
                candidates.mapIndexed { k, g ->
                    coroutineContext.ensureActive()
                    render(info, g, translated.getOrElse(k) { "" }, "${hash.take(16)}-${task.key.hashCode().toUInt()}-${g.id}")
                }
            }
            val trKey = HermesKeys.translation(hash, analysis.script.name, settings.hermesSource, target, usedLabel, Placeholders.hashOf(terms), outside)
            val cached = Cached(bubbles, usedLabel, analysis.language, skipped)
            if (!selective && note == null) {
                memory.put(trKey, cached)
                withContext(Dispatchers.IO) { writeDisk(trKey, cached) }
            }
            hs.pageTexts[index] = candidates.joinToString("\n") { it.text } to translated.joinToString("\n")
            show(hs, index, info, trKey, cached, note)
        } catch (e: CancellationException) {
            if (hs.states[index] is HermesPageState.Working) hs.states[index] = HermesPageState.Idle
            throw e
        } catch (e: TranslationException) {
            if (stillValid(hs, index, info)) hs.states[index] = HermesPageState.Failed(e.message ?: "Traduction impossible.")
            if (e.missingModel != null) browser.message("Modèle de langue manquant : Paramètres › Hermès › Modèles hors ligne.")
        } catch (e: OutOfMemoryError) {
            memory.evictAll(); hs.analyses.clear()
            if (stillValid(hs, index, info)) hs.states[index] = HermesPageState.Failed("Mémoire insuffisante pour analyser cette page.")
        } catch (e: Exception) {
            Log.w("Hermes", "page $index", e)
            if (stillValid(hs, index, info)) hs.states[index] = HermesPageState.Failed("Analyse impossible : ${e.message ?: e.javaClass.simpleName}")
        } finally {
            hs.forced -= index
        }
    }

    private suspend fun analyze(hs: HermesSession, info: ImageInfo, hash: String): PageAnalysis {
        val src = settings.hermesSource
        val forced = OcrScript.forLanguage(src)
        val aKey = info.file.path + "|" + hash + "|" + (forced ?: hs.script)?.name
        hs.analyses[aKey]?.let { return it }
        val ocr = ocr()
        var script = forced ?: hs.script
        var lines: List<OcrLine> = emptyList()
        if (script != null) {
            lines = ocr.recognize(info, script)
            // écriture retenue sur une page précédente mais (presque) rien lu ici : nouvelle détection
            if (forced == null && scriptScore(script, lines) < 3.0) script = null
        }
        if (script == null) {
            // détection de l'écriture (première page de la session) : la plus « lisible » l'emporte
            var best: Pair<OcrScript, List<OcrLine>>? = null
            var bestScore = -1.0
            for (s in listOf(OcrScript.JAPANESE, OcrScript.LATIN, OcrScript.KOREAN, OcrScript.CHINESE)) {
                coroutineContext.ensureActive()
                val l = ocr.recognize(info, s)
                val score = scriptScore(s, l)
                if (score > bestScore) { bestScore = score; best = s to l }
                if (s == OcrScript.JAPANESE && l.any { line -> line.text.any { isKana(it) } }) break
            }
            script = best!!.first; lines = best.second
            if (lines.isNotEmpty()) hs.script = script
        }
        val rtl = script == OcrScript.JAPANESE || settings.readerDirection == ReadingDirection.RTL
        val groups = withContext(Dispatchers.Default) { analyzer.groups(info, lines, rtl) }
        val language = if (src != "auto") src else identify(groups.joinToString(" ") { it.text }, script)
        if (com.poseidon.browser.BuildConfig.DEBUG) groups.forEach { g ->
            Log.d("Hermes", "group ${g.id} '${g.text}' box=${g.textBox} bubble=${g.bubble} sfx=${g.sfx} bg=${g.background} lines=${g.lines.size}")
        }
        val a = PageAnalysis(info.width, info.height, script, language, groups)
        hs.analyses[aKey] = a
        return a
    }

    private fun isKana(c: Char) = c in '\u3040'..'\u30FF'
    private fun scriptScore(s: OcrScript, lines: List<OcrLine>): Double {
        val chars = lines.sumOf { l -> l.text.count { ch -> when (s) {
            OcrScript.JAPANESE -> isKana(ch) || Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN
            OcrScript.KOREAN -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HANGUL
            OcrScript.CHINESE -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN
            OcrScript.LATIN -> ch.isLetter() && ch.code < 0x250
        } } }
        val conf = if (lines.isEmpty()) 0.0 else lines.map { it.confidence.toDouble() }.average()
        return chars * (0.5 + conf) * if (s == OcrScript.LATIN) 0.6 else 1.0
    }

    private suspend fun identify(text: String, script: OcrScript): String {
        if (text.isBlank()) return script.defaultLang
        if (script != OcrScript.LATIN) return script.defaultLang
        return try {
            val l = languageId.identifyLanguage(text).await()
            if (l == "und") script.defaultLang else l
        } catch (_: Exception) {
            script.defaultLang
        }
    }

    private fun render(info: ImageInfo, g: TextGroup, translated: String, name: String): RenderedBubble {
        val fit = analyzer.fit(translated, g, info.width)
        val patch = if (fit.fits) analyzer.cleanPatch(info, g, name) else null
        val light = g.background >= 128
        if (com.poseidon.browser.BuildConfig.DEBUG) Log.d("Hermes", "render ${g.id} '$translated' fits=${fit.fits} size=${fit.size} lines=${fit.lines.size} patch=${patch?.first}")
        return RenderedBubble(
            groupId = g.id, original = g.text, translated = translated,
            patchBox = patch?.first, patchFile = patch?.second?.path,
            textBox = g.textBox, bubble = g.bubble, fit = fit,
            textColor = if (light) 0xFF111111.toInt() else 0xFFF5F5F5.toInt(),
            haloColor = if (light) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        )
    }

    private suspend fun show(hs: HermesSession, index: Int, info: ImageInfo, key: String, c: Cached, note: String?) {
        val overlay = HermesOverlay(key, c.bubbles)
        withContext(Dispatchers.IO) { overlay.loadPatches() }
        if (!stillValid(hs, index, info)) { overlay.release(); return } // la page a changé : résultat ignoré
        hs.overlays.put(index, overlay)?.release()
        hs.activeLabel = c.engineLabel
        hs.states[index] = HermesPageState.Done(key, c.bubbles, c.engineLabel, c.lang, c.skipped, note)
    }

    /**
     * Taille sur le disque des modèles de traduction téléchargés, mesurée dans le dossier où ML Kit les range
     * (no_backup/com.google.mlkit.translate.models/<en_xx>/). Clé "_total" : total mesuré.
     */
    fun modelSizes(): Map<String, Long> {
        val out = HashMap<String, Long>()
        val root = File(app.noBackupFilesDir, "com.google.mlkit.translate.models")
        var total = 0L
        root.listFiles()?.forEach { dir ->
            val size = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            total += size
            val parts = dir.name.split('_')
            if (dir.name != "temp" && parts.size == 2) {
                val lang = if (parts[0] == "en") parts[1] else parts[0]
                out[lang] = (out[lang] ?: 0L) + size
            }
        }
        if (total > 0) out["_total"] = total
        return out
    }

    /** Retour du réseau : les pages en échec sont de nouveau traitées (mode Automatique). */
    fun onOnline() {
        val hs = current ?: return
        hs.states.filterValues { it is HermesPageState.Failed }.keys.forEach { hs.states.remove(it) }
        onPage(hs.session, hs.session.index)
    }

    // ---------------------------------------------------------------- cache disque

    private fun file(key: String) = File(rootDir, HermesKeys.fileName(key) + ".json")

    private fun readDisk(key: String): Cached? {
        val f = file(key)
        if (!f.isFile) return null
        return try {
            val o = JSONObject(f.readText())
            val arr = o.getJSONArray("bubbles")
            val list = List(arr.length()) { i -> bubbleFromJson(arr.getJSONObject(i)) }
            if (list.any { b -> b.patchFile != null && !File(b.patchFile).isFile }) return null
            f.setLastModified(System.currentTimeMillis())
            Cached(list, o.getString("engine"), o.getString("lang"), o.optInt("skipped")).also { memory.put(key, it) }
        } catch (_: Exception) {
            f.delete(); null
        }
    }

    private fun writeDisk(key: String, c: Cached) {
        val arr = JSONArray()
        c.bubbles.forEach { arr.put(bubbleToJson(it)) }
        file(key).writeText(JSONObject().put("engine", c.engineLabel).put("lang", c.lang).put("skipped", c.skipped).put("bubbles", arr).toString())
        trimDisk()
    }

    fun cacheBytes(): Long = rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** Taille maximale : les traductions les plus anciennes (et leurs images de nettoyage) sont supprimées. */
    fun trimDisk() {
        val max = settings.hermesCacheMaxMb.coerceAtLeast(8) * 1024L * 1024L
        val all = rootDir.walkTopDown().filter { it.isFile }.sortedByDescending { it.lastModified() }.toList()
        var total = 0L
        for (f in all) { total += f.length(); if (total > max) f.delete() }
    }

    fun clearCache() {
        memory.evictAll()
        current?.let { hs -> hs.analyses.clear() }
        rootDir.deleteRecursively()
    }

    private fun boxJson(b: Box?) = b?.let { JSONArray().put(it.left).put(it.top).put(it.right).put(it.bottom) }
    private fun boxOf(a: JSONArray?) = a?.let { Box(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3)) }

    private fun bubbleToJson(b: RenderedBubble) = JSONObject()
        .put("id", b.groupId).put("o", b.original).put("t", b.translated)
        .put("pb", boxJson(b.patchBox)).put("pf", b.patchFile).put("tb", boxJson(b.textBox)).put("bb", boxJson(b.bubble))
        .put("tc", b.textColor).put("hc", b.haloColor)
        .put("fs", b.fit.size.toDouble()).put("lh", b.fit.lineHeight.toDouble()).put("ok", b.fit.fits)
        .put("lines", JSONArray().apply { b.fit.lines.forEach { put(JSONArray().put(it.text).put(it.centerX.toDouble()).put(it.top.toDouble())) } })

    private fun bubbleFromJson(o: JSONObject): RenderedBubble {
        val la = o.getJSONArray("lines")
        val lines = List(la.length()) { i -> la.getJSONArray(i).let { TextFitter.Line(it.getString(0), it.getDouble(1).toFloat(), it.getDouble(2).toFloat()) } }
        return RenderedBubble(
            groupId = o.getInt("id"), original = o.getString("o"), translated = o.getString("t"),
            patchBox = boxOf(o.optJSONArray("pb")), patchFile = o.optString("pf").takeIf { it.isNotEmpty() && it != "null" },
            textBox = boxOf(o.getJSONArray("tb"))!!, bubble = boxOf(o.optJSONArray("bb")),
            fit = TextFitter.Fit(o.getDouble("fs").toFloat(), o.getDouble("lh").toFloat(), lines, o.getBoolean("ok")),
            textColor = o.getInt("tc"), haloColor = o.getInt("hc")
        )
    }
}
