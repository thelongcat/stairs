package com.stairs.habit

import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

data class HabitTask(val id: String = UUID.randomUUID().toString(), val text: String)

fun habitTasks(habit: HabitEntity, level: String): List<HabitTask> {
    val encoded = when (level) { "MINI" -> habit.miniTasksJson; "MORE" -> habit.moreTasksJson; else -> habit.maxTasksJson }
    val legacy = when (level) { "MINI" -> habit.mini; "MORE" -> habit.more; else -> habit.max }
    if (!encoded.isNullOrBlank()) runCatching {
        val array = JSONArray(encoded)
        return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let { HabitTask(it.optString("id"), it.optString("text")) } }.filter { it.text.isNotBlank() }
    }
    if (legacy.isBlank()) return emptyList()
    val id = UUID.nameUUIDFromBytes("${habit.id}:$level:$legacy".toByteArray(StandardCharsets.UTF_8)).toString()
    return listOf(HabitTask(id, legacy))
}

fun habitCondition(habit: HabitEntity, level: String): String = when (level) {
    "MINI" -> habit.miniCondition
    "MORE" -> habit.moreCondition
    else -> habit.maxCondition
}

fun encodeTasks(tasks: List<HabitTask>): String = JSONArray().also { array ->
    tasks.filter { it.text.isNotBlank() }.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text.trim())) }
}.toString()

fun encodeTaskSnapshot(condition: String, tasks: List<HabitTask>): String = JSONObject()
    .put("condition", condition)
    .put("tasks", JSONArray().also { array -> tasks.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text)) } })
    .toString()

data class TaskSnapshot(val condition: String, val tasks: List<HabitTask>)

fun decodeTaskSnapshot(encoded: String, fallbackCondition: String, fallbackTasks: List<HabitTask>): TaskSnapshot {
    if (encoded.isBlank()) return TaskSnapshot(fallbackCondition, fallbackTasks)
    return runCatching {
        val root = JSONObject(encoded)
        val array = root.optJSONArray("tasks") ?: JSONArray()
        TaskSnapshot(root.optString("condition", fallbackCondition), (0 until array.length()).mapNotNull { i ->
            array.optJSONObject(i)?.let { HabitTask(it.optString("id"), it.optString("text")) }
        })
    }.getOrDefault(TaskSnapshot(fallbackCondition, fallbackTasks))
}

fun completedTaskIds(encoded: String): Set<String> = runCatching {
    val array = JSONArray(encoded)
    (0 until array.length()).mapNotNull { i -> array.optString(i).takeIf { it.isNotBlank() } }.toSet()
}.getOrDefault(emptySet())

fun encodeCompletedTaskIds(ids: Set<String>): String = JSONArray().also { array -> ids.forEach { array.put(it) } }.toString()

fun taskRuleSatisfied(tasks: List<HabitTask>, condition: String, checked: Set<String>): Boolean {
    if (tasks.isEmpty()) return false
    return if (condition == "ANY") tasks.any { it.id in checked } else tasks.all { it.id in checked }
}

fun taskSummary(habit: HabitEntity, level: String): String {
    val tasks = habitTasks(habit, level)
    if (tasks.isEmpty()) return "항목 미설정"
    val texts = tasks.joinToString(if (habitCondition(habit, level) == "ANY") " / " else " + ") { it.text }
    return if (habitCondition(habit, level) == "ANY" && tasks.size > 1) "$texts 중 1개 이상" else texts
}
