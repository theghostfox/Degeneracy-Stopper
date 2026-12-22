package com.example.stopper

import com.example.stopper.data.BackupManager
import com.example.stopper.data.StopperPrefs
import com.example.stopper.safety.RescueStore
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StopperPrefsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val raw = FakeSharedPreferences()
    private lateinit var store: RescueStore
    private lateinit var prefs: StopperPrefs

    @Before
    fun setUp() {
        store = RescueStore(folder.root, object : RescueStore.Clock {
            override fun wallMs() = System.currentTimeMillis()
            override fun elapsedMs() = System.nanoTime() / 1_000_000
            override fun bootCount() = 1
        })
        prefs = StopperPrefs(raw, folder.root, store)
    }

    @Test
    fun `Hard-Lock ist auf 30 Tage begrenzt und nie kuerzbar`() {
        prefs.extendLockUntil(System.currentTimeMillis() + 400L * 86_400_000L)
        assertTrue(prefs.lockUntilEpochMs <= System.currentTimeMillis() + StopperPrefs.MAX_LOCK_MS)
        assertTrue(prefs.isStrictModeEnabled)
        assertFalse(prefs.extendLockUntil(System.currentTimeMillis() + 1_000L))
        assertEquals(RescueStore.Level.HARD_LOCK, store.level())
    }

    @Test
    fun `alter Hard-Lock weit in der Zukunft wird gekuerzt`() {
        raw.edit().putLong("lock_until_ms", System.currentTimeMillis() + 3650L * 86_400_000L).commit()
        assertTrue(prefs.lockUntilEpochMs <= System.currentTimeMillis() + StopperPrefs.MAX_LOCK_MS)
    }

    @Test
    fun `disarm hebt alle Sperren auf und behaelt Regeln`() {
        prefs.addCustomDomain("bad.com")
        prefs.extendLockUntil(System.currentTimeMillis() + 86_400_000L)
        assertFalse(prefs.canRelaxRestrictions())
        prefs.disarm()
        assertTrue(prefs.canRelaxRestrictions())
        assertFalse(prefs.isDateLocked())
        assertEquals(setOf("bad.com"), prefs.getCustomDomains())
        assertEquals(RescueStore.Level.OPEN, store.level())
    }

    @Test
    fun `PIN aus v2 funktioniert weiter und wird umgestellt`() {
        val legacy = MessageDigest.getInstance("SHA-256").digest("1234".toByteArray()).joinToString("") { "%02x".format(it) }
        raw.edit().putString("pin_hash", legacy).commit()
        assertFalse(prefs.verifyPin("9999"))
        assertTrue(prefs.verifyPin("1234"))
        assertTrue(raw.getString("pin_hash", "")!!.contains(':'))
        assertTrue(prefs.verifyPin("1234"))
    }

    @Test
    fun `fuenf falsche PINs bremsen aus, sperren aber nicht dauerhaft`() {
        prefs.setPin("1234")
        repeat(5) { assertFalse(prefs.verifyPin("0000")) }
        assertTrue(prefs.pinBlockedSeconds() in 1..60)
        assertFalse(prefs.verifyPin("1234"))
        raw.edit().putLong("pin_blocked_until", System.currentTimeMillis() + 86_400_000L).commit()
        assertTrue(prefs.verifyPin("1234"))
    }

    @Test
    fun `Backup laesst sich exportieren und wieder einlesen`() {
        prefs.addCustomDomain("bad.com")
        prefs.addCustomKeyword("wort")
        val json = BackupManager.createJson(prefs)
        raw.edit().clear().commit()
        prefs.applyBackup(BackupManager.parseJson(json, "own", setOf("launcher")), replaceExisting = true)
        assertEquals(setOf("bad.com"), prefs.getCustomDomains())
        assertEquals(setOf("wort"), prefs.getCustomKeywords())
    }

    @Test
    fun `Import lockert im Strikten Modus nichts und sperrt keine System-Apps`() {
        prefs.isStrictModeEnabled = true
        val json = """{"apps":["launcher","com.x"],"whitelist":["bad.com"],
            "settings":{"enablePornBuiltin":false,"blockTikTok":true,"overlayCooldownSeconds":3}}"""
        prefs.applyBackup(BackupManager.parseJson(json, "own", setOf("launcher")), replaceExisting = true)
        assertEquals(setOf("com.x"), prefs.getCustomApps())
        assertTrue(prefs.getWhitelistDomains().isEmpty())
        assertTrue(prefs.enablePornBuiltin)
        assertTrue(prefs.blockTikTok)
        assertEquals(8, prefs.overlayCooldownSeconds)
    }
}
