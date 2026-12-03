package com.example.stopper.data

import java.time.LocalDate
import java.time.LocalTime

class ScheduleManager(private val prefs: StopperPrefs) {

    @Volatile
    private var cachedRules: List<ScheduleRule> = emptyList()

    init {
        refreshRules()
    }

    fun refreshRules() {
        cachedRules = prefs.getSchedules()
    }

    fun getActiveRulesNow(
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): List<ScheduleRule> {
        return cachedRules.filter { it.isActiveAt(date, time) }
    }

    fun findBlockingRuleForApp(
        packageName: String,
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): ScheduleRule? {
        return cachedRules.firstOrNull { rule ->
            rule.isActiveAt(date, time) && packageName in rule.allPackages
        }
    }

    fun findBlockingRuleForDomain(
        domain: String,
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): ScheduleRule? {
        return cachedRules.firstOrNull { rule ->
            rule.isActiveAt(date, time) && rule.matchesDomain(domain)
        }
    }
}
