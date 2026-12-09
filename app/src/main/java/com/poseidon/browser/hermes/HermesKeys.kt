package com.poseidon.browser.hermes

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Clés de cache Hermès. L'OCR dépend uniquement du contenu de l'image et de l'écriture reconnue ;
 * la traduction dépend en plus de la langue cible, du moteur, du glossaire et des options de rendu.
 * Le contenu (et non l'URL) sert de clé : la même image servie par deux adresses n'est traitée qu'une fois,
 * et une page différente ne peut jamais recevoir la traduction d'une autre.
 */
object HermesKeys {
    fun sha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) { val n = input.read(buf); if (n <= 0) break; md.update(buf, 0, n) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun contentHash(file: File): String = file.inputStream().use { sha256(it) }

    fun ocr(contentHash: String, script: String) = "ocr-${contentHash.take(32)}-$script"

    fun translation(contentHash: String, script: String, source: String, target: String, engine: String,
                    glossaryHash: String, outsideBubbles: Boolean) =
        "tr-${contentHash.take(32)}-$script-$source-$target-$engine-$glossaryHash-${if (outsideBubbles) 1 else 0}"

    /** Nom de fichier sûr (les clés ne contiennent que [a-z0-9-] mais on filtre par précaution). */
    fun fileName(key: String) = key.replace(Regex("[^A-Za-z0-9_.-]"), "_")
}
