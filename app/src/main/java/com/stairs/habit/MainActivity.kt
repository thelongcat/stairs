package com.stairs.habit

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Calendar

private val Ink = Color(0xFF101319)
private val Panel = Color(0xFF1B2029)
private val Blue = Color(0xFF3478F6)
private val Green = Color(0xFF24B879)
private val Orange = Color(0xFFFF7043)
private val Muted = Color(0xFF9BA5B5)
private val Bg = Color(0xFF0B0D11)

data class Habit(val id: Long, val name: String, val emoji: String, val mini: String, val more: String, val max: String, val reminder: String)
data class Entry(val habitId: Long, val date: String, val level: String, val note: String = "")

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { StairsApp(this) }
    }
}

private fun prefs(context: Context) = context.getSharedPreferences("stairs", Context.MODE_PRIVATE)
internal fun loadHabits(context: Context): List<Habit> {
    val arr = JSONArray(prefs(context).getString("habits", "[]"))
    if (arr.length() == 0) return listOf(Habit(1, "매일 움직이기", "🏃", "스트레칭 3분", "산책 20분", "운동 50분", ""))
    return (0 until arr.length()).map { i -> arr.getJSONObject(i).let { Habit(it.getLong("id"), it.getString("name"), it.getString("emoji"), it.getString("mini"), it.getString("more"), it.getString("max"), it.optString("reminder", "")) } }
}
private fun saveHabits(context: Context, list: List<Habit>) { val a = JSONArray(); list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("emoji", it.emoji).put("mini", it.mini).put("more", it.more).put("max", it.max).put("reminder", it.reminder)) }; prefs(context).edit().putString("habits", a.toString()).apply() }
internal fun loadEntries(context: Context): List<Entry> {
    val a = JSONArray(prefs(context).getString("entries", "[]")); return (0 until a.length()).map { i -> a.getJSONObject(i).let { Entry(it.getLong("habit"), it.getString("date"), it.getString("level"), it.optString("note", "")) } }
}
private fun saveEntries(context: Context, list: List<Entry>) { val a = JSONArray(); list.forEach { a.put(JSONObject().put("habit", it.habitId).put("date", it.date).put("level", it.level).put("note", it.note)) }; prefs(context).edit().putString("entries", a.toString()).apply() }

@Composable fun StairsApp(context: Context) {
    var habits by remember { mutableStateOf(loadHabits(context)) }
    var entries by remember { mutableStateOf(loadEntries(context)) }
    var tab by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Habit?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Bg, surface = Panel)) {
        Scaffold(containerColor = Bg, bottomBar = { NavigationBar(containerColor = Color(0xFF13161D)) {
            NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Home, null) }, label = { Text("오늘") })
            NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.BarChart, null) }, label = { Text("통계") })
            NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Default.Tune, null) }, label = { Text("습관") })
        } }) { pad ->
            Column(Modifier.fillMaxSize().padding(pad)) {
                when (tab) {
                    0 -> HomeScreen(habits, entries, month, { month = month.plusMonths(it) }, { selected = it }, { showAdd = true })
                    1 -> StatsScreen(habits, entries)
                    else -> HabitsScreen(habits, entries, { selected = it }, { showAdd = true })
                }
            }
        }
        selected?.let { habit -> CheckInDialog(habit, entries.find { it.habitId == habit.id && it.date == LocalDate.now().toString() }, { level, note ->
            entries = entries.filterNot { it.habitId == habit.id && it.date == LocalDate.now().toString() } + Entry(habit.id, LocalDate.now().toString(), level, note); saveEntries(context, entries); selected = null
        }, { selected = null }) }
        if (showAdd) AddHabitDialog({ habit -> habits = habits + habit; saveHabits(context, habits); scheduleReminder(context, habit); showAdd = false }, { showAdd = false })
    }
}

@Composable private fun HomeScreen(habits: List<Habit>, entries: List<Entry>, month: YearMonth, shift: (Long) -> Unit, check: (Habit) -> Unit, add: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("STAIRS  ·  MINI MORE MAX", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(18.dp)); Text("안녕하세요!", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("작은 한 걸음도 오늘의 기록이에요.", color = Muted, fontSize = 15.sp) }
        item { Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("오늘의 습관", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text("${entries.count { it.date == LocalDate.now().toString() }}/${habits.size} 완료", color = Blue) } }
        items(habits) { habit ->
            val today = entries.find { it.habitId == habit.id && it.date == LocalDate.now().toString() }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth().clickable { check(habit) }) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(habit.emoji, fontSize = 28.sp); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(habit.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(if (today == null) "오늘도 나에게 맞는 만큼" else "오늘 ${today.level} 달성!", color = Muted) }; Icon(Icons.Default.Check, null, tint = if (today == null) Muted else Green) }
                    Spacer(Modifier.height(14.dp)); MonthDots(habit, entries, month, shift)
                    Spacer(Modifier.height(14.dp)); Text("MINI  ${habit.mini}", color = Color(0xFF78D9A6), fontSize = 13.sp); Text("MORE  ${habit.more}", color = Color(0xFF79A8FF), fontSize = 13.sp); Text("MAX    ${habit.max}", color = Color(0xFFFFA27F), fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp)); Button(onClick = { check(habit) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(if (today == null) "오늘 기록하기" else "기록 수정하기") }
                }
            }
        }
        item { OutlinedButton(onClick = add, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Default.Add, null); Text("  새 습관 추가하기") } }
    }
}

@Composable private fun MonthDots(habit: Habit, entries: List<Entry>, month: YearMonth, shift: (Long) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year}년 ${month.monthValue}월", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row { Text("‹", color = Muted, fontSize = 24.sp, modifier = Modifier.clickable { shift(-1) }.padding(horizontal = 12.dp)); Text("›", color = Muted, fontSize = 24.sp, modifier = Modifier.clickable { shift(1) }.padding(horizontal = 12.dp)) }
        }
        val firstOffset = month.atDay(1).dayOfWeek.value % 7
        (0..5).forEach { week -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { (0..6).forEach { day ->
            val n = week * 7 + day - firstOffset + 1
            if (n in 1..month.lengthOfMonth()) {
                val date = month.atDay(n).toString(); val level = entries.find { it.habitId == habit.id && it.date == date }?.level
                val fill = when (level) { "MINI" -> Green; "MORE" -> Blue; "MAX" -> Orange; "SKIP" -> Color(0xFF404653); else -> Color(0xFF272D38) }
                Box(Modifier.padding(vertical = 4.dp).size(34.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) { Text(if (date == LocalDate.now().toString()) "•" else "$n", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            } else Spacer(Modifier.size(34.dp))
        } } }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend("MINI", Green); Legend("MORE", Blue); Legend("MAX", Orange) }
    }
}
@Composable private fun Legend(label: String, color: Color) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).background(color, CircleShape)); Text(" $label", color = Muted, fontSize = 10.sp) } }

@Composable private fun CheckInDialog(habit: Habit, current: Entry?, submit: (String, String) -> Unit, dismiss: () -> Unit) {
    var level by remember { mutableStateOf(current?.level ?: "MINI") }; var note by remember { mutableStateOf(current?.note ?: "") }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel, title = { Text("${LocalDate.now().monthValue}.${LocalDate.now().dayOfMonth}  ${habit.name}", color = Color.White) }, text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("오늘은 어느 만큼 해냈나요?", color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("SKIP", "MINI", "MORE", "MAX").forEach { value -> FilterChip(selected = level == value, onClick = { level = value }, label = { Text(value, fontSize = 11.sp) }) } }
        Text("${habit.mini}   ·   ${habit.more}   ·   ${habit.max}", color = Muted, fontSize = 12.sp)
        OutlinedTextField(note, { note = it }, label = { Text("오늘의 메모 (선택)") }, minLines = 2)
    } }, confirmButton = { Button(onClick = { submit(level, note) }) { Text("기록하기") } }, dismissButton = { TextButton(onClick = dismiss) { Text("취소") } })
}

@Composable private fun AddHabitDialog(save: (Habit) -> Unit, dismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }; var emoji by remember { mutableStateOf("🌱") }; var mini by remember { mutableStateOf("") }; var more by remember { mutableStateOf("") }; var max by remember { mutableStateOf("") }; var time by remember { mutableStateOf("20:00") }
    AlertDialog(onDismissRequest = dismiss, containerColor = Panel, title = { Text("새 습관 만들기", color = Color.White) }, text = { LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 500.dp)) {
        item { OutlinedTextField(name, { name = it }, label = { Text("습관 이름") }, singleLine = true) }
        item { OutlinedTextField(emoji, { emoji = it }, label = { Text("아이콘 이모지") }, singleLine = true) }
        item { Text("상황에 맞게 선택할 수 있도록 3단계를 정해요.", color = Muted, fontSize = 12.sp) }
        item { OutlinedTextField(mini, { mini = it }, label = { Text("MINI · 아주 작은 실천") }, singleLine = true) }
        item { OutlinedTextField(more, { more = it }, label = { Text("MORE · 보통 실천") }, singleLine = true) }
        item { OutlinedTextField(max, { max = it }, label = { Text("MAX · 충분히 실천") }, singleLine = true) }
        item { OutlinedTextField(time, { time = it }, label = { Text("알림 시간 (HH:mm)") }, trailingIcon = { Icon(Icons.Default.Notifications, null) }, singleLine = true) }
    } }, confirmButton = { Button(enabled = name.isNotBlank(), onClick = { save(Habit(System.currentTimeMillis(), name, emoji.ifBlank { "🌱" }, mini.ifBlank { "2분만 하기" }, more.ifBlank { "10분 하기" }, max.ifBlank { "30분 하기" }, time)) }) { Text("습관 추가") } }, dismissButton = { TextButton(onClick = dismiss) { Text("취소") } })
}

@Composable private fun HabitsScreen(habits: List<Habit>, entries: List<Entry>, check: (Habit) -> Unit, add: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("내 습관", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("작게 시작해서 나만의 리듬을 만들어요.", color = Muted) }
        items(habits) { h -> Card(Modifier.fillMaxWidth().clickable { check(h) }, colors = CardDefaults.cardColors(containerColor = Panel)) { Column(Modifier.padding(18.dp)) { Text("${h.emoji}  ${h.name}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text("MINI  ${h.mini}", color = Green); Text("MORE  ${h.more}", color = Blue); Text("MAX  ${h.max}", color = Orange); if (h.reminder.isNotBlank()) Text("알림  ${h.reminder}", color = Muted) } } }
        item { Button(onClick = add, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("습관 추가") } }
    }
}

@Composable private fun StatsScreen(habits: List<Habit>, entries: List<Entry>) {
    val counts = listOf("MINI", "MORE", "MAX", "SKIP").associateWith { key -> entries.count { it.level == key } }
    val total = entries.size.coerceAtLeast(1)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text("실천 통계", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("꾸준함은 기록에서 보여요.", color = Muted) }
        item { Card(colors = CardDefaults.cardColors(containerColor = Blue), shape = RoundedCornerShape(22.dp)) { Column(Modifier.padding(20.dp)) { Text("전체 실천 기록", color = Color.White); Text("${entries.count { it.level != "SKIP" }}회", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black); Text("${habits.size}개의 습관을 기록 중", color = Color.White.copy(alpha = .75f)) } } }
        item { Card(colors = CardDefaults.cardColors(containerColor = Panel)) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { Text("단계별 비율", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold); listOf("MINI" to Green, "MORE" to Blue, "MAX" to Orange, "SKIP" to Muted).forEach { (label, color) -> val n = counts[label] ?: 0; Row(verticalAlignment = Alignment.CenterVertically) { Text(label, color = color, modifier = Modifier.width(54.dp)); LinearProgressIndicator(progress = { n.toFloat() / total }, modifier = Modifier.weight(1f).height(8.dp), color = color, trackColor = Ink); Text("  ${n}회", color = Color.White) } } } } }
        items(habits) { h -> val rows = entries.filter { it.habitId == h.id }; val done = rows.count { it.level != "SKIP" }; Card(colors = CardDefaults.cardColors(containerColor = Panel)) { Column(Modifier.padding(16.dp)) { Text("${h.emoji}  ${h.name}", color = Color.White, fontWeight = FontWeight.Bold); Text("${done}회 실천 · MINI ${rows.count { it.level == "MINI" }} · MORE ${rows.count { it.level == "MORE" }} · MAX ${rows.count { it.level == "MAX" }}", color = Muted) } } }
    }
}

private fun scheduleReminder(context: Context, habit: Habit) {
    val parts = habit.reminder.split(":"); if (parts.size != 2) return
    val h = parts[0].toIntOrNull() ?: return; val m = parts[1].toIntOrNull() ?: return
    val intent = Intent(context, ReminderReceiver::class.java).putExtra("name", habit.name).putExtra("id", habit.id)
    val pi = PendingIntent.getBroadcast(context, habit.id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1) }
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(android.app.NotificationChannel("habits", "습관 알림", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        val notification = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, "habits") else android.app.Notification.Builder(context)
        manager.notify(intent.getLongExtra("id", 0).toInt(), notification.setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("${intent.getStringExtra("name")} 할 시간이에요").setContentText("오늘은 MINI부터 가볍게 시작해볼까요?").build())
    }
}
