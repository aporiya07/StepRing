package app.stepring.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.stepring.check.CountingPath
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** One screen around the ring. Everything here is read or calculated; nothing is editable. */
@Composable
fun MainScreen(vm: StepViewModel) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsState()
    val phone by vm.phone.collectAsState()
    val day by vm.day.collectAsState()
    val hcGranted by vm.hcGranted.collectAsState()
    val s = settings ?: return

    val steps = day.steps ?: 0L

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .pointerInput(day.date) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onHorizontalDrag = { _, dx -> total += dx },
                    onDragEnd = {
                        if (total > 120 && day.canGoBack) vm.previousDay()
                        if (total < -120 && day.canGoForward) vm.nextDay()
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Step Ring", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.navigate(Screen.SETTINGS) }) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        }

        // Day switcher
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.previousDay() }, enabled = day.canGoBack) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Earlier day")
            }
            Text(dayLabel(day.date), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.nextDay() }, enabled = day.canGoForward) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Later day")
            }
        }

        Spacer(Modifier.height(8.dp))
        StepsRing(steps = steps, goal = s.goal, modifier = Modifier.padding(horizontal = 24.dp))
        if (!day.isToday && day.steps == null) {
            Text("No steps recorded for this day.", color = Muted, modifier = Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat("Distance", formatDistance(s.distanceMetres(steps), s.imperial), Modifier.weight(1f))
            val kcal = s.caloriesKcal(steps)
            if (kcal != null) {
                Stat("Calories", formatCalories(kcal), Modifier.weight(1f))
            } else {
                Stat("Calories", "Add your weight", Modifier.weight(1f), muted = true, onClick = { vm.navigate(Screen.SETTINGS) })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Distance and calories are estimates from your steps, stride (${formatStride(s)}) and weight.",
            style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
        )

        // Things that stop counting, shown as a note, never as a nag on every launch
        Spacer(Modifier.height(16.dp))
        when {
            phone.path == CountingPath.NONE -> Notice("This phone has no step sensor, so steps can't be counted here.")
            !phone.activityAllowed -> Notice(
                "Physical activity isn't allowed, so the ring can't move as you walk.",
                "Open settings",
            ) { openAppSettings(context) }
            phone.path == CountingPath.HEALTH_CONNECT && !hcGranted -> Notice(
                "Health Connect steps aren't allowed, so steps taken while the app is closed are missed.",
                "Open Health Connect",
            ) { openHealthConnectSettings(context) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier, muted: Boolean = false, onClick: (() -> Unit)? = null) {
    Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = Muted)
            Spacer(Modifier.height(4.dp))
            if (onClick != null) {
                TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(value, style = MaterialTheme.typography.titleMedium)
                }
            } else {
                Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = if (muted) Muted else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Surface(shape = MaterialTheme.shapes.large, color = Color4Notice) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(text)
            if (action != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

private val Color4Notice = androidx.compose.ui.graphics.Color(0xFFFFF3E8)

private fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}
