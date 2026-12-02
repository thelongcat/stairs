package com.stairs.habit

import android.content.Context
import androidx.room.withTransaction
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

const val MAX_BACKUP_BYTES = 10 * 1024 * 1024

class StairsRepository(private val context: Context) {
    private val db = HabitDatabase.get(context)
    private val dao = db.dao()
    val habits: Flow<List<HabitEntity>> = dao.activeHabits()
    val schedules: Flow<List<ScheduleEntity>> = dao.schedules()
    val logs: Flow<List<DailyLogEntity>> = dao.logs()

    suspend fun migrateLegacyPreferences() = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences("stairs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("room_migration_done", false)) return@withContext
        val oldHabits = JSONArray(prefs.getString("habits", "[]"))
        val oldLogs = JSONArray(prefs.getString("entries", "[]"))
        val today = LocalDate.now().toString()
        val firstLogByHabit = mutableMapOf<Long, String>()
        for (i in 0 until oldLogs.length()) {
            val item = oldLogs.optJSONObject(i) ?: continue
            val id = item.optLong("habit")
            val date = item.optString("date", today)
            val oldDate = firstLogByHabit[id]
            if (oldDate == null || date < oldDate) firstLogByHabit[id] = date
        }
        val idMap = mutableMapOf<Long, String>()
        val newHabits = mutableListOf<HabitEntity>()
        val newSchedules = mutableListOf<ScheduleEntity>()
        for (i in 0 until oldHabits.length()) {
            val item = oldHabits.optJSONObject(i) ?: continue
            val oldId = item.optLong("id", i.toLong())
            val id = "legacy-$oldId"
            idMap[oldId] = id
            val reminder = item.optString("reminder", "").split(":")
            val minute = if (reminder.size == 2) reminder[0].toIntOrNull()?.times(60)?.plus(reminder[1].toIntOrNull() ?: 0) else null
            val createdOn = firstLogByHabit[oldId] ?: today
            newHabits += HabitEntity(id, item.optString("name", "습관"), item.optString("emoji", "🌱"), item.optString("mini", "2분 하기"), item.optString("more", "10분 하기"), item.optString("max", "30분 하기"), minute != null, minute, createdOn)
            newSchedules += ScheduleEntity(habitId = id, effectiveFrom = createdOn, frequency = "DAILY")
        }
        val newLogs = mutableListOf<DailyLogEntity>()
        for (i in 0 until oldLogs.length()) {
            val item = oldLogs.optJSONObject(i) ?: continue
            val id = idMap[item.optLong("habit")] ?: continue
            val date = item.optString("date", today)
            newLogs += DailyLogEntity(id = UUID.nameUUIDFromBytes("$id:$date".toByteArray()).toString(), habitId = id, date = date, level = item.optString("level", "MINI"), note = item.optString("note", ""))
        }
        if (newHabits.isNotEmpty()) db.withTransaction { dao.putHabits(newHabits); dao.putSchedules(newSchedules); dao.putLogs(newLogs) }
        prefs.edit().putBoolean("room_migration_done", true).apply()
        refreshHabitWidget()
    }

    suspend fun saveHabit(habit: HabitEntity, schedule: ScheduleEntity, editing: Boolean) {
        db.withTransaction {
            dao.putHabit(if (editing) habit else habit.copy(sortOrder = dao.nextHabitSortOrder()))
            if (editing) {
                val current = dao.schedulesFor(habit.id).lastOrNull { it.effectiveUntil == null }
                if (current != null) {
                    val effective = LocalDate.parse(schedule.effectiveFrom)
                    dao.closeSchedule(current.id, effective.toString())
                }
            }
            dao.putSchedule(schedule)
        }
        refreshHabitWidget()
    }

    suspend fun moveHabitTo(draggedId: String, targetId: String) {
        if (draggedId == targetId) return
        val ids = dao.allHabits().filterNot { it.archived }.map { it.id }.toMutableList()
        val from = ids.indexOf(draggedId)
        val target = ids.indexOf(targetId)
        if (from < 0 || target < 0) return
        ids.removeAt(from)
        ids.add(target, draggedId)
        db.withTransaction { ids.forEachIndexed { index, id -> dao.updateHabitSortOrder(id, index) } }
        refreshHabitWidget()
    }

    suspend fun saveLog(habitId: String, date: LocalDate, level: String, note: String, completedIds: Set<String>, condition: String, tasks: List<HabitTask>) {
        val old = dao.logFor(habitId, date.toString())
        dao.putLog(DailyLogEntity(
            id = old?.id ?: UUID.randomUUID().toString(), habitId = habitId, date = date.toString(), level = level, note = note,
            completedTasksJson = encodeCompletedTaskIds(completedIds), taskSnapshotJson = encodeTaskSnapshot(condition, tasks),
            createdAt = old?.createdAt ?: System.currentTimeMillis()
        ))
        refreshHabitWidget()
    }

    suspend fun archiveHabit(id: String) { dao.archiveHabit(id); refreshHabitWidget() }

    suspend fun exportJson(): String {
        val root = JSONObject().put("format", "stairs-backup").put("version", 5).put("exportedAt", System.currentTimeMillis())
        root.put("habits", JSONArray().also { a -> dao.allHabits().forEach { h -> a.put(JSONObject().put("id", h.id).put("name", h.name).put("emoji", h.emoji).put("mini", h.mini).put("more", h.more).put("max", h.max).put("reminderEnabled", h.reminderEnabled).put("reminderMinuteOfDay", h.reminderMinuteOfDay).put("createdOn", h.createdOn).put("startDate", h.startDate).put("endDate", h.endDate).put("archived", h.archived).put("miniTasksJson", h.miniTasksJson).put("moreTasksJson", h.moreTasksJson).put("maxTasksJson", h.maxTasksJson).put("miniCondition", h.miniCondition).put("moreCondition", h.moreCondition).put("maxCondition", h.maxCondition).put("accentColorHex", h.accentColorHex).put("sortOrder", h.sortOrder)) } })
        root.put("schedules", JSONArray().also { a -> dao.schedulesForAll().forEach { s -> a.put(JSONObject().put("id", s.id).put("habitId", s.habitId).put("effectiveFrom", s.effectiveFrom).put("effectiveUntil", s.effectiveUntil).put("frequency", s.frequency).put("interval", s.interval).put("weekdays", s.weekdays).put("monthlyMode", s.monthlyMode).put("monthDay", s.monthDay).put("weekdayOrdinal", s.weekdayOrdinal).put("weekday", s.weekday)) } })
        root.put("logs", JSONArray().also { a -> dao.allLogs().forEach { l -> a.put(JSONObject().put("id", l.id).put("habitId", l.habitId).put("date", l.date).put("level", l.level).put("note", l.note).put("completedTasksJson", l.completedTasksJson).put("taskSnapshotJson", l.taskSnapshotJson).put("createdAt", l.createdAt).put("updatedAt", l.updatedAt)) } })
        val json = root.toString(2)
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "백업 파일은 10MB까지 지원합니다." }
        return json
    }

    suspend fun importJson(json: String, merge: Boolean) {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_BACKUP_BYTES) { "백업 파일은 10MB 이하만 가져올 수 있습니다." }
        val root = JSONObject(json)
        require(root.getString("format") == "stairs-backup" && root.getInt("version") in 1..5) { "지원하지 않는 백업 파일입니다." }
        val importedHabits = mutableListOf<HabitEntity>(); val importedSchedules = mutableListOf<ScheduleEntity>(); val importedLogs = mutableListOf<DailyLogEntity>()
        val hs = root.getJSONArray("habits")
        require(hs.length() <= 500) { "백업 파일의 습관 수가 너무 많습니다." }
        for (i in 0 until hs.length()) hs.getJSONObject(i).let { o -> importedHabits += HabitEntity(
            id = o.getString("id"), name = o.getString("name"), emoji = o.optString("emoji", "🌱"), mini = o.optString("mini", ""), more = o.optString("more", ""), max = o.optString("max", ""),
            reminderEnabled = o.optBoolean("reminderEnabled"), reminderMinuteOfDay = if (o.isNull("reminderMinuteOfDay")) null else o.optInt("reminderMinuteOfDay"), createdOn = o.getString("createdOn"), startDate = o.optString("startDate", o.getString("createdOn")), endDate = if (o.isNull("endDate")) null else o.optString("endDate"), archived = o.optBoolean("archived"),
            miniTasksJson = o.optString("miniTasksJson").takeIf { it.isNotBlank() && it != "null" }, moreTasksJson = o.optString("moreTasksJson").takeIf { it.isNotBlank() && it != "null" }, maxTasksJson = o.optString("maxTasksJson").takeIf { it.isNotBlank() && it != "null" },
            miniCondition = o.optString("miniCondition", "ALL"), moreCondition = o.optString("moreCondition", "ALL"), maxCondition = o.optString("maxCondition", "ALL"), accentColorHex = o.optString("accentColorHex", "#3478F6"), sortOrder = o.optInt("sortOrder", i)
        ) }
        val ss = root.getJSONArray("schedules")
        require(ss.length() <= 10_000) { "백업 파일의 반복 규칙이 너무 많습니다." }
        for (i in 0 until ss.length()) ss.getJSONObject(i).let { o -> importedSchedules += ScheduleEntity(o.getString("id"), o.getString("habitId"), o.getString("effectiveFrom"), if (o.isNull("effectiveUntil")) null else o.getString("effectiveUntil"), o.getString("frequency"), o.optInt("interval", 1), o.optString("weekdays", ""), o.optString("monthlyMode", "DAY_OF_MONTH"), o.optInt("monthDay", 1), o.optInt("weekdayOrdinal", 1), o.optInt("weekday", 6)) }
        val ls = root.getJSONArray("logs")
        require(ls.length() <= 100_000) { "백업 파일의 기록 수가 너무 많습니다." }
        for (i in 0 until ls.length()) ls.getJSONObject(i).let { o -> importedLogs += DailyLogEntity(
            id = o.getString("id"), habitId = o.getString("habitId"), date = o.getString("date"), level = o.getString("level"), note = o.optString("note", ""),
            completedTasksJson = o.optString("completedTasksJson", "[]"), taskSnapshotJson = o.optString("taskSnapshotJson", ""), createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt")
        ) }
        val habitIds = importedHabits.map { it.id }
        require(habitIds.distinct().size == habitIds.size && habitIds.all { it.isNotBlank() && it.length <= 100 }) { "백업 파일의 습관 ID가 올바르지 않습니다." }
        require(importedHabits.all { habit -> runCatching {
            require(habit.name.isNotBlank() && habit.name.length <= 100 && habit.emoji.length <= 32 && habit.sortOrder >= 0)
            require(habit.mini.length <= 2_000 && habit.more.length <= 2_000 && habit.max.length <= 2_000)
            LocalDate.parse(habit.createdOn)
            val start = LocalDate.parse(habit.startDate)
            habit.endDate?.let { require(!LocalDate.parse(it).isBefore(start)) }
            require(habit.reminderMinuteOfDay == null || habit.reminderMinuteOfDay in 0..1439)
            require(habit.miniCondition in setOf("ALL", "ANY") && habit.moreCondition in setOf("ALL", "ANY") && habit.maxCondition in setOf("ALL", "ANY"))
            android.graphics.Color.parseColor(habit.accentColorHex)
            validateTaskList(habit.miniTasksJson); validateTaskList(habit.moreTasksJson); validateTaskList(habit.maxTasksJson)
        }.isSuccess }) { "백업 파일의 습관 정보가 올바르지 않습니다." }
        require(importedSchedules.all { schedule -> runCatching {
            require(schedule.habitId in habitIds && schedule.id.isNotBlank() && schedule.id.length <= 100)
            val from = LocalDate.parse(schedule.effectiveFrom)
            schedule.effectiveUntil?.let { require(LocalDate.parse(it).isAfter(from)) }
            require(schedule.frequency in setOf("DAILY", "WEEKLY", "EVERY_N_WEEKS", "EVERY_N_MONTHS"))
            require(schedule.interval in 1..120)
            val weekdays = schedule.weekdays.split(',').mapNotNull { it.toIntOrNull() }
            require(weekdays.all { it in 1..7 } && weekdays.distinct().size == weekdays.size)
            if (schedule.frequency == "WEEKLY" || schedule.frequency == "EVERY_N_WEEKS") require(weekdays.isNotEmpty())
            if (schedule.frequency == "EVERY_N_MONTHS") when (schedule.monthlyMode) {
                "DAY_OF_MONTH" -> require(schedule.monthDay in 1..31)
                "LAST_DAY" -> Unit
                "NTH_WEEKDAY" -> require(schedule.weekdayOrdinal in 1..5 && schedule.weekday in 1..7)
                else -> error("invalid monthly mode")
            }
        }.isSuccess }) { "백업 파일의 반복 규칙이 올바르지 않습니다." }
        require(importedLogs.all { log -> runCatching {
            require(log.habitId in habitIds && log.level in setOf("MINI", "MORE", "MAX", "SKIP"))
            require(log.id.isNotBlank() && log.id.length <= 100 && log.note.length <= 10_000)
            LocalDate.parse(log.date)
            val completed = JSONArray(log.completedTasksJson)
            require(completed.length() <= 200)
            require(log.taskSnapshotJson.isBlank() || validateTaskSnapshot(log.taskSnapshotJson))
        }.isSuccess }) { "백업 파일의 기록 정보가 올바르지 않습니다." }
        require(importedSchedules.map { it.id }.distinct().size == importedSchedules.size) { "백업 파일에 중복된 반복 규칙이 있습니다." }
        require(importedLogs.map { it.id }.distinct().size == importedLogs.size) { "백업 파일에 중복된 기록 ID가 있습니다." }
        require(importedLogs.map { "${it.habitId}:${it.date}" }.distinct().size == importedLogs.size) { "백업 파일에 같은 날짜의 중복 기록이 있습니다." }
        db.withTransaction {
            if (!merge) dao.replaceAll(importedHabits, importedSchedules, importedLogs)
            else {
                dao.putHabits(importedHabits)
                if (importedHabits.isNotEmpty()) dao.clearSchedulesFor(importedHabits.map { it.id })
                dao.putSchedules(importedSchedules)
                dao.putLogs(importedLogs)
            }
        }
        refreshHabitWidget()
    }

    private suspend fun refreshHabitWidget() {
        runCatching { HabitCalendarWidget.updateAll(context) }
    }
}

private fun validateTaskList(encoded: String?) {
    if (encoded.isNullOrBlank()) return
    val tasks = JSONArray(encoded)
    require(tasks.length() <= 100)
    for (i in 0 until tasks.length()) {
        val task = tasks.optJSONObject(i) ?: error("invalid task")
        require(task.optString("id").length in 1..100)
        require(task.optString("text").isNotBlank() && task.optString("text").length <= 1_000)
    }
}

private fun validateTaskSnapshot(encoded: String): Boolean {
    val root = JSONObject(encoded)
    require(root.optString("condition") in setOf("ALL", "ANY"))
    val tasks = root.optJSONArray("tasks") ?: error("missing tasks")
    require(tasks.length() <= 100)
    for (i in 0 until tasks.length()) {
        val task = tasks.optJSONObject(i) ?: error("invalid task")
        require(task.optString("id").length in 1..100)
        require(task.optString("text").length <= 1_000)
    }
    return true
}

private suspend fun HabitDao.schedulesForAll(): List<ScheduleEntity> {
    // Kept as an extension so all backup reads remain behind the repository API.
    return allSchedules()
}
