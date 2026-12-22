package com.example.stopper.data

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class TriggerStats(
    val blocksToday: Int,
    val blocksThisWeek: Int,
    val totalEvents: Int,
    val hourlyBuckets: IntArray, // 24 Stunden
    val peakWindowLabel: String?,
    val topCategory: TriggerCategory?,
    val recentEvents: List<TriggerEvent>
)

/**
 * Lokales Ereignis-Log mit einer Instanz pro Prozess, damit Dienst und Oberfläche sich nicht gegenseitig
 * überschreiben. Die Ereignisse liegen im Speicher, geschrieben wird gebündelt im Hintergrund.
 */
class TriggerLogManager internal constructor(private val logFile: File) {

    private val executor = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "trigger-log").apply { isDaemon = true }
    }
    private val lock = Any()
    private val events: ArrayDeque<TriggerEvent> by lazy { ArrayDeque(readEvents()) }
    private var writeScheduled = false

    fun appendEvent(category: TriggerCategory, detail: String) {
        synchronized(lock) {
            events.addLast(TriggerEvent(System.currentTimeMillis(), category, detail.take(120)))
            while (events.size > MAX_EVENTS) events.removeFirst()
            if (writeScheduled) return
            writeScheduled = true
        }
        executor.schedule(::flush, WRITE_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    fun clearLog() {
        synchronized(lock) { events.clear() }
        executor.execute(::flush)
    }

    internal fun flush() {
        val snapshot = synchronized(lock) {
            writeScheduled = false
            events.toList()
        }
        runCatching {
            val temp = File(logFile.path + ".tmp")
            temp.writeText(JSONArray(snapshot.map { it.toJson() }).toString(), Charsets.UTF_8)
            if (!temp.renameTo(logFile)) temp.copyTo(logFile, overwrite = true)
        }
    }

    fun loadStats(): TriggerStats {
        val events = synchronized(lock) { events.toList() }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val weekAgo = today.minusDays(6)

        var todayCount = 0
        var weekCount = 0
        val hourly = IntArray(24)
        val categoryCounts = mutableMapOf<TriggerCategory, Int>()

        for (ev in events) {
            val zdt = Instant.ofEpochMilli(ev.timestampMs).atZone(zone)
            val date = zdt.toLocalDate()
            if (date == today) todayCount++
            if (!date.isBefore(weekAgo)) weekCount++
            hourly[zdt.hour]++
            categoryCounts[ev.category] = (categoryCounts[ev.category] ?: 0) + 1
        }

        val peakWindowLabel = if (events.size >= 3) {
            var bestStart = 0
            var bestSum = -1
            for (h in 0 until 24) {
                val sum = hourly[h] + hourly[(h + 1) % 24]
                if (sum > bestSum) {
                    bestSum = sum
                    bestStart = h
                }
            }
            val endHour = (bestStart + 2) % 24
            val pct = ((bestSum * 100.0) / events.size).toInt()
            String.format(Locale.ROOT, "%02d:00–%02d:00 Uhr (%d%%)", bestStart, endHour, pct)
        } else {
            null
        }

        val topCat = categoryCounts.maxByOrNull { it.value }?.key

        return TriggerStats(
            blocksToday = todayCount,
            blocksThisWeek = weekCount,
            totalEvents = events.size,
            hourlyBuckets = hourly,
            peakWindowLabel = peakWindowLabel,
            topCategory = topCat,
            recentEvents = events.asReversed().take(100)
        )
    }

    private fun readEvents(): List<TriggerEvent> = runCatching {
        if (!logFile.exists()) return emptyList()
        val arr = JSONArray(logFile.readText(Charsets.UTF_8))
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let(TriggerEvent::fromJson) }
    }.getOrDefault(emptyList())

    companion object {
        private const val MAX_EVENTS = 500
        private const val WRITE_DELAY_MS = 1_000L

        @Volatile
        private var instance: TriggerLogManager? = null

        fun get(context: Context): TriggerLogManager = instance ?: synchronized(this) {
            instance ?: TriggerLogManager(File(context.applicationContext.filesDir, "trigger_log.json"))
                .also { instance = it }
        }
    }
}
