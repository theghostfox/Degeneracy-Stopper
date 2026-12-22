package com.example.stopper.safety

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Properties

/**
 * Dateibasierter Zustand des Killswitch.
 *
 * Absichtlich unabhängig von SharedPreferences, Compose und dem Hauptprozess: Der Killswitch läuft im
 * eigenen Prozess (`:rescue`) und muss auch dann funktionieren, wenn der Rest der App abstürzt oder
 * ihre Einstellungen beschädigt sind. Jede Datei wird bei jedem Zugriff frisch gelesen.
 */
class RescueStore(private val dir: File, private val clock: Clock) {

    interface Clock {
        fun wallMs(): Long
        fun elapsedMs(): Long
        fun bootCount(): Int
    }

    enum class Level { OPEN, STRICT, HARD_LOCK }

    sealed interface Request {
        data object None : Request
        data class Waiting(val remainingMs: Long) : Request
        data class Ready(val expiresInMs: Long) : Request
    }

    private val guardFile get() = File(dir, "guard.properties")
    private val requestFile get() = File(dir, "request.properties")
    private val killFile get() = File(dir, "killed")
    private val pauseFile get() = File(dir, "pause.properties")

    // --- Schutzstufe (schreibt nur der Hauptprozess) ---

    fun publishGuard(strict: Boolean, lockUntilMs: Long, delayMinutes: Int, codeSalt: String?, codeHash: String?) {
        write(guardFile) {
            setProperty(STRICT, strict.toString())
            setProperty(LOCK_UNTIL, lockUntilMs.toString())
            setProperty(DELAY_MINUTES, delayMinutes.toString())
            if (codeSalt != null && codeHash != null) {
                setProperty(CODE_SALT, codeSalt)
                setProperty(CODE_HASH, codeHash)
            }
        }
    }

    /** Fehlt die Datei oder ist sie defekt, gilt „strikt“: gesichert, aber weiterhin erreichbar. */
    fun level(): Level {
        val guard = read(guardFile) ?: return Level.STRICT
        val lockUntil = guard.getProperty(LOCK_UNTIL)?.toLongOrNull() ?: 0L
        return when {
            clock.wallMs() < lockUntil -> Level.HARD_LOCK
            guard.getProperty(STRICT) == "false" -> Level.OPEN
            else -> Level.STRICT
        }
    }

    fun requiredDelayMs(): Long = when (level()) {
        Level.OPEN -> 0L
        Level.STRICT -> minutesToMs(
            read(guardFile)?.getProperty(DELAY_MINUTES)?.toIntOrNull()
                ?.coerceIn(MIN_DELAY_MINUTES, MAX_DELAY_MINUTES) ?: DEFAULT_DELAY_MINUTES
        )
        Level.HARD_LOCK -> minutesToMs(MAX_DELAY_MINUTES)
    }

    fun hasCode(): Boolean = read(guardFile)?.getProperty(CODE_HASH) != null

    fun verifyCode(input: String): Boolean {
        val guard = read(guardFile) ?: return false
        val salt = guard.getProperty(CODE_SALT) ?: return false
        val expected = guard.getProperty(CODE_HASH) ?: return false
        return MessageDigest.isEqual(expected.toByteArray(), hashCode(salt, input).toByteArray())
    }

    // --- Wartezeit ---

    fun startRequest() {
        write(requestFile) {
            setProperty(STARTED_ELAPSED, clock.elapsedMs().toString())
            setProperty(BOOT_COUNT, clock.bootCount().toString())
        }
    }

    fun cancelRequest() {
        requestFile.delete()
    }

    /**
     * Misst nur mit der monotonen Uhr, damit weder eine falsch gehende noch eine verstellte Uhrzeit
     * den Killswitch blockiert oder abkürzt. Nach einem Neustart zählt die Zeit seit dem Hochfahren.
     */
    fun request(): Request {
        val stored = read(requestFile) ?: return Request.None
        val startedAt = stored.getProperty(STARTED_ELAPSED)?.toLongOrNull() ?: return Request.None
        val now = clock.elapsedMs()
        val sameBoot = stored.getProperty(BOOT_COUNT)?.toIntOrNull() == clock.bootCount() && now >= startedAt
        val waited = if (sameBoot) now - startedAt else now

        val remaining = requiredDelayMs() - waited
        if (remaining > 0) return Request.Waiting(remaining)
        val expiresIn = READY_WINDOW_MS + remaining
        if (expiresIn <= 0) {
            cancelRequest()
            return Request.None
        }
        return Request.Ready(expiresIn)
    }

    // --- Ausgelöst / Sicherheitspause ---

    fun markKilled() {
        dir.mkdirs()
        runCatching { killFile.writeText(clock.wallMs().toString()) }
    }

    fun isKilled(): Boolean = killFile.exists()

    /** Pausiert den Dienst automatisch, z. B. nach wiederholten Abstürzen. */
    fun pause(durationMs: Long) {
        write(pauseFile) { setProperty(PAUSED_UNTIL, (clock.wallMs() + durationMs).toString()) }
    }

    fun pauseRemainingMs(): Long {
        val until = read(pauseFile)?.getProperty(PAUSED_UNTIL)?.toLongOrNull() ?: return 0L
        val remaining = until - clock.wallMs()
        return if (remaining in 1..MAX_PAUSE_MS) remaining else 0L
    }

    fun clearPause() {
        pauseFile.delete()
    }

    /** Setzt den Killswitch zurück, damit der Schutz wieder eingeschaltet werden kann. */
    fun reset() {
        killFile.delete()
        requestFile.delete()
        pauseFile.delete()
    }

    private fun read(file: File): Properties? = runCatching {
        if (!file.exists()) return null
        Properties().apply { file.inputStream().use { load(it) } }
    }.getOrNull()

    private fun write(file: File, fill: Properties.() -> Unit) {
        runCatching {
            dir.mkdirs()
            val temp = File(dir, "${file.name}.tmp")
            temp.outputStream().use { out ->
                Properties().apply(fill).store(out, null)
                out.fd.sync()
            }
            // rename() ersetzt die Zieldatei atomar: Es gibt nie einen halb geschriebenen Stand.
            if (!temp.renameTo(file)) temp.copyTo(file, overwrite = true)
        }
    }

    companion object {
        const val MIN_DELAY_MINUTES = 5
        const val DEFAULT_DELAY_MINUTES = 15
        const val MAX_DELAY_MINUTES = 60
        const val READY_WINDOW_MS = 2 * 60 * 60_000L
        const val MAX_PAUSE_MS = 6 * 60 * 60_000L

        private const val STRICT = "strict"
        private const val LOCK_UNTIL = "lockUntilMs"
        private const val DELAY_MINUTES = "delayMinutes"
        private const val CODE_SALT = "codeSalt"
        private const val CODE_HASH = "codeHash"
        private const val STARTED_ELAPSED = "startedElapsedMs"
        private const val BOOT_COUNT = "bootCount"
        private const val PAUSED_UNTIL = "pausedUntilMs"

        /** Ohne leicht verwechselbare Zeichen (0/O, 1/I/L). */
        private const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        fun get(context: Context): RescueStore {
            val app = context.applicationContext
            return RescueStore(File(app.filesDir, "rescue"), SystemClockSource(app))
        }

        fun generateCode(): String {
            val random = SecureRandom()
            return (1..12).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }
                .chunked(4).joinToString("-") { it.joinToString("") }
        }

        fun generateSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()

        fun hashCode(salt: String, code: String): String {
            val normalized = code.uppercase().filter { it.isLetterOrDigit() }
            return MessageDigest.getInstance("SHA-256").digest("$salt:$normalized".toByteArray()).toHex()
        }

        private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
        private fun minutesToMs(minutes: Int) = minutes * 60_000L
    }

    private class SystemClockSource(private val context: Context) : Clock {
        override fun wallMs() = System.currentTimeMillis()
        override fun elapsedMs() = SystemClock.elapsedRealtime()
        override fun bootCount() = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT)
        }.getOrDefault(-1)
    }
}
