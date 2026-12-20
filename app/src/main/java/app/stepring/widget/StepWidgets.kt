package app.stepring.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.stepring.MainActivity
import app.stepring.StepRingApp
import app.stepring.data.UserSettings
import app.stepring.ui.StepRingColors
import app.stepring.ui.Teal
import app.stepring.ui.TealBright
import app.stepring.ui.TrackGrey
import app.stepring.ui.fmtInt
import app.stepring.ui.formatCalories
import app.stepring.ui.formatDistance
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** Today's numbers as the widget shows them. Read only from Room and DataStore. */
private data class WidgetData(val steps: Long, val settings: UserSettings)

/**
 * The widget never queries a step source: it shows the app's own saved total
 * for today, which the sync job and the open app keep up to date.
 */
private fun widgetData(context: Context): Flow<WidgetData> {
    val app = context.applicationContext as StepRingApp
    val today = LocalDate.now().toString()
    return combine(app.database.dao().dailyFlow(today), app.settings.settings) { total, s ->
        WidgetData(total?.steps ?: 0L, s)
    }
}

/** Glance sessions stay alive for a while, so collect the flow instead of reading once. */
private abstract class StepWidgetBase : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = widgetData(context)
        val initial = data.first()
        provideContent {
            val current by data.collectAsState(initial)
            GlanceTheme(colors = WidgetColors) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .appWidgetBackground()
                        .background(GlanceTheme.colors.surface)
                        .cornerRadius(20.dp)
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    Content(current)
                }
            }
        }
    }

    @Composable
    abstract fun Content(data: WidgetData)
}

/** 2x2: the ring with today's steps and "of <goal>". */
private class RingWidget : StepWidgetBase() {
    @Composable
    override fun Content(data: WidgetData) {
        val goal = data.settings.goal
        Box(modifier = GlanceModifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
            Image(
                provider = ImageProvider(ringBitmap(data.steps, goal, LocalContext.current)),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = GlanceModifier.fillMaxSize(),
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    fmtInt(data.steps),
                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                )
                Text(
                    "of ${fmtInt(goal)}",
                    style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            }
        }
    }
}

/** 4x1: steps, distance and calories in one strip. Calories only when weight is set. */
private class StripWidget : StepWidgetBase() {
    @Composable
    override fun Content(data: WidgetData) {
        val s = data.settings
        val kcal = s.caloriesKcal(data.steps)
        Row(
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Stat(fmtInt(data.steps), "steps", GlanceModifier.defaultWeight())
            Stat(formatDistance(s.distanceMetres(data.steps), s.imperial), "distance", GlanceModifier.defaultWeight())
            if (kcal != null) {
                Spacer(GlanceModifier.width(4.dp))
                Stat(formatCalories(kcal), "calories", GlanceModifier.defaultWeight())
            }
        }
    }

    @Composable
    private fun Stat(value: String, label: String, modifier: GlanceModifier) {
        Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface))
            Text(label, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
        }
    }
}

/** The app is light-only for now, so the widget uses the same scheme in both modes. */
private val WidgetColors = ColorProviders(light = StepRingColors, dark = StepRingColors)

/** Glance has no Canvas composable: draw the ring like ui/Ring.kt into a bitmap. */
private fun ringBitmap(steps: Long, goal: Int, context: Context): Bitmap {
    val px = (120 * context.resources.displayMetrics.density).toInt().coerceAtLeast(120)
    val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val stroke = px * 0.09f
    val inset = stroke / 2
    val rect = RectF(inset, inset, px - inset, px - inset)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = stroke
    }

    paint.color = TrackGrey.toArgb()
    canvas.drawArc(rect, 0f, 360f, false, paint)

    val progress = if (goal > 0) steps.toFloat() / goal else 0f
    paint.strokeCap = Paint.Cap.ROUND
    val firstLap = progress.coerceIn(0f, 1f)
    if (firstLap > 0f) {
        paint.color = Teal.toArgb()
        canvas.drawArc(rect, -90f, 360f * firstLap, false, paint)
    }
    if (progress > 1f) {
        paint.color = TealBright.toArgb()
        canvas.drawArc(rect, -90f, 360f * (progress - 1f).coerceAtMost(1f), false, paint)
    }
    return bitmap
}

class RingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RingWidget()
}

class StripWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StripWidget()
}

object StepWidgets {
    /** Redraws every placed Step Ring widget from the saved total. */
    suspend fun updateAll(context: Context) {
        runCatching {
            RingWidget().updateAll(context)
            StripWidget().updateAll(context)
        }
    }
}
