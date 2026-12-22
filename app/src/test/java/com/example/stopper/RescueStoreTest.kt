package com.example.stopper

import com.example.stopper.safety.CrashGuard
import com.example.stopper.safety.RescueStore
import com.example.stopper.safety.RescueStore.Level
import com.example.stopper.safety.RescueStore.Request
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Der Killswitch muss unter allen Umständen erreichbar bleiben. */
class RescueStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class FakeClock(var wall: Long = 1_800_000_000_000L, var elapsed: Long = 500_000L, var boot: Int = 7) :
        RescueStore.Clock {
        override fun wallMs() = wall
        override fun elapsedMs() = elapsed
        override fun bootCount() = boot
    }

    private val clock = FakeClock()
    private lateinit var dir: File
    private lateinit var store: RescueStore
    private val minute = 60_000L

    @Before
    fun setUp() {
        dir = File(folder.root, "rescue")
        store = RescueStore(dir, clock)
    }

    private fun guard(strict: Boolean = true, lockUntil: Long = 0L, delay: Int = 15) =
        store.publishGuard(strict, lockUntil, delay, null, null)

    @Test
    fun `ohne Strikten Modus sofort verfuegbar`() {
        guard(strict = false)
        assertEquals(Level.OPEN, store.level())
        assertEquals(0L, store.requiredDelayMs())
    }

    @Test
    fun `im Strikten Modus nach der Wartezeit bereit`() {
        guard()
        assertEquals(Request.None, store.request())
        store.startRequest()
        assertEquals(Request.Waiting(15 * minute), store.request())
        clock.elapsed += 15 * minute - 1
        assertEquals(Request.Waiting(1), store.request())
        clock.elapsed += 1
        assertTrue(store.request() is Request.Ready)
    }

    @Test
    fun `Hard-Lock braucht immer 60 Minuten`() {
        guard(lockUntil = clock.wall + 86_400_000L, delay = 5)
        assertEquals(Level.HARD_LOCK, store.level())
        store.startRequest()
        clock.elapsed += 59 * minute
        assertTrue(store.request() is Request.Waiting)
        clock.elapsed += minute
        assertTrue(store.request() is Request.Ready)
    }

    @Test
    fun `verstellte Uhr hat keinen Einfluss auf die Wartezeit`() {
        guard()
        store.startRequest()
        clock.wall += 365L * 86_400_000L
        assertTrue(store.request() is Request.Waiting)
        clock.wall -= 800L * 86_400_000L
        clock.elapsed += 15 * minute
        assertTrue(store.request() is Request.Ready)
    }

    @Test
    fun `nach einem Neustart zaehlt die Zeit seit dem Hochfahren`() {
        guard()
        store.startRequest()
        clock.boot += 1
        clock.elapsed = 10_000L
        assertTrue(store.request() is Request.Waiting)
        clock.elapsed = 15 * minute
        assertTrue(store.request() is Request.Ready)
    }

    @Test
    fun `Bereitschaft verfaellt und laesst sich neu starten`() {
        guard()
        store.startRequest()
        clock.elapsed += 15 * minute + RescueStore.READY_WINDOW_MS
        assertEquals(Request.None, store.request())
        store.startRequest()
        assertTrue(store.request() is Request.Waiting)
    }

    @Test
    fun `fehlende oder kaputte Dateien sperren nicht aus`() {
        assertEquals(Level.STRICT, store.level())
        dir.mkdirs()
        File(dir, "guard.properties").writeBytes(byteArrayOf(0, 1, 2, '\\'.code.toByte(), 'u'.code.toByte(), 'x'.code.toByte()))
        assertEquals(Level.STRICT, store.level())
        assertEquals(15 * minute, store.requiredDelayMs())
        store.startRequest()
        clock.elapsed += 15 * minute
        assertTrue(store.request() is Request.Ready)
    }

    @Test
    fun `unsinnige Wartezeit wird begrenzt`() {
        guard(delay = 100_000)
        assertEquals(60 * minute, store.requiredDelayMs())
    }

    @Test
    fun `Notfallcode wird unabhaengig von Schreibweise erkannt`() {
        val code = RescueStore.generateCode()
        val salt = RescueStore.generateSalt()
        store.publishGuard(true, 0L, 15, salt, RescueStore.hashCode(salt, code))
        assertTrue(store.hasCode())
        assertTrue(store.verifyCode(code))
        assertTrue(store.verifyCode(code.lowercase().replace("-", " ")))
        assertFalse(store.verifyCode("AAAA-AAAA-AAAA"))
        assertFalse(store.verifyCode(""))
        assertFalse(File(dir, "guard.properties").readText().contains(code))
    }

    @Test
    fun `ausgeloest bleibt ausgeloest bis zum Zuruecksetzen`() {
        store.markKilled()
        assertTrue(RescueStore(dir, clock).isKilled())
        store.reset()
        assertFalse(store.isKilled())
    }

    @Test
    fun `Pause endet von selbst, auch bei verstellter Uhr`() {
        store.pause(30 * minute)
        assertEquals(30 * minute, store.pauseRemainingMs())
        clock.wall -= 365L * 86_400_000L
        assertEquals(0L, store.pauseRemainingMs())
    }

    @Test
    fun `drei Abstuerze in zehn Minuten loesen die Pause aus`() {
        val guard = CrashGuard(dir, store)
        guard.record(IllegalStateException("eins"), nowMs = clock.wall)
        guard.record(IllegalStateException("zwei"), nowMs = clock.wall + 1)
        assertEquals(0L, store.pauseRemainingMs())
        guard.record(IllegalStateException("drei"), nowMs = clock.wall + 2)
        assertTrue(store.pauseRemainingMs() > 0)
        assertTrue(guard.lastReport()!!.contains("drei"))
    }

    @Test
    fun `seltene Abstuerze pausieren nicht`() {
        val guard = CrashGuard(dir, store)
        repeat(5) { guard.record(IllegalStateException(), nowMs = clock.wall + it * 11 * minute) }
        assertEquals(0L, store.pauseRemainingMs())
    }
}
