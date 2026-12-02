package com.stairs.habit

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

fun scheduleForDate(schedules: List<ScheduleEntity>, date: LocalDate): ScheduleEntity? =
    schedules.filter { it.effectiveFrom <= date.toString() && (it.effectiveUntil == null || date.toString() < it.effectiveUntil) }
        .maxByOrNull { it.effectiveFrom }

fun isScheduled(schedule: ScheduleEntity?, date: LocalDate): Boolean {
    if (schedule == null || date < LocalDate.parse(schedule.effectiveFrom)) return false
    if (schedule.effectiveUntil != null && date >= LocalDate.parse(schedule.effectiveUntil)) return false
    val start = LocalDate.parse(schedule.effectiveFrom)
    val interval = schedule.interval.coerceAtLeast(1)
    return when (schedule.frequency) {
        "DAILY" -> ChronoUnit.DAYS.between(start, date) % interval == 0L
        "WEEKLY", "EVERY_N_WEEKS" -> {
            val startWeek = start.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            val dateWeek = date.with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
            val weeks = ChronoUnit.WEEKS.between(startWeek, dateWeek)
            val days = schedule.weekdays.split(',').mapNotNull { it.toIntOrNull() }.toSet()
            weeks >= 0 && weeks % (if (schedule.frequency == "WEEKLY") 1 else interval) == 0L && date.dayOfWeek.value in days
        }
        "EVERY_N_MONTHS" -> {
            val months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(date))
            if (months < 0 || months % interval != 0L) return false
            when (schedule.monthlyMode) {
                "LAST_DAY" -> date.dayOfMonth == date.lengthOfMonth()
                "NTH_WEEKDAY" -> date.dayOfWeek.value == schedule.weekday && (date.dayOfMonth - 1) / 7 + 1 == schedule.weekdayOrdinal
                else -> date.dayOfMonth == schedule.monthDay.coerceAtMost(date.lengthOfMonth())
            }
        }
        else -> false
    }
}

fun firstDateForNthWeekday(month: YearMonth, ordinal: Int, weekday: Int): LocalDate? {
    val first = month.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(ordinal.coerceIn(1, 5), java.time.DayOfWeek.of(weekday.coerceIn(1, 7))))
    return first.takeIf { YearMonth.from(it) == month }
}
