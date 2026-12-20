package app.stepring.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The round steps ring. Fills toward the goal; past 100% a second lap is
 * drawn on top in a brighter shade.
 */
@Composable
fun StepsRing(
    steps: Long,
    goal: Int,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 22.dp,
) {
    val target = if (goal > 0) steps.toFloat() / goal else 0f
    val progress by animateFloatAsState(targetValue = target, animationSpec = tween(700), label = "ring")

    Box(modifier = modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            val topLeft = Offset(inset, inset)

            drawArc(TrackGrey, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))

            val firstLap = progress.coerceIn(0f, 1f)
            if (firstLap > 0f) {
                drawArc(Teal, -90f, 360f * firstLap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            if (progress > 1f) {
                val secondLap = (progress - 1f).coerceAtMost(1f)
                drawArc(TealBright, -90f, 360f * secondLap, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(fmtInt(steps), fontSize = 52.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Text("of ${fmtInt(goal)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (target >= 1f) {
                Text("Goal reached", style = MaterialTheme.typography.labelLarge, color = Teal)
            }
        }
    }
}
