package com.stefsav.muscutracker.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.stefsav.muscutracker.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_FINISHED_SHOWN = 3

private class WidgetColors(blue: Boolean) {
    val bg = Color(if (blue) 0xFF102A43 else 0xFFA81D17)
    val card = Color(if (blue) 0xFF1E4976 else 0xFFC4332A)
    val cream = Color(0xFFF6EAD1)
    val gold = Color(0xFFF7B500)
    val white = Color(0xFFFFFFFF)
}

class TodaySessionsWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val colors = WidgetColors(SessionLog.isBlueTheme(context))
        val active = SessionLog.active(context)
        val finished = SessionLog.today(context)
        val message: String? = null
        provideContent {
            WidgetContent(colors, active, finished, message)
        }
    }
}

class TodaySessionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodaySessionsWidget()
}

/** À appeler depuis l'appli quand l'état d'une séance change. */
object TodaySessionsWidgetUpdater {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            try {
                TodaySessionsWidget().updateAll(app)
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun WidgetContent(
    c: WidgetColors,
    active: ActiveSession?,
    finished: List<FinishedSession>,
    message: String? = null
) {
    val openIntent = android.content.Intent(
        androidx.glance.LocalContext.current,
        MainActivity::class.java
    ).apply {
        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val openApp = androidx.glance.appwidget.action.actionStartActivity(openIntent)

    fun style(color: Color, size: Int, bold: Boolean = false) = TextStyle(
        color = ColorProvider(color),
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
    )

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(c.bg))
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(openApp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Séances du jour",
                style = style(c.white, 15, bold = true),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRANCE)),
                style = style(c.cream, 12)
            )
        }

        if (!message.isNullOrBlank()) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ColorProvider(c.card))
                    .cornerRadius(10.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = message,
                    style = style(c.gold, 12, bold = true),
                    maxLines = 2
                )
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (active == null && finished.isEmpty()) {
            Text(
                text = "Aucune séance aujourd'hui. Touche pour démarrer.",
                style = style(c.cream, 13)
            )
            return@Column
        }

        if (active != null) {
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ColorProvider(c.card))
                    .cornerRadius(12.dp)
                    .padding(8.dp)
            ) {
                Text(
                    text = "● En cours · ${active.name}",
                    style = style(c.gold, 13, bold = true),
                    maxLines = 1
                )
                val since = active.startTime?.take(5)?.let { " · depuis $it" } ?: ""
                Text(
                    text = "${active.sets} séries · ${kg(active.volumeKg)}$since",
                    style = style(c.white, 12),
                    maxLines = 1
                )
                active.lastExercise?.let {
                    Text(text = "Dernier : $it", style = style(c.cream, 11), maxLines = 1)
                }
            }
            Spacer(modifier = GlanceModifier.height(6.dp))
        }

        finished.take(MAX_FINISHED_SHOWN).forEach { s ->
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ColorProvider(c.card))
                    .cornerRadius(12.dp)
                    .padding(8.dp)
            ) {
                Text(
                    text = "✓ ${s.name}",
                    style = style(c.white, 13, bold = true),
                    maxLines = 1
                )
                Text(
                    text = "${s.startTime.take(5)}–${s.endTime.take(5)} · ${duration(s.totalSec)}",
                    style = style(c.cream, 11),
                    maxLines = 1
                )
                Text(
                    text = "${s.sets} séries · ${kg(s.volumeKg)} · ${s.kcal} kcal",
                    style = style(c.white, 12),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.height(6.dp))
        }

        val hidden = finished.size - MAX_FINISHED_SHOWN
        if (hidden > 0) {
            Text(text = "+ $hidden autre(s) séance(s)", style = style(c.cream, 11))
        }
    }
}

private fun kg(v: Double): String = String.format(Locale.FRANCE, "%.0f kg", v)

private fun duration(totalSec: Int): String {
    val min = (totalSec / 60).coerceAtLeast(0)
    return if (min >= 60) String.format(Locale.FRANCE, "%dh%02d", min / 60, min % 60) else "$min min"
}
