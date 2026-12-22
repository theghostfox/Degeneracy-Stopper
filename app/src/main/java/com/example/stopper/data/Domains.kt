package com.example.stopper.data

import java.net.IDN
import java.util.Locale

/** Reine Domain-Logik ohne Android-Abhängigkeiten (per Unit-Test abgedeckt). */
object Domains {

    private val DOMAIN_IN_TEXT = Regex(
        "(?<![a-z0-9@.-])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,61}[a-z0-9](?![a-z0-9-])"
    )

    private val IGNORED_HOSTS = setOf(
        "localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "127.0.0.1"
    )

    /** Macht aus einer Eingabe wie `https://www.Beispiel.de:443/pfad` die Domain `beispiel.de`, sonst null. */
    fun normalize(rawText: String): String? {
        var text = rawText.trim()
        if (text.length !in 3..2048 || text.any { it.isWhitespace() }) return null

        val scheme = text.indexOf("://")
        if (scheme >= 0) text = text.substring(scheme + 3)
        // Ohne Schema ist "name@example.com" eine E-Mail-Adresse und keine Website.
        else if (text.substringBefore('/').contains('@')) return null
        text = text.substringBefore('/').substringBefore('?').substringBefore('#')
        text = text.substringAfterLast('@').substringBefore(':')
        text = text.trimEnd('.')

        val host = runCatching { IDN.toASCII(text, IDN.ALLOW_UNASSIGNED) }.getOrNull()
            ?.lowercase(Locale.ROOT)
            ?.removePrefix("www.")
            ?: return null
        return host.takeIf { isValidHost(it) }
    }

    private fun isValidHost(host: String): Boolean {
        if (host.length !in 3..253 || host in IGNORED_HOSTS) return false
        val labels = host.split('.')
        if (labels.size < 2) return false
        val validLabels = labels.all { label ->
            label.length in 1..63 && !label.startsWith('-') && !label.endsWith('-') &&
                label.all { it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' }
        }
        val tld = labels.last()
        return validLabels && tld.length >= 2 && tld.any { it in 'a'..'z' }
    }

    /** Findet alle Domains in einem Text; eine reine URL liefert genau ihren Host. */
    fun extractAll(rawText: String): List<String> {
        if (rawText.length < 4 || !rawText.contains('.')) return emptyList()
        normalize(rawText)?.let { return listOf(it) }
        return DOMAIN_IN_TEXT.findAll(rawText.lowercase(Locale.ROOT))
            .map { it.value.removePrefix("www.") }
            .filter { isValidHost(it) }
            .distinct()
            .toList()
    }

    /** Prüft `a.b.example.com`, dann `b.example.com`, dann `example.com`. */
    inline fun anySuffix(domain: String, matches: (String) -> Boolean): Boolean {
        var candidate = domain
        while (candidate.contains('.')) {
            if (matches(candidate)) return true
            candidate = candidate.substring(candidate.indexOf('.') + 1)
        }
        return false
    }

    /**
     * Liest eine Zeile aus Hosts-Dateien (`0.0.0.0 a.de b.de`), reinen Domainlisten oder einfachen
     * Adblock-Regeln (`||a.de^`). Kosmetik- und Ausnahmeregeln werden bewusst ignoriert.
     */
    fun parseListLine(rawLine: String, onDomain: (String) -> Unit) {
        if (rawLine.length > MAX_LINE_LENGTH) return
        val line = rawLine.substringBefore('#').trim()
        if (line.isEmpty() || line.startsWith("!") || line.startsWith("[") || line.startsWith("@@")) return

        if (line.startsWith("||")) {
            val end = line.indexOf('^')
            // Regeln mit Pfad oder Optionen gelten nicht für die ganze Domain.
            if (end == line.lastIndex) addWholeDomain(line.substring(2, end), onDomain)
            return
        }

        val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
        val hosts = if (parts.size > 1 && isIpAddress(parts[0])) parts.drop(1) else parts.take(1)
        hosts.forEach { host -> addWholeDomain(host, onDomain) }
    }

    /** Einträge mit Pfad überspringen, sonst würde `youtube.com/kanal` ganz YouTube sperren. */
    private fun addWholeDomain(entry: String, onDomain: (String) -> Unit) {
        if (entry.substringAfter("://").trimEnd('/').contains('/')) return
        normalize(entry)?.let(onDomain)
    }

    private fun isIpAddress(text: String): Boolean =
        text.contains(':') || text.all { it.isDigit() || it == '.' }

    private const val MAX_LINE_LENGTH = 2048
}

/**
 * Speichersparende, unveränderliche Domain-Menge: 8 Byte pro Eintrag statt rund 100 Byte in einem
 * `HashSet<String>`. Bei 200.000 Domains sind das ca. 1,6 MB. Eine zufällige 64-Bit-Kollision ist
 * praktisch ausgeschlossen.
 */
class DomainIndex private constructor(private val hashes: LongArray) {

    val size: Int get() = hashes.size

    operator fun contains(domain: String): Boolean = hashes.binarySearch(hash(domain)) >= 0

    class Builder {
        private var buffer = LongArray(1024)
        private var count = 0

        fun add(domain: String) {
            if (count == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
            buffer[count++] = hash(domain)
        }

        fun build(): DomainIndex {
            buffer.sort(0, count)
            var unique = 0
            for (i in 0 until count) {
                if (i == 0 || buffer[i] != buffer[unique - 1]) buffer[unique++] = buffer[i]
            }
            return DomainIndex(buffer.copyOf(unique))
        }
    }

    companion object {
        val EMPTY = DomainIndex(LongArray(0))

        /** FNV-1a (64 Bit) mit abschließender Durchmischung. */
        private fun hash(text: String): Long {
            var h = -0x340d631b7bdddcdbL
            for (c in text) {
                h = h xor c.code.toLong()
                h *= 0x100000001b3L
            }
            h = h xor (h ushr 33)
            h *= -0xae502812aa7333L
            return h xor (h ushr 33)
        }
    }
}
