package com.stairs.habit

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val SelectedHabitKey = stringPreferencesKey("selected_habit_id")
private val HabitIdParam = ActionParameters.Key<String>("habit_id")
private val RecordHabitParam = ActionParameters.Key<String>("recordHabitId")
private val RecordDateParam = ActionParameters.Key<String>("recordDate")

class StairsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitCalendarWidget
}

object HabitCalendarWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val dao = HabitDatabase.get(context).dao()
        val habits = dao.allHabits().filterNot { it.archived }
        val prefsBeforeContent = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        val selectedHabit = habits.firstOrNull { it.id == prefsBeforeContent[SelectedHabitKey] } ?: habits.firstOrNull()
        val selectedLogs = selectedHabit?.let { habit ->
            val range = widgetVisibleDateRange(habit, LocalDate.now())
            dao.logsForHabitInRange(habit.id, range.first.toString(), range.second.toString())
        }.orEmpty()
        provideContent {
            val prefs = currentState<Preferences>()
            val selectedId = prefs[SelectedHabitKey]
            val habit = habits.firstOrNull { it.id == selectedId } ?: habits.firstOrNull()
            if (habit == null) EmptyWidget() else {
                val logs = if (habit.id == selectedHabit?.id) selectedLogs else emptyList()
                HabitWidgetContent(habits, habit, logs)
            }
        }
    }
}

private fun widgetVisibleDateRange(habit: HabitEntity, today: LocalDate): Pair<LocalDate, LocalDate> {
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrElse { today }
    val end = habit.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val duration = end?.let { ChronoUnit.DAYS.between(start, it) + 1 }
    if (duration != null && duration < 30) return start to end
    val monthStart = YearMonth.from(today).atDay(1)
    val gridStart = monthStart.minusDays((monthStart.dayOfWeek.value % 7).toLong())
    return gridStart to gridStart.plusDays(41)
}

class SelectWidgetHabit : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[HabitIdParam] ?: return
        updateAppWidgetState(context, glanceId) { it[SelectedHabitKey] = id }
        HabitCalendarWidget.update(context, glanceId)
    }
}

private fun gp(color: Color) = ColorProvider(color)
private fun widgetAccent(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color(0xFF3478F6))
private fun widgetLevelColor(habit: HabitEntity, level: String): Color {
    if (level == "MAX") return Color.White
    val base = widgetAccent(habit.accentColorHex)
    val amount = when (level) { "MORE" -> .78f; "MINI" -> .60f; "SKIP" -> .42f; else -> return Color.Transparent }
    return Color(base.red * (1f - amount) + amount, base.green * (1f - amount) + amount, base.blue * (1f - amount) + amount, 1f)
}

@Composable
private fun EmptyWidget() {
    Box(GlanceModifier.fillMaxSize().background(gp(Color(0xFF171A22))).padding(16.dp), contentAlignment = Alignment.Center) {
        Text("Stairs\n앱에서 습관을 추가하세요", style = TextStyle(color = gp(Color.White), fontSize = 14.sp))
    }
}

@Composable
private fun HabitWidgetContent(habits: List<HabitEntity>, habit: HabitEntity, logs: List<DailyLogEntity>) {
    val logByDate = logs.associateBy { it.date }
    val today = LocalDate.now()
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrElse { today }
    val end = habit.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val duration = end?.let { ChronoUnit.DAYS.between(start, it) + 1 }
    val shortPeriod = duration != null && duration < 30
    val displayMonth = YearMonth.from(today)
    val days = if (shortPeriod) {
        val last = end ?: today
        generateSequence(start) { d -> if (d.isBefore(last)) d.plusDays(1) else null }.toList()
    } else {
        val first = displayMonth.atDay(1)
        val count = ((first.dayOfWeek.value % 7) + displayMonth.lengthOfMonth() + 6) / 7 * 7
        (0 until count).map { first.minusDays((first.dayOfWeek.value % 7).toLong()).plusDays(it.toLong()) }
    }
    Column(GlanceModifier.fillMaxSize().background(gp(Color(0xFF171A22))).padding(10.dp)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("${habit.emoji}  ${habit.name}", style = TextStyle(color = gp(Color.White), fontSize = 16.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()))
            Text("기록", style = TextStyle(color = gp(widgetAccent(habit.accentColorHex)), fontSize = 12.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>(parameters = actionParametersOf(RecordHabitParam to habit.id, RecordDateParam to today.toString()))))
        }
        Spacer(GlanceModifier.size(7.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            habits.forEach { item ->
                Box(GlanceModifier.size(36.dp).padding(horizontal = 2.dp).background(gp(if (item.id == habit.id) widgetAccent(item.accentColorHex) else Color(0xFF292D36))).clickable(actionRunCallback<SelectWidgetHabit>(actionParametersOf(HabitIdParam to item.id))), contentAlignment = Alignment.Center) {
                    Text(item.emoji, style = TextStyle(fontSize = 17.sp, color = gp(Color.White)), modifier = GlanceModifier.padding(vertical = 5.dp))
                }
            }
        }
        Spacer(GlanceModifier.size(7.dp))
        Text(if (shortPeriod) "${start.monthValue}월 ${start.dayOfMonth}일 – ${end?.monthValue ?: today.monthValue}월 ${end?.dayOfMonth ?: today.dayOfMonth}일" else "${displayMonth.year}년 ${displayMonth.monthValue}월", style = TextStyle(color = gp(Color.White), fontSize = 13.sp, fontWeight = FontWeight.Bold))
        Spacer(GlanceModifier.size(4.dp))
        Row(GlanceModifier.fillMaxWidth()) { listOf("일", "월", "화", "수", "목", "금", "토").forEach { Text(it, modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = gp(Color(0xFF9BA5B5)), fontSize = 10.sp)) } }
        val chunks = days.chunked(7)
        chunks.forEach { week ->
            Row(GlanceModifier.fillMaxWidth()) {
                week.forEach { date ->
                    val inRange = !date.isBefore(start) && (end == null || !date.isAfter(end))
                    val log = logByDate[date.toString()]
                    val isMax = log?.level == "MAX"
                    val label = if (!inRange) "" else if (log != null) "${date.dayOfMonth}\n${log.level}" else date.dayOfMonth.toString()
                    val cellColor = when {
                        !inRange -> Color(0xFF20242C)
                        isMax -> Color.Transparent
                        log != null -> widgetLevelColor(habit, log.level)
                        date == today -> Color(0xFF3478F6)
                        else -> Color(0xFF242832)
                    }
                    val textColor = if (isMax) Color(0xFF171A22) else if (log != null) widgetAccent(habit.accentColorHex) else Color(0xFFCFD5DF)
                    Box(GlanceModifier.width(32.dp).padding(1.dp).background(gp(cellColor)).clickable(actionStartActivity<MainActivity>(parameters = actionParametersOf(RecordHabitParam to habit.id, RecordDateParam to date.toString()))), contentAlignment = Alignment.Center) {
                        if (isMax) Text("✺", style = TextStyle(color = gp(Color.White), fontSize = 31.sp, fontWeight = FontWeight.Bold))
                        Text(label, style = TextStyle(color = gp(textColor), fontSize = if (log != null) 8.sp else 10.sp, fontWeight = if (log != null) FontWeight.Bold else FontWeight.Normal))
                    }
                }
            }
        }
        Spacer(GlanceModifier.size(4.dp))
        Text("MINI   MORE   MAX   SKIP", style = TextStyle(color = gp(Color(0xFFCFD5DF)), fontSize = 9.sp), modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>(parameters = actionParametersOf(RecordHabitParam to habit.id, RecordDateParam to today.toString()))))
    }
}
