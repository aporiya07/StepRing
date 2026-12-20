package app.stepring.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF0F7B6C)
val TealBright = Color(0xFF2CC9A8)
val TrackGrey = Color(0xFFE3E7EB)
val Ink = Color(0xFF1B1F24)
val Muted = Color(0xFF66707A)
val Warn = Color(0xFFB3541E)

val StepRingColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    secondary = TealBright,
    background = Color(0xFFF7F8FA),
    surface = Color.White,
    onBackground = Ink,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFF2F4),
    onSurfaceVariant = Muted,
)

@Composable
fun StepRingTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = StepRingColors, content = content)
}
