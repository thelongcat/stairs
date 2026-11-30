package com.stairs.habit

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.glance.unit.dp
import androidx.glance.unit.sp
import androidx.glance.clickable
import androidx.glance.action.actionStartActivity
import java.time.LocalDate

class StairsWidget : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitWidget
}

object HabitWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val habits = loadHabits(context)
            val entries = loadEntries(context)
            val habit = habits.firstOrNull()
            val today = habit?.let { h -> entries.find { it.habitId == h.id && it.date == LocalDate.now().toString() } }
            Column(
                modifier = GlanceModifier.fillMaxSize().background(ColorProvider(android.graphics.Color.rgb(27, 32, 41)))
                    .clickable(actionStartActivity<MainActivity>()).padding(16.dp),
                verticalAlignment = androidx.glance.layout.VerticalAlignment.CenterVertically
            ) {
                Text("STAIRS  ·  MINI MORE MAX", style = TextStyle(color = ColorProvider(android.graphics.Color.rgb(155, 165, 181)), fontSize = 11.sp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${habit?.emoji ?: "🌱"}  ${habit?.name ?: "습관을 추가해보세요"}", style = TextStyle(color = ColorProvider(android.graphics.Color.White), fontSize = 18.sp))
                }
                Text(if (today == null) "오늘 기록하기  →" else "오늘 ${today.level} 달성!  ·  눌러서 앱 열기", style = TextStyle(color = ColorProvider(android.graphics.Color.rgb(121, 168, 255)), fontSize = 13.sp))
            }
        }
    }
}
