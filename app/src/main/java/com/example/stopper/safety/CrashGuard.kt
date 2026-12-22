package com.example.stopper.safety

import android.content.Context
import android.os.Build
import java.io.File
import java.time.LocalDateTime

/**
 * Automatische Notbremse: Stürzt die App mehrfach kurz hintereinander ab, pausiert der Dienst, statt
 * das Handy in einer Absturzschleife zu halten. Der letzte Fehlerbericht bleibt lokal auf dem Gerät.
 */
class CrashGuard(private val dir: File, private val store: RescueStore) {

    private val historyFile get() = File(dir, "crash_times")
    private val reportFile get() = File(dir, "last_crash.txt")

    fun install() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { record(error) }
            previous?.uncaughtException(thread, error)
        }
    }

    @Synchronized
    fun record(error: Throwable, nowMs: Long = System.currentTimeMillis()) {
        saveReport(error)
        val recent = readHistory().filter { nowMs - it in 0..WINDOW_MS } + nowMs
        if (recent.size >= MAX_CRASHES) {
            store.pause(PAUSE_MS)
            historyFile.delete()
        } else {
            historyFile.writeText(recent.joinToString("\n"))
        }
    }

    /** Speichert nur den Bericht, z. B. für abgefangene Fehler ohne Absturz. */
    fun saveReport(error: Throwable) {
        dir.mkdirs()
        reportFile.writeText(
            "${LocalDateTime.now()}\nAndroid ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n\n" +
                error.stackTraceToString().take(MAX_REPORT_CHARS)
        )
    }

    fun lastReport(): String? = runCatching { reportFile.takeIf { it.exists() }?.readText() }.getOrNull()

    fun clearReport() {
        reportFile.delete()
    }

    private fun readHistory(): List<Long> =
        runCatching { historyFile.readLines().mapNotNull { it.toLongOrNull() } }.getOrDefault(emptyList())

    companion object {
        const val MAX_CRASHES = 3
        const val WINDOW_MS = 10 * 60_000L
        const val PAUSE_MS = 30 * 60_000L
        private const val MAX_REPORT_CHARS = 8_000

        fun get(context: Context): CrashGuard {
            val app = context.applicationContext
            return CrashGuard(File(app.filesDir, "rescue"), RescueStore.get(app))
        }
    }
}
