package com.example.stopper.data

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

data class TriggerStats(
    val blocksToday: Int,
    val blocksThisWeek: Int,
    val totalEvents: Int,
    val hourlyBuckets: IntArray, // 24 Stunden
    val peakWindowLabel: String?,
    val topCategory: TriggerCategory?,
    val recentEvents: List<TriggerEvent>
)

class TriggerLogManager(context: Context) {

    private val logFile = File(context.applicationContext.filesDir, "trigger_log.json")
    private val lock = Any()

    fun appendEvent(category: TriggerCategory, detail: String) {
        synchronized(lock) {
            val events = readEventsInternal().toMutableList()
            events.add(
                TriggerEvent(
                    timestampMs = System.currentTimeMillis(),
                    category = category,
                    detail = detail.take(120)
                )
            )
            val trimmed = if (events.size > MAX_EVENTS) {
                events.takeLast(MAX_EVENTS)
            } else {
                events
            }
            writeEventsInternal(trimmed)
        }
    }

    fun clearLog() {
        synchronized(lock) {
            runCatching { if (logFile.exists()) logFile.delete() }
        }
    }

    fun loadStats(): TriggerStats {
        val events = synchronized(lock) { readEventsInternal() }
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
            recentEvents = events.asReversed().take(50)
        )
    }

    private fun readEventsInternal(): List<TriggerEvent> {
        if (!logFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(logFile.readText(Charsets.UTF_8))
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { TriggerEvent.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeEventsInternal(events: List<TriggerEvent>) {
        runCatching {
            val arr = JSONArray()
            events.forEach { arr.put(it.toJson()) }
            logFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    companion object {
        private const val MAX_EVENTS = 500
    }
}
