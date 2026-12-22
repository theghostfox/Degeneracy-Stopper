package com.example.stopper

import com.example.stopper.data.DomainIndex
import com.example.stopper.data.Domains
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainsTest {

    @Test
    fun `normalisiert URLs auf die Domain`() {
        assertEquals("example.com", Domains.normalize("https://www.Example.com:8080/pfad?x=1#a"))
        assertEquals("example.com", Domains.normalize("example.com"))
        assertEquals("example.com", Domains.normalize(" example.com. "))
        assertEquals("example.com", Domains.normalize("https://nutzer@example.com/"))
        assertEquals("xn--mller-kva.de", Domains.normalize("müller.de"))
    }

    @Test
    fun `lehnt ungueltige Eingaben ab`() {
        listOf("", "abc", "a b.de", "localhost", "127.0.0.1", "1.234", ".de", "a..de", "ich@example.com", "…")
            .forEach { assertNull(it, Domains.normalize(it)) }
    }

    @Test
    fun `findet Domains im Fliesstext aber keine E-Mail-Adressen`() {
        assertEquals(listOf("stake.com", "bet365.de"), Domains.extractAll("Schau auf stake.com oder www.bet365.de!"))
        assertEquals(emptyList<String>(), Domains.extractAll("Schreib an info@mail.stake.com bitte"))
        assertEquals(emptyList<String>(), Domains.extractAll("Kein Link. Nur Text."))
    }

    @Test
    fun `liest Hosts-, Domain- und Adblock-Zeilen`() {
        fun parse(line: String) = buildList { Domains.parseListLine(line) { add(it) } }
        assertEquals(listOf("a.de", "b.de"), parse("0.0.0.0 a.de\tb.de # Kommentar"))
        assertEquals(listOf("a.de"), parse("::1 a.de"))
        assertEquals(listOf("a.de"), parse("a.de"))
        assertEquals(listOf("a.de"), parse("https://a.de/"))
        assertEquals(listOf("a.de"), parse("||a.de^"))
        listOf("# nur Kommentar", "! Titel", "@@||a.de^", "||a.de^\$third-party", "||a.de/pfad^", "a.de/pfad", "127.0.0.1 localhost", "")
            .forEach { assertEquals(it, emptyList<String>(), parse(it)) }
    }

    @Test
    fun `Index findet alle Eintraege und nur diese`() {
        val builder = DomainIndex.Builder()
        repeat(150_000) { builder.add("domain$it.example") }
        repeat(1_000) { builder.add("domain$it.example") }
        val index = builder.build()
        assertEquals(150_000, index.size)
        assertTrue((0 until 150_000).all { "domain$it.example" in index })
        assertFalse((0 until 150_000).any { "anders$it.example" in index })
    }
}
