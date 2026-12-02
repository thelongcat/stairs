package com.stairs.habit

import android.Manifest
import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.io.ByteArrayOutputStream
import java.io.InputStream
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val Panel = Color(0xFF1B2029)
private val Blue = Color(0xFF3478F6)
private val Green = Color(0xFF24B879)
private val Orange = Color(0xFFFF7043)
private val Muted = Color(0xFF9BA5B5)
private val Bg = Color(0xFF0B0D11)
private val WeekdayNames = listOf("월", "화", "수", "목", "금", "토", "일")
private val HabitColors = listOf("#3478F6", "#8B5CF6", "#FF7043", "#24B879", "#EC4899", "#14B8A6", "#F4A62A", "#EF4444")
private val MedalShape = GenericShape { size, _ ->
    val centerX = size.width / 2f
    val centerY = size.height / 2f
    val outerRadius = minOf(size.width, size.height) / 2f
    val points = 48
    for (index in 0 until points) {
        val angle = -Math.PI / 2.0 + index * (2.0 * Math.PI / points)
        val radius = outerRadius * if (index % 2 == 0) 1f else .88f
        val x = centerX + kotlin.math.cos(angle).toFloat() * radius
        val y = centerY + kotlin.math.sin(angle).toFloat() * radius
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
private fun InputStream.readUtf8Limited(maxBytes: Int): String = use { input ->
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "백업 파일은 10MB 이하만 가져올 수 있습니다." }
        output.write(buffer, 0, count)
    }
    output.toString(Charsets.UTF_8.name())
}

private fun accentColor(hex: String): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Blue)
private fun blendColor(from: Color, to: Color, amount: Float): Color = Color(
    red = from.red * (1f - amount) + to.red * amount,
    green = from.green * (1f - amount) + to.green * amount,
    blue = from.blue * (1f - amount) + to.blue * amount,
    alpha = 1f
)
private fun levelColor(habit: HabitEntity, level: String): Color {
    val base = accentColor(habit.accentColorHex)
    return when (level) {
        "MAX" -> Color.White
        "MORE" -> blendColor(base, Color.White, .78f)
        "MINI" -> blendColor(base, Color.White, .60f)
        "SKIP" -> blendColor(base, Color.White, .42f)
        else -> Color.Transparent
    }
}
private fun levelTextColor(habit: HabitEntity, level: String): Color = levelColor(habit, level)

private fun Modifier.dragToReorder(
    id: String,
    listState: LazyListState,
    orderedIds: List<String>,
    horizontal: Boolean,
    onMove: (String, String) -> Unit
): Modifier = composed {
    var dragOffset by remember(id) { mutableFloatStateOf(0f) }
    var isDragging by remember(id) { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isDragging) 1.045f else 1f, spring(dampingRatio = .68f, stiffness = 420f), label = "dragScale")
    val elevation by animateDpAsState(if (isDragging) 7.dp else 0.dp, spring(dampingRatio = .72f, stiffness = 420f), label = "dragElevation")
    val ids = remember(orderedIds) { orderedIds.toSet() }
    pointerInput(id, ids) {
        var dragCenter = 0f
        var accumulated = 0f
        var targetId = id
        detectDragGesturesAfterLongPress(
            onDragStart = { point ->
                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }
                dragCenter = (item?.offset ?: 0) + (if (horizontal) point.x else point.y)
                accumulated = 0f
                targetId = id
                isDragging = true
            },
            onDrag = { change, amount ->
                val delta = if (horizontal) amount.x else amount.y
                dragCenter += delta
                accumulated += delta
                dragOffset = accumulated
                val candidates = listState.layoutInfo.visibleItemsInfo.filter { item -> item.key is String && item.key in ids }
                targetId = candidates.minByOrNull { item -> abs(item.offset + item.size / 2f - dragCenter) }?.key as? String ?: targetId
                change.consume()
            },
            onDragEnd = {
                val destination = targetId
                isDragging = false
                dragOffset = 0f
                if (destination != id) onMove(id, destination)
            },
            onDragCancel = { isDragging = false; dragOffset = 0f }
        )
    }.graphicsLayer {
        translationX = if (horizontal) dragOffset else 0f
        translationY = if (horizontal) 0f else dragOffset
        scaleX = scale
        scaleY = scale
        shadowElevation = elevation.toPx()
    }.zIndex(if (isDragging) 1f else 0f)
}
private fun periodDays(habit: HabitEntity): Long? = habit.endDate?.let { runCatching { ChronoUnit.DAYS.between(LocalDate.parse(habit.startDate), LocalDate.parse(it)) + 1 }.getOrNull() }
private fun isWithinPeriod(habit: HabitEntity, date: LocalDate): Boolean {
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrElse { return false }
    val end = habit.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    return !date.isBefore(start) && (end == null || !date.isAfter(end))
}

class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { StairsApp(StairsRepository(applicationContext), intent, this) }
    }
}

private data class RecordTarget(val habit: HabitEntity, val date: LocalDate, val initialLevel: String = "MINI")

@Composable
fun StairsApp(repository: StairsRepository, launchIntent: Intent? = null, activity: ComponentActivity) {
    val habits by repository.habits.collectAsStateWithLifecycle(emptyList())
    val schedules by repository.schedules.collectAsStateWithLifecycle(emptyList())
    val logs by repository.logs.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val reorderHabits: (String, String) -> Unit = { draggedId, targetId -> scope.launch { repository.moveHabitTo(draggedId, targetId) } }
    var tab by remember { mutableIntStateOf(0) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    var target by remember { mutableStateOf<RecordTarget?>(null) }
    var editor by remember { mutableStateOf<HabitEntity?>(null) }
    var showNewHabit by remember { mutableStateOf(false) }
    var detailHabit by remember { mutableStateOf<HabitEntity?>(null) }
    var activeHabitId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var pendingBackup by remember { mutableStateOf<Pair<String, String>?>(null) }
    var archiveTarget by remember { mutableStateOf<HabitEntity?>(null) }

    LaunchedEffect(Unit) { repository.migrateLegacyPreferences() }
    LaunchedEffect(habits, activeHabitId) {
        if (habits.isNotEmpty() && habits.none { it.id == activeHabitId }) activeHabitId = habits.first().id
    }
    LaunchedEffect(launchIntent, habits) {
        val id = launchIntent?.getStringExtra("recordHabitId")
        val date = launchIntent?.getStringExtra("recordDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        if (id != null) habits.find { it.id == id }?.let { target = RecordTarget(it, date) }
    }

    val createBackup = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val json = repository.exportJson()
                withContext(Dispatchers.IO) { activity.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: error("파일을 열 수 없습니다") }
            }
                .onSuccess { message = "백업 파일을 저장했어요." }
                .onFailure { message = "백업을 저장하지 못했어요: ${it.message}" }
        }
    }
    val openBackup = androidx.activity.compose.rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            runCatching {
                val json = withContext(Dispatchers.IO) { activity.contentResolver.openInputStream(uri)?.readUtf8Limited(MAX_BACKUP_BYTES) ?: error("파일을 열 수 없습니다") }
                val summary = org.json.JSONObject(json)
                require(summary.optString("format") == "stairs-backup" && summary.optInt("version") in 1..5) { "지원하지 않는 백업 파일입니다." }
                json to "습관 ${summary.getJSONArray("habits").length()}개 · 기록 ${summary.getJSONArray("logs").length()}개"
            }.onSuccess { pendingBackup = it }
                .onFailure { message = "백업을 가져오지 못했어요: ${it.message}" }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Bg, surface = Panel)) {
        Scaffold(
            containerColor = Bg,
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF13161D)) {
                    NavigationBarItem(tab == 0, { tab = 0; detailHabit = null }, { Text("⌂", fontSize = 22.sp) }, label = { Text("오늘") })
                    NavigationBarItem(tab == 1, { tab = 1; detailHabit = null }, { Text("▥", fontSize = 20.sp) }, label = { Text("통계") })
                    NavigationBarItem(tab == 2, { tab = 2; detailHabit = null }, { Text("☷", fontSize = 20.sp) }, label = { Text("습관") })
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                if (detailHabit != null) {
                    HabitDetailScreen(detailHabit!!, schedules.filter { it.habitId == detailHabit!!.id }, logs.filter { it.habitId == detailHabit!!.id && isWithinPeriod(detailHabit!!, LocalDate.parse(it.date)) }, month,
                        onMonth = { month = month.plusMonths(it) }, onDate = { target = RecordTarget(detailHabit!!, it) }, onBack = { detailHabit = null })
                } else when (tab) {
                    0 -> HomeScreen(habits, schedules, logs, activeHabitId, { activeHabitId = it }, month, { month = month.plusMonths(it) },
                        onDate = { h, d -> target = RecordTarget(h, d) }, onStage = { h, level -> target = RecordTarget(h, LocalDate.now(), level) }, onDetail = { detailHabit = it }, onAdd = { showNewHabit = true }, onReorder = reorderHabits)
                    1 -> StatsScreen(habits, schedules, logs, onHabit = { detailHabit = it }, onReorder = reorderHabits)
                    else -> HabitsScreen(habits, schedules, logs, onOpen = { detailHabit = it }, onEdit = { editor = it }, onAdd = { showNewHabit = true },
                        onArchive = { h -> archiveTarget = h },
                        onExport = { createBackup.launch("stairs-backup-${LocalDate.now()}.json") }, onImport = { openBackup.launch(arrayOf("application/json", "text/json", "*/*")) }, onReorder = reorderHabits)
                }
            }
        }

        target?.let { selected ->
            RecordSheet(selected, logs.find { it.habitId == selected.habit.id && it.date == selected.date.toString() },
                { level, note, checked, condition, tasks -> scope.launch { repository.saveLog(selected.habit.id, selected.date, level, note, checked, condition, tasks); target = null } }, { target = null })
        }
        if (showNewHabit) HabitEditor(null, null, onSave = { habit, schedule ->
            scope.launch { repository.saveHabit(habit, schedule, false); scheduleNextReminder(activity, habit, listOf(schedule)); activeHabitId = habit.id; showNewHabit = false }
        }, onDismiss = { showNewHabit = false })
        editor?.let { habit ->
            HabitEditor(habit, schedules.filter { it.habitId == habit.id }.lastOrNull { it.effectiveUntil == null }, onSave = { updated, schedule ->
                scope.launch { repository.saveHabit(updated, schedule, true); cancelReminder(activity, habit.id); scheduleNextReminder(activity, updated, listOf(schedule)); editor = null }
            }, onDismiss = { editor = null })
        }
        message?.let { msg -> AlertDialog(onDismissRequest = { message = null }, confirmButton = { TextButton(onClick = { message = null }) { Text("확인") } }, text = { Text(msg) }) }
        pendingBackup?.let { (json, summary) ->
            AlertDialog(onDismissRequest = { pendingBackup = null }, containerColor = Panel,
                title = { Text("백업 가져오기", color = Color.White) }, text = { Text("파일 내용: $summary\n\n가져오는 방식을 선택해주세요.", color = Color.White) },
                confirmButton = { TextButton(onClick = {
                    pendingBackup = null
                    scope.launch { runCatching { repository.importJson(json, merge = true); refreshReminders(activity) }.onSuccess { message = "백업을 기존 기록과 합쳤어요." }.onFailure { message = "가져오지 못했어요: ${it.message}" } }
                }) { Text("합치기") } },
                dismissButton = { Row {
                    TextButton(onClick = { pendingBackup = null }) { Text("취소") }
                    TextButton(onClick = {
                        pendingBackup = null
                        scope.launch { runCatching { repository.importJson(json, merge = false); refreshReminders(activity) }.onSuccess { message = "백업 데이터로 교체했어요." }.onFailure { message = "가져오지 못했어요: ${it.message}" } }
                    }) { Text("교체", color = Orange) }
                } })
        }
        archiveTarget?.let { habit ->
            AlertDialog(onDismissRequest = { archiveTarget = null }, containerColor = Panel,
                title = { Text("습관 보관", color = Color.White) },
                text = { Text("‘${habit.name}’을(를) 목록에서 보관할까요? 기록은 통계와 백업에 남습니다.", color = Color.White) },
                confirmButton = { TextButton(onClick = { archiveTarget = null; scope.launch { repository.archiveHabit(habit.id); cancelReminder(activity, habit.id) } }) { Text("보관") } },
                dismissButton = { TextButton(onClick = { archiveTarget = null }) { Text("취소") } })
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun HomeScreen(habits: List<HabitEntity>, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, selectedId: String?, onSelect: (String) -> Unit, month: YearMonth,
                       onMonth: (Long) -> Unit, onDate: (HabitEntity, LocalDate) -> Unit, onStage: (HabitEntity, String) -> Unit, onDetail: (HabitEntity) -> Unit, onAdd: () -> Unit,
                       onReorder: (String, String) -> Unit) {
    val selectedHabit = habits.firstOrNull { it.id == selectedId } ?: habits.firstOrNull()
    val selected = selectedHabit?.let { habit -> logs.filter { it.habitId == habit.id } }.orEmpty()
    val todayEntry = selected.find { it.date == LocalDate.now().toString() }.takeIf { selectedHabit?.let { isWithinPeriod(it, LocalDate.now()) } == true }
    val today = LocalDate.now()
    val schedulesByHabit = schedules.groupBy { it.habitId }
    val dueHabits = habits.filter { habit ->
        isWithinPeriod(habit, today) && isScheduled(scheduleForDate(schedulesByHabit[habit.id].orEmpty(), today), today)
    }
    val dueHabitIds = dueHabits.mapTo(mutableSetOf()) { it.id }
    val completed = logs.count { entry ->
        entry.habitId in dueHabitIds && entry.date == today.toString() && entry.level in setOf("MINI", "MORE", "MAX")
    }
    val habitTabsState = rememberLazyListState()
    val density = LocalDensity.current
    val pageOffset = remember { Animatable(0f) }
    var swipeDragOffset by remember { mutableFloatStateOf(0f) }
    var isSwipeDragging by remember { mutableStateOf(false) }
    val animatedDragOffset by animateFloatAsState(
        targetValue = swipeDragOffset,
        animationSpec = if (isSwipeDragging) snap() else tween(durationMillis = 170, easing = FastOutSlowInEasing),
        label = "calendarSwipeOffset"
    )
    var pageEnterDirection by remember { mutableIntStateOf(1) }
    var hasShownFirstHabit by remember { mutableStateOf(false) }
    LaunchedEffect(selectedHabit?.id, habits) {
        val selectedIndex = habits.indexOfFirst { it.id == selectedHabit?.id }
        if (selectedIndex >= 0) habitTabsState.animateScrollToItem(selectedIndex)
    }
    LaunchedEffect(selectedHabit?.id) {
        if (selectedHabit == null) return@LaunchedEffect
        if (!hasShownFirstHabit) {
            hasShownFirstHabit = true
            return@LaunchedEffect
        }
        pageOffset.snapTo(with(density) { pageEnterDirection * 26.dp.toPx() })
        pageOffset.animateTo(0f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 8.dp)) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("안녕하세요!", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.height(18.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.size(width = 6.dp, height = 6.dp).background(Blue, RoundedCornerShape(1.dp)))
                    Box(Modifier.size(width = 6.dp, height = 11.dp).background(Blue, RoundedCornerShape(1.dp)))
                    Box(Modifier.size(width = 6.dp, height = 16.dp).background(Blue, RoundedCornerShape(1.dp)))
                }
            }
            Text("오늘 할 습관 ${dueHabits.size}개 중 ${completed}개를 실천했어요", color = Muted, fontSize = 14.sp)
        }
        if (habits.isNotEmpty()) {
            LazyRow(state = habitTabsState, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                items(habits, key = { it.id }) { habit ->
                    val isSelected = habit.id == selectedHabit?.id
                    val accent = accentColor(habit.accentColorHex)
                    Column(Modifier.animateItemPlacement().width(64.dp).dragToReorder(habit.id, habitTabsState, habits.map { it.id }, horizontal = true, onMove = onReorder).clickable {
                        val oldIndex = habits.indexOfFirst { it.id == selectedHabit?.id }
                        val newIndex = habits.indexOfFirst { it.id == habit.id }
                        pageEnterDirection = if (newIndex >= oldIndex) 1 else -1
                        onSelect(habit.id)
                    }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(46.dp).background(if (isSelected) accent.copy(alpha = .24f) else Panel, CircleShape)
                            .border(if (isSelected) 2.dp else 1.dp, if (isSelected) accent else Color(0xFF303642), CircleShape), contentAlignment = Alignment.Center) {
                            Text(habit.emoji, fontSize = 23.sp)
                        }
                        Text(habit.name, color = if (isSelected) Color.White else Muted, fontSize = 10.sp, maxLines = 1)
                    }
                }
                item {
                    Column(Modifier.width(54.dp).clickable { onAdd() }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(46.dp).border(1.dp, Color(0xFF3A414D), CircleShape), contentAlignment = Alignment.Center) { Text("＋", color = Muted, fontSize = 23.sp) }
                        Text("추가", color = Muted, fontSize = 10.sp)
                    }
                }
            }
        }
        if (selectedHabit == null) {
            Box(Modifier.fillMaxSize().padding(18.dp), contentAlignment = Alignment.Center) { EmptyHabits(onAdd) }
        } else {
            val habit = selectedHabit
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().pointerInput(habits, selectedHabit.id) {
                    var horizontalDistance = 0f
                    val swipeThreshold = 56.dp.toPx()
                    val maxSwipeOffset = 104.dp.toPx()
                    detectHorizontalDragGestures(
                        onDragStart = { horizontalDistance = 0f; swipeDragOffset = 0f; isSwipeDragging = true },
                        onHorizontalDrag = { change, dragAmount ->
                            horizontalDistance += dragAmount
                            swipeDragOffset = horizontalDistance.coerceIn(-maxSwipeOffset, maxSwipeOffset)
                            change.consume()
                        },
                        onDragEnd = {
                            val currentIndex = habits.indexOfFirst { it.id == selectedHabit.id }
                            if (currentIndex >= 0 && kotlin.math.abs(horizontalDistance) >= swipeThreshold) {
                                val nextIndex = (currentIndex + if (horizontalDistance < 0f) 1 else -1).coerceIn(0, habits.lastIndex)
                                if (nextIndex != currentIndex) {
                                    pageEnterDirection = if (horizontalDistance < 0f) 1 else -1
                                    isSwipeDragging = false
                                    swipeDragOffset = 0f
                                    onSelect(habits[nextIndex].id)
                                } else {
                                    isSwipeDragging = false
                                    swipeDragOffset = 0f
                                }
                            } else {
                                isSwipeDragging = false
                                swipeDragOffset = 0f
                            }
                        },
                        onDragCancel = { isSwipeDragging = false; swipeDragOffset = 0f }
                    )
                }.graphicsLayer {
                    val travel = with(density) { 26.dp.toPx() }
                    val translation = animatedDragOffset + pageOffset.value
                    translationX = translation
                    alpha = 1f - (kotlin.math.abs(translation) / maxOf(travel, 1f)).coerceIn(0f, 1f) * .16f
                },
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(23.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(habit.emoji, fontSize = 27.sp); Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f).clickable { onDetail(habit) }) {
                                    Text(habit.name, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                    Text(todayEntry?.let { "오늘 ${it.level}${if (it.note.isNotBlank()) " · 메모 있음" else ""}" } ?: "오늘은 나에게 맞는 만큼 해봐요", color = Muted, fontSize = 13.sp)
                                }
                                Text(if (todayEntry != null && todayEntry.level != "SKIP") "✓" else "○", color = if (todayEntry != null && todayEntry.level != "SKIP") Green else Muted, fontSize = 20.sp)
                            }
                            Spacer(Modifier.height(12.dp))
                            MonthCalendar(habit, schedules.filter { it.habitId == habit.id }, selected, month, onMonth, { onDate(habit, it) })
                            Spacer(Modifier.height(8.dp))
                            StageActionRow("MINI", taskSummary(habit, "MINI"), levelColor(habit, "MINI"), isWithinPeriod(habit, LocalDate.now())) { onStage(habit, "MINI") }
                            StageActionRow("MORE", taskSummary(habit, "MORE"), levelColor(habit, "MORE"), isWithinPeriod(habit, LocalDate.now())) { onStage(habit, "MORE") }
                            StageActionRow("MAX", taskSummary(habit, "MAX"), levelColor(habit, "MAX"), isWithinPeriod(habit, LocalDate.now())) { onStage(habit, "MAX") }
                            Spacer(Modifier.height(12.dp))
                            Button(enabled = isWithinPeriod(habit, LocalDate.now()), onClick = { onDate(habit, LocalDate.now()) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp)) {
                                Text(if (!isWithinPeriod(habit, LocalDate.now())) "습관 기간이 아니에요" else if (todayEntry == null) "오늘 기록하기" else "오늘 기록 수정하기")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StageActionRow(label: String, description: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onClick, enabled = enabled, modifier = Modifier.width(72.dp).height(32.dp), contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color.copy(alpha = .16f), contentColor = color, disabledContainerColor = Panel, disabledContentColor = Muted),
            shape = RoundedCornerShape(11.dp)) {
            Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(description, color = color, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MonthCalendar(habit: HabitEntity, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, month: YearMonth,
                         onMonth: (Long) -> Unit, onDate: (LocalDate) -> Unit) {
    val duration = periodDays(habit)
    if (duration != null && duration < 30) {
        PeriodCalendar(habit, schedules, logs, onDate)
        return
    }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${month.year}년 ${month.monthValue}월", color = Color.White, fontWeight = FontWeight.SemiBold)
            Row {
                Text("‹", color = Muted, fontSize = 24.sp, modifier = Modifier.clickable { onMonth(-1) }.padding(horizontal = 12.dp))
                Text("›", color = Muted, fontSize = 24.sp, modifier = Modifier.clickable { onMonth(1) }.padding(horizontal = 12.dp))
            }
        }
        Text(periodLabel(habit), color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 4.dp))
        Row(Modifier.fillMaxWidth()) { WeekdayNames.forEach { Text(it, color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        val lead = month.atDay(1).dayOfWeek.value - 1
        val logByDate = logs.associateBy { it.date }
        (0..5).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (0..6).forEach { column ->
                    val day = week * 7 + column - lead + 1
                    if (day in 1..month.lengthOfMonth()) {
                        val date = month.atDay(day)
                        val schedule = scheduleForDate(schedules, date)
                        val inside = isWithinPeriod(habit, date)
                        val log = logByDate[date.toString()].takeIf { inside }
                        CalendarDayCell(habit, date, log, inside && isScheduled(schedule, date), Modifier.weight(1f).aspectRatio(1f).padding(1.dp),
                            enabled = date <= LocalDate.now() && inside, onDate = onDate)
                    } else Spacer(Modifier.weight(1f).aspectRatio(1f))
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(top = 4.dp)) {
            CalendarLegend("MINI", levelColor(habit, "MINI")); CalendarLegend("MORE", levelColor(habit, "MORE")); CalendarLegend("MAX", Color.White); CalendarLegend("SKIP", levelColor(habit, "SKIP")); CalendarLegend("예정", accentColor(habit.accentColorHex), outlined = true)
        }
    }
}

@Composable
private fun PeriodCalendar(habit: HabitEntity, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, onDate: (LocalDate) -> Unit) {
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrNull() ?: return
    val end = habit.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
    val total = ChronoUnit.DAYS.between(start, end).toInt() + 1
    if (total <= 0) return
    val today = LocalDate.now()
    val elapsed = when {
        today.isBefore(start) -> 0
        today.isAfter(end) -> total
        else -> ChronoUnit.DAYS.between(start, today).toInt() + 1
    }
    Column {
        Text("${total}일 습관 기간", color = Color.White, fontWeight = FontWeight.SemiBold)
        Text("${start.toString().replace('-', '.')} – ${end.toString().replace('-', '.')}   ·   DAY $elapsed/$total", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp, bottom = 5.dp))
        Row(Modifier.fillMaxWidth()) { WeekdayNames.forEach { Text(it, color = Muted, fontSize = 10.sp, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
        val dates = (0 until total).map { start.plusDays(it.toLong()) }
        val lead = start.dayOfWeek.value - 1
        val padded = List<LocalDate?>(lead) { null } + dates
        val logByDate = logs.associateBy { it.date }
        padded.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) Spacer(Modifier.weight(1f).aspectRatio(1f))
                    else {
                        val schedule = scheduleForDate(schedules, date)
                        CalendarDayCell(habit, date, logByDate[date.toString()], isScheduled(schedule, date), Modifier.weight(1f).aspectRatio(1f).padding(1.dp),
                            enabled = date <= today, onDate = onDate)
                    }
                }
                repeat(7 - week.size) { Spacer(Modifier.weight(1f).aspectRatio(1f)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.padding(top = 4.dp)) {
            CalendarLegend("MINI", levelColor(habit, "MINI")); CalendarLegend("MORE", levelColor(habit, "MORE")); CalendarLegend("MAX", Color.White); CalendarLegend("SKIP", levelColor(habit, "SKIP")); CalendarLegend("예정", accentColor(habit.accentColorHex), outlined = true)
        }
    }
}

@Composable
private fun CalendarDayCell(habit: HabitEntity, date: LocalDate, log: DailyLogEntity?, planned: Boolean, modifier: Modifier, enabled: Boolean, onDate: (LocalDate) -> Unit) {
    val today = date == LocalDate.now() && isWithinPeriod(habit, date)
    val isMax = log?.level == "MAX"
    val shape = if (isMax) MedalShape else CircleShape
    val fill = when {
        isMax -> Color.White
        log != null -> levelColor(habit, log.level).copy(alpha = .18f)
        else -> Color.Transparent
    }
    val outline = when {
        isMax && today -> accentColor(habit.accentColorHex)
        today -> Color.White
        log != null -> levelColor(habit, log.level)
        planned -> accentColor(habit.accentColorHex).copy(alpha = .65f)
        else -> Color.Transparent
    }
    Box(modifier.shadow(if (isMax) 2.dp else 0.dp, shape, clip = false)
        .background(fill, shape)
        .border(if (outline == Color.Transparent) 0.dp else if (today) 2.dp else 1.dp, outline, shape)
        .clickable(enabled = enabled) { onDate(date) }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            val textColor = if (isMax) Color(0xFF1B2029) else if (log != null) levelTextColor(habit, log.level) else Muted.copy(alpha = if (date > LocalDate.now()) .35f else .8f)
            Text("${date.dayOfMonth}", color = textColor, fontSize = 9.sp, lineHeight = 10.sp)
            val status = log?.level ?: if (today) "TODAY" else ""
            if (status.isNotEmpty()) Text(status, color = if (isMax) Color(0xFF1B2029) else if (log != null) levelTextColor(habit, log.level) else Color.White, fontSize = 7.sp, lineHeight = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

private fun periodLabel(habit: HabitEntity): String {
    if (habit.endDate == null) return "시작 ${habit.startDate.replace('-', '.')} · 종료일 없음"
    val total = periodDays(habit) ?: return "기간 설정을 확인해주세요"
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrElse { return "기간 설정을 확인해주세요" }
    val end = LocalDate.parse(habit.endDate)
    val today = LocalDate.now()
    val elapsed = when { today.isBefore(start) -> 0; today.isAfter(end) -> total; else -> ChronoUnit.DAYS.between(start, today) + 1 }
    return "기간 ${habit.startDate.replace('-', '.')} – ${habit.endDate.replace('-', '.')} · DAY $elapsed/$total"
}

@Composable private fun CalendarLegend(label: String, color: Color, outlined: Boolean = false) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(8.dp).background(if (outlined) Color.Transparent else color.copy(alpha = .18f), CircleShape).border(1.dp, color, CircleShape)); Text(" $label", color = color, fontSize = 9.sp) } }

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun RecordSheet(target: RecordTarget, existing: DailyLogEntity?, onSave: (String, String, Set<String>, String, List<HabitTask>) -> Unit, onDismiss: () -> Unit) {
    var level by remember(target, existing) { mutableStateOf(existing?.level ?: target.initialLevel) }
    var note by remember(target, existing) { mutableStateOf(existing?.note ?: "") }
    val fallbackTasks = habitTasks(target.habit, level)
    val fallbackCondition = habitCondition(target.habit, level)
    val snapshot = remember(target, existing, level) {
        if (existing != null && existing.level == level) decodeTaskSnapshot(existing.taskSnapshotJson, fallbackCondition, fallbackTasks)
        else TaskSnapshot(fallbackCondition, fallbackTasks)
    }
    var checked by remember(target, existing, level) {
        mutableStateOf(if (existing != null && existing.level == level) completedTaskIds(existing.completedTasksJson) else emptySet())
    }
    val inHabitPeriod = isWithinPeriod(target.habit, target.date)
    val satisfied = inHabitPeriod && (level == "SKIP" || taskRuleSatisfied(snapshot.tasks, snapshot.condition, checked))
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("${target.date.monthValue}.${target.date.dayOfMonth}  ${target.habit.name}", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(if (target.date == LocalDate.now()) "오늘은 어느 만큼 해냈나요?" else "이 날짜의 기록을 확인하고 수정해요.", color = Muted)
            if (!inHabitPeriod) Text("설정한 습관 기간 밖의 날짜는 기록할 수 없어요.", color = Orange, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("SKIP", "MINI", "MORE", "MAX").forEach { value ->
                    FilterChip(selected = level == value, onClick = { level = value }, label = { Text(value, fontSize = 11.sp) })
                }
            }
            if (level != "SKIP") {
                Text(if (snapshot.condition == "ANY") "아래 항목 중 하나 이상 체크하면 달성 (OR)" else "아래 항목을 모두 체크하면 달성 (AND)", color = Muted, fontSize = 13.sp)
                snapshot.tasks.forEach { task ->
                    Row(Modifier.fillMaxWidth().clickable { checked = if (task.id in checked) checked - task.id else checked + task.id }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = task.id in checked, onCheckedChange = { value -> checked = if (value) checked + task.id else checked - task.id })
                        Text(task.text, color = Color.White, modifier = Modifier.weight(1f))
                    }
                }
                if (snapshot.tasks.isEmpty()) Text("이 단계에는 아직 실행 항목이 없어요. 습관을 수정해 항목을 추가해주세요.", color = Orange, fontSize = 12.sp)
                Text(if (satisfied) "이 단계의 조건을 충족했어요." else "선택한 조건을 충족하면 기록할 수 있어요.", color = if (satisfied) Green else Muted, fontSize = 12.sp)
            }
            OutlinedTextField(note, { note = it }, label = { Text("메모 (선택)") }, minLines = 3, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Default), modifier = Modifier.fillMaxWidth())
            Button(enabled = satisfied, onClick = {
                val tasks = if (level == "SKIP") emptyList() else snapshot.tasks
                onSave(level, note, if (level == "SKIP") emptySet() else checked, if (level == "SKIP") "ALL" else snapshot.condition, tasks)
            }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(if (existing == null) "기록하기" else "기록 수정하기") }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HabitEditor(existing: HabitEntity?, oldSchedule: ScheduleEntity?, onSave: (HabitEntity, ScheduleEntity) -> Unit, onDismiss: () -> Unit) {
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var emoji by remember(existing) { mutableStateOf(existing?.emoji ?: "🌱") }
    var accentHex by remember(existing) { mutableStateOf(existing?.accentColorHex ?: HabitColors.first()) }
    var startDate by remember(existing) { mutableStateOf(existing?.startDate ?: LocalDate.now().toString()) }
    var hasEndDate by remember(existing) { mutableStateOf(existing?.endDate != null || existing == null) }
    var endDate by remember(existing) { mutableStateOf(existing?.endDate ?: LocalDate.now().plusDays(29).toString()) }
    var miniTasks by remember(existing) { mutableStateOf(existing?.let { habitTasks(it, "MINI") } ?: listOf(HabitTask(text = ""))) }
    var moreTasks by remember(existing) { mutableStateOf(existing?.let { habitTasks(it, "MORE") } ?: listOf(HabitTask(text = ""))) }
    var maxTasks by remember(existing) { mutableStateOf(existing?.let { habitTasks(it, "MAX") } ?: listOf(HabitTask(text = ""))) }
    var miniCondition by remember(existing) { mutableStateOf(existing?.miniCondition ?: "ALL") }
    var moreCondition by remember(existing) { mutableStateOf(existing?.moreCondition ?: "ALL") }
    var maxCondition by remember(existing) { mutableStateOf(existing?.maxCondition ?: "ALL") }
    var frequency by remember(existing, oldSchedule) { mutableStateOf(oldSchedule?.frequency ?: "DAILY") }
    var interval by remember(existing, oldSchedule) { mutableStateOf((oldSchedule?.interval ?: 2).toString()) }
    var weekdays by remember(existing, oldSchedule) { mutableStateOf(oldSchedule?.weekdays?.split(',')?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(LocalDate.now().dayOfWeek.value)) }
    var monthlyMode by remember(existing, oldSchedule) { mutableStateOf(oldSchedule?.monthlyMode ?: "DAY_OF_MONTH") }
    var monthDay by remember(existing, oldSchedule) { mutableStateOf((oldSchedule?.monthDay ?: 1).toString()) }
    var ordinal by remember(existing, oldSchedule) { mutableIntStateOf(oldSchedule?.weekdayOrdinal ?: 2) }
    var weekday by remember(existing, oldSchedule) { mutableIntStateOf(oldSchedule?.weekday ?: 6) }
    var reminder by remember(existing) { mutableStateOf(existing?.reminderEnabled ?: false) }
    var reminderTime by remember(existing) { mutableStateOf(existing?.reminderMinuteOfDay?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "20:00") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(onDismissRequest = onDismiss, containerColor = Panel,
        title = { Text(if (existing == null) "새 습관 만들기" else "습관 수정", color = Color.White) },
        text = {
            Column(Modifier.heightIn(max = 570.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("습관 이름") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(emoji, { emoji = it }, label = { Text("아이콘 이모지") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next), modifier = Modifier.fillMaxWidth())
                Text("습관 색상", color = Muted, fontSize = 12.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    HabitColors.forEach { hex ->
                        Box(Modifier.size(27.dp).background(accentColor(hex), CircleShape)
                            .border(if (accentHex == hex) 3.dp else 1.dp, if (accentHex == hex) Color.White else Color(0xFF343A45), CircleShape)
                            .clickable { accentHex = hex })
                    }
                }
                Text("습관 기간", color = Color.White, fontWeight = FontWeight.Bold)
                DateChoice("시작 날짜", startDate) { startDate = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("끝 날짜 설정", color = Color.White, modifier = Modifier.weight(1f))
                    Switch(hasEndDate, { hasEndDate = it })
                }
                if (hasEndDate) DateChoice("끝 날짜", endDate) { endDate = it }
                StageTaskEditor("MINI · 작은 실천", miniTasks, miniCondition, { miniTasks = it }, { miniCondition = it })
                StageTaskEditor("MORE · 보통 실천", moreTasks, moreCondition, { moreTasks = it }, { moreCondition = it })
                StageTaskEditor("MAX · 충분한 실천", maxTasks, maxCondition, { maxTasks = it }, { maxCondition = it })
                Text("반복 일정", color = Color.White, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("매일" to "DAILY", "매주" to "WEEKLY", "N주" to "EVERY_N_WEEKS", "N개월" to "EVERY_N_MONTHS").forEach { (label, code) ->
                        FilterChip(selected = frequency == code, onClick = { frequency = code }, label = { Text(label, fontSize = 10.sp) })
                    }
                }
                if (frequency == "EVERY_N_WEEKS" || frequency == "EVERY_N_MONTHS") OutlinedTextField(interval, { interval = it.filter { char -> char.isDigit() }.take(2) }, label = { Text(if (frequency == "EVERY_N_WEEKS") "몇 주마다" else "몇 개월마다") }, singleLine = true)
                if (frequency == "WEEKLY" || frequency == "EVERY_N_WEEKS") {
                    Text("반복할 요일 (여러 개 선택 가능)", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { (1..4).forEach { day -> DayChip(day, weekdays, { weekdays = toggleDay(weekdays, day) }) } }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { (5..7).forEach { day -> DayChip(day, weekdays, { weekdays = toggleDay(weekdays, day) }) } }
                }
                if (frequency == "EVERY_N_MONTHS") {
                    Text("월간 날짜 규칙", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("날짜" to "DAY_OF_MONTH", "말일" to "LAST_DAY", "몇째 주" to "NTH_WEEKDAY").forEach { (label, code) ->
                            FilterChip(selected = monthlyMode == code, onClick = { monthlyMode = code }, label = { Text(label, fontSize = 10.sp) })
                        }
                    }
                    when (monthlyMode) {
                        "DAY_OF_MONTH" -> OutlinedTextField(monthDay, { monthDay = it.filter { char -> char.isDigit() }.take(2) }, label = { Text("매월 며칠 (1–31)") }, singleLine = true)
                        "NTH_WEEKDAY" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { (1..5).forEach { n -> FilterChip(ordinal == n, { ordinal = n }, label = { Text("${n}째", fontSize = 10.sp) }) } }
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { (1..7).forEach { day -> FilterChip(weekday == day, { weekday = day }, label = { Text(WeekdayNames[day - 1], fontSize = 10.sp) }) } }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("♢", color = if (reminder) Blue else Muted, fontSize = 22.sp)
                    Text("  습관 알림", color = Color.White, modifier = Modifier.weight(1f))
                    Switch(reminder, { reminder = it })
                }
                if (reminder) OutlinedTextField(reminderTime, { reminderTime = it.take(5) }, label = { Text("알림 시간 (HH:mm)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = Orange, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val timeParts = reminderTime.split(":")
                val hour = timeParts.getOrNull(0)?.toIntOrNull(); val minute = timeParts.getOrNull(1)?.toIntOrNull()
                val reminderMinute = if (reminder && hour != null && minute != null && hour in 0..23 && minute in 0..59) hour * 60 + minute else null
                val parsedInterval = interval.toIntOrNull()
                val parsedMonthDay = monthDay.toIntOrNull()
                val parsedStart = runCatching { LocalDate.parse(startDate) }.getOrNull()
                val parsedEnd = if (hasEndDate) runCatching { LocalDate.parse(endDate) }.getOrNull() else null
                when {
                    name.isBlank() -> error = "습관 이름을 입력해주세요."
                    parsedStart == null -> error = "시작 날짜를 확인해주세요."
                    existing == null && !hasEndDate -> error = "새 습관은 끝 날짜를 설정해주세요."
                    hasEndDate && (parsedEnd == null || parsedEnd.isBefore(parsedStart)) -> error = "끝 날짜는 시작 날짜와 같거나 이후여야 해요."
                    miniTasks.none { it.text.isNotBlank() } || moreTasks.none { it.text.isNotBlank() } || maxTasks.none { it.text.isNotBlank() } -> error = "MINI·MORE·MAX 각 단계에 실행 항목을 하나 이상 입력해주세요."
                    (frequency == "WEEKLY" || frequency == "EVERY_N_WEEKS") && weekdays.isEmpty() -> error = "반복할 요일을 하나 이상 선택해주세요."
                    frequency == "EVERY_N_MONTHS" && (parsedInterval == null || parsedInterval !in 1..24) -> error = "반복 간격은 1–24개월로 입력해주세요."
                    frequency == "EVERY_N_WEEKS" && (parsedInterval == null || parsedInterval !in 1..52) -> error = "반복 간격은 1–52주로 입력해주세요."
                    frequency == "EVERY_N_MONTHS" && monthlyMode == "DAY_OF_MONTH" && (parsedMonthDay == null || parsedMonthDay !in 1..31) -> error = "날짜는 1–31 사이로 입력해주세요."
                    reminder && reminderMinute == null -> error = "알림 시간을 HH:mm 형식으로 입력해주세요."
                    else -> {
                        val today = LocalDate.now().toString()
                        val entity = (existing ?: HabitEntity(name = name, emoji = emoji, mini = "", more = "", max = "", createdOn = today)).copy(
                            name = name.trim(), emoji = emoji.ifBlank { "🌱" },
                            startDate = parsedStart.toString(), endDate = parsedEnd?.toString(), accentColorHex = accentHex,
                            mini = legacyStageSummary(miniTasks, miniCondition), more = legacyStageSummary(moreTasks, moreCondition), max = legacyStageSummary(maxTasks, maxCondition),
                            miniTasksJson = encodeTasks(miniTasks), moreTasksJson = encodeTasks(moreTasks), maxTasksJson = encodeTasks(maxTasks),
                            miniCondition = miniCondition, moreCondition = moreCondition, maxCondition = maxCondition,
                            reminderEnabled = reminder, reminderMinuteOfDay = reminderMinute
                        )
                        val schedule = ScheduleEntity(
                            habitId = entity.id, effectiveFrom = if (existing == null) parsedStart.toString() else today,
                            frequency = when (frequency) { "WEEKLY" -> "WEEKLY"; "EVERY_N_WEEKS" -> "EVERY_N_WEEKS"; "EVERY_N_MONTHS" -> "EVERY_N_MONTHS"; else -> "DAILY" },
                            interval = if (frequency == "DAILY" || frequency == "WEEKLY") 1 else parsedInterval ?: 1,
                            weekdays = weekdays.sorted().joinToString(","), monthlyMode = monthlyMode,
                            monthDay = parsedMonthDay ?: 1, weekdayOrdinal = ordinal, weekday = weekday
                        )
                        onSave(entity, schedule)
                    }
                }
            }) { Text("저장") }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}

private fun toggleDay(days: Set<Int>, day: Int): Set<Int> = if (day in days) days - day else days + day

@Composable
private fun DateChoice(label: String, isoDate: String, onDate: (String) -> Unit) {
    val context = LocalContext.current
    val date = runCatching { LocalDate.parse(isoDate) }.getOrElse { LocalDate.now() }
    OutlinedButton(onClick = {
        DatePickerDialog(context, { _, year, month, day -> onDate(LocalDate.of(year, month + 1, day).toString()) }, date.year, date.monthValue - 1, date.dayOfMonth).show()
    }, modifier = Modifier.fillMaxWidth()) {
        Text("$label  ·  ${date.toString().replace('-', '.')}")
    }
}

@Composable
private fun StageTaskEditor(title: String, tasks: List<HabitTask>, condition: String, onTasks: (List<HabitTask>) -> Unit, onCondition: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilterChip(condition == "ALL", { onCondition("ALL") }, label = { Text("모두 (AND)", fontSize = 11.sp) })
            FilterChip(condition == "ANY", { onCondition("ANY") }, label = { Text("하나 이상 (OR)", fontSize = 11.sp) })
        }
        tasks.forEachIndexed { index, task ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(task.text, { text ->
                    onTasks(tasks.toMutableList().also { it[index] = task.copy(text = text) })
                }, label = { Text("실행 항목 ${index + 1}") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next), modifier = Modifier.weight(1f))
                TextButton(onClick = { onTasks(tasks.filterIndexed { i, _ -> i != index }) }) { Text("삭제", color = Muted) }
            }
        }
        TextButton(onClick = { onTasks(tasks + HabitTask(text = "")) }) { Text("＋ 실행 항목 추가") }
    }
}

private fun legacyStageSummary(tasks: List<HabitTask>, condition: String): String {
    val valid = tasks.map { it.text.trim() }.filter { it.isNotBlank() }
    if (condition == "ANY") return valid.joinToString(" / ") + if (valid.size > 1) " 중 1개 이상" else ""
    return valid.joinToString(" + ")
}

@Composable private fun DayChip(day: Int, selected: Set<Int>, onClick: () -> Unit) {
    FilterChip(day in selected, onClick, label = { Text(WeekdayNames[day - 1], fontSize = 10.sp) })
}

@Composable
private fun HabitDetailScreen(habit: HabitEntity, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, month: YearMonth,
                              onMonth: (Long) -> Unit, onDate: (LocalDate) -> Unit, onBack: () -> Unit) {
    var section by remember { mutableIntStateOf(0) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("‹  습관으로", color = Blue, modifier = Modifier.clickable { onBack() }); Text("${habit.emoji}  ${habit.name}", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
        item { Row { listOf("달력", "기록 목록", "통계").forEachIndexed { i, title -> TextButton(onClick = { section = i }) { Text(title, color = if (section == i) Blue else Muted) } } } }
        when (section) {
            0 -> {
                item { Card(colors = CardDefaults.cardColors(containerColor = Panel)) { Column(Modifier.padding(14.dp)) { MonthCalendar(habit, schedules, logs, month, onMonth, onDate) } } }
                item { Text("날짜를 누르면 기록을 확인하거나 수정할 수 있어요.", color = Muted, fontSize = 12.sp) }
            }
            1 -> {
                if (logs.isEmpty()) item { Text("아직 기록이 없어요.", color = Muted) }
                items(logs.sortedByDescending { it.date }, key = { it.id }) { log ->
                    Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.fillMaxWidth().clickable { onDate(LocalDate.parse(log.date)) }) {
                        Column(Modifier.padding(15.dp)) { Text("${log.date}  ·  ${log.level}", color = Color.White, fontWeight = FontWeight.Bold); if (log.note.isNotBlank()) Text(log.note, color = Muted) }
                    }
                }
            }
            else -> item { HabitStatsCard(habit, schedules, logs) }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun StatsScreen(habits: List<HabitEntity>, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, onHabit: (HabitEntity) -> Unit, onReorder: (String, String) -> Unit) {
    val listState = rememberLazyListState()
    val habitIds = habits.map { it.id }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("실천 통계", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("꾸준함은 기록에서 보여요.", color = Muted) }
        val activeHabits = habits.associateBy { it.id }
        val activeIds = activeHabits.keys
        val periodLogs = logs.filter { entry -> activeHabits[entry.habitId]?.let { isWithinPeriod(it, LocalDate.parse(entry.date)) } == true }
        val activeLogs = periodLogs.filter { it.level != "SKIP" }
        item { Card(colors = CardDefaults.cardColors(containerColor = Blue), shape = RoundedCornerShape(20.dp)) { Column(Modifier.padding(20.dp)) { Text("전체 실천 기록", color = Color.White); Text("${activeLogs.size}회", color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black); Text("${habits.size}개 습관 · SKIP ${periodLogs.count { it.level == "SKIP" }}회", color = Color.White.copy(alpha = .8f)) } } }
        items(habits, key = { it.id }) { habit -> Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.animateItemPlacement().fillMaxWidth().dragToReorder(habit.id, listState, habitIds, horizontal = false, onMove = onReorder).clickable { onHabit(habit) }) { Column(Modifier.padding(16.dp)) { Text("${habit.emoji}  ${habit.name}", color = Color.White, fontWeight = FontWeight.Bold); val rows = periodLogs.filter { it.habitId == habit.id }; Text("${rows.count { it.level != "SKIP" }}회 실천 · MINI ${rows.count { it.level == "MINI" }} · MORE ${rows.count { it.level == "MORE" }} · MAX ${rows.count { it.level == "MAX" }} · SKIP ${rows.count { it.level == "SKIP" }}", color = Muted, fontSize = 12.sp); Text("예정일 실천률 ${completionRate(habit, schedules.filter { it.habitId == habit.id }, rows)}%", color = Blue) } } }
    }
}

@Composable private fun HabitStatsCard(habit: HabitEntity, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>) {
    val inPeriodLogs = logs.filter { isWithinPeriod(habit, LocalDate.parse(it.date)) }
    val total = inPeriodLogs.size.coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = Blue)) { Column(Modifier.padding(18.dp)) { Text("실천 횟수", color = Color.White); Text("${inPeriodLogs.count { it.level != "SKIP" }}회", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold); Text("예정일 실천률 ${completionRate(habit, schedules, inPeriodLogs)}%", color = Color.White) } }
        listOf("MINI" to Green, "MORE" to Blue, "MAX" to Orange, "SKIP" to Muted).forEach { (level, color) ->
            val count = inPeriodLogs.count { it.level == level }
            Row(verticalAlignment = Alignment.CenterVertically) { Text(level, color = color, modifier = Modifier.width(56.dp)); LinearProgressIndicator(progress = { count.toFloat() / total }, modifier = Modifier.weight(1f).height(8.dp), color = color, trackColor = Panel); Text("  ${count}회", color = Color.White) }
        }
    }
}

private fun completionRate(habit: HabitEntity, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>): Int {
    if (schedules.isEmpty()) return 0
    val start = runCatching { LocalDate.parse(habit.startDate) }.getOrElse { LocalDate.now() }
    val scheduleEnd = habit.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
    val end = minOf(scheduleEnd, LocalDate.now())
    if (end.isBefore(start)) return 0
    var planned = 0; var done = 0
    var date = start
    val byDate = logs.associateBy { it.date }
    while (!date.isAfter(end)) {
        if (isScheduled(scheduleForDate(schedules, date), date)) {
            planned++
            if (byDate[date.toString()]?.level in listOf("MINI", "MORE", "MAX")) done++
        }
        date = date.plusDays(1)
    }
    return if (planned == 0) 0 else done * 100 / planned
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun HabitsScreen(habits: List<HabitEntity>, schedules: List<ScheduleEntity>, logs: List<DailyLogEntity>, onOpen: (HabitEntity) -> Unit, onEdit: (HabitEntity) -> Unit,
                         onAdd: () -> Unit, onArchive: (HabitEntity) -> Unit, onExport: () -> Unit, onImport: () -> Unit, onReorder: (String, String) -> Unit) {
    val listState = rememberLazyListState()
    val habitIds = habits.map { it.id }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("내 습관", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold); Text("작게 시작해서 나만의 리듬을 만들어요.", color = Muted) }
        item { Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) { Text("＋  습관 추가") } }
        items(habits, key = { it.id }) { habit ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), modifier = Modifier.animateItemPlacement().fillMaxWidth().dragToReorder(habit.id, listState, habitIds, horizontal = false, onMove = onReorder)) {
                Column(Modifier.padding(16.dp)) {
                    Text("${habit.emoji}  ${habit.name}", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpen(habit) })
                    Text("MINI  ${taskSummary(habit, "MINI")}\nMORE  ${taskSummary(habit, "MORE")}\nMAX  ${taskSummary(habit, "MAX")}", color = Muted, lineHeight = 20.sp, fontSize = 12.sp)
                    Text(periodLabel(habit), color = Muted, fontSize = 11.sp)
                    Text("반복  ${scheduleLabel(schedules.filter { it.habitId == habit.id }.lastOrNull { it.effectiveUntil == null })}", color = Blue, fontSize = 12.sp)
                    Text(if (habit.reminderEnabled) "알림 ${habit.reminderMinuteOfDay?.let { "%02d:%02d".format(it / 60, it % 60) } ?: "설정됨"}" else "알림 꺼짐", color = Muted, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { onEdit(habit) }) { Text("수정") }
                        TextButton(onClick = { onArchive(habit) }) { Text("▣ 보관") }
                    }
                }
            }
        }
        item { HorizontalDivider(color = Panel); Text("데이터 백업", color = Color.White, fontWeight = FontWeight.Bold); Text("백업 파일은 이 기기에서만 저장하거나 가져옵니다.", color = Muted, fontSize = 12.sp) }
        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f)) { Text("백업 내보내기") }; OutlinedButton(onClick = onImport, modifier = Modifier.weight(1f)) { Text("백업 가져오기") } } }
    }
}

private fun scheduleLabel(schedule: ScheduleEntity?): String {
    if (schedule == null) return "설정 없음"
    val weekdays = schedule.weekdays.split(',').mapNotNull { it.toIntOrNull() }.sorted().joinToString("·") { WeekdayNames.getOrElse(it - 1) { "?" } }
    return when (schedule.frequency) {
        "DAILY" -> "매일"
        "WEEKLY" -> "매주 $weekdays"
        "EVERY_N_WEEKS" -> "${schedule.interval}주마다 $weekdays"
        "EVERY_N_MONTHS" -> {
            val prefix = if (schedule.interval == 1) "매월" else "${schedule.interval}개월마다"
            val pattern = when (schedule.monthlyMode) {
                "LAST_DAY" -> "말일"
                "NTH_WEEKDAY" -> "${listOf("", "첫째", "둘째", "셋째", "넷째", "다섯째").getOrElse(schedule.weekdayOrdinal) { "" }} ${WeekdayNames.getOrElse(schedule.weekday - 1) { "" }}요일"
                else -> "${schedule.monthDay}일"
            }
            "$prefix $pattern"
        }
        else -> "반복 일정"
    }
}

@Composable private fun EmptyHabits(onAdd: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) { Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { Text("🌱", fontSize = 36.sp); Text("첫 습관을 만들어볼까요?", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text("아주 작은 MINI부터 정해도 충분해요.", color = Muted); Button(onClick = onAdd) { Text("습관 만들기") } } }
}

private fun scheduleNextReminder(context: Context, habit: HabitEntity, schedules: List<ScheduleEntity>) {
    if (!habit.reminderEnabled || habit.reminderMinuteOfDay == null) return
    val today = LocalDate.now(); val minute = habit.reminderMinuteOfDay
    val firstDate = maxOf(today, runCatching { LocalDate.parse(habit.startDate) }.getOrDefault(today))
    val now = System.currentTimeMillis()
    val nextDate = (0..800).asSequence().map { firstDate.plusDays(it.toLong()) }.firstOrNull { date ->
        val time = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + minute * 60_000L
        time > now && isWithinPeriod(habit, date) && isScheduled(scheduleForDate(schedules, date), date)
    } ?: return
    val at = nextDate.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + minute * 60_000L
    val intent = Intent(context, ReminderReceiver::class.java).putExtra("habitId", habit.id).putExtra("name", habit.name).putExtra("reminderDate", nextDate.toString())
    val pending = PendingIntent.getBroadcast(context, habit.id.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
}

private fun cancelReminder(context: Context, id: String) {
    val pending = PendingIntent.getBroadcast(context, id.hashCode(), Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
}

private suspend fun refreshReminders(context: Context) {
    val dao = HabitDatabase.get(context).dao()
    val habits = dao.allHabits()
    habits.forEach { cancelReminder(context, it.id) }
    habits.filter { !it.archived && it.reminderEnabled }.forEach { scheduleNextReminder(context, it, dao.schedulesFor(it.id)) }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getStringExtra("habitId") ?: return
        val reminderDate = intent.getStringExtra("reminderDate")?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val db = HabitDatabase.get(context)
                val dao = db.dao()
                val habit = dao.allHabits().find { it.id == habitId }
                if (habit == null || habit.archived || !habit.reminderEnabled) {
                    cancelReminder(context, habitId)
                    return@launch
                }
                val today = LocalDate.now()
                if (reminderDate == today) {
                    val log = dao.logFor(habitId, reminderDate.toString())
                    val alreadyPracticed = log?.level in setOf("MINI", "MORE", "MAX")
                    if (!alreadyPracticed) showHabitReminder(context, habit, reminderDate)
                }
                scheduleNextReminder(context, habit, dao.schedulesFor(habitId))
            } finally {
                pending.finish()
            }
        }
    }

    private fun showHabitReminder(context: Context, habit: HabitEntity, date: LocalDate) {
        val open = Intent(context, MainActivity::class.java)
            .putExtra("recordHabitId", habit.id)
            .putExtra("recordDate", date.toString())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val content = PendingIntent.getActivity(context, habit.id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(android.app.NotificationChannel("habits", "습관 알림", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        }
        val notification = android.app.Notification.Builder(context, "habits")
            .setSmallIcon(R.drawable.ic_stairs)
            .setContentTitle("${habit.name} 실천 시간이에요")
            .setContentText("눌러서 오늘의 실천을 기록해보세요.")
            .setContentIntent(content)
            .setAutoCancel(true)
            .build()
        manager.notify(habit.id.hashCode(), notification)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val db = HabitDatabase.get(context)
                db.dao().allHabits().filter { !it.archived && it.reminderEnabled }.forEach { habit -> scheduleNextReminder(context, habit, db.dao().schedulesFor(habit.id)) }
            } finally { pending.finish() }
        }
    }
}
