package app.stepring.ui

import app.stepring.data.UserSettings
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

private val intFormat: NumberFormat get() = NumberFormat.getIntegerInstance()

fun fmtInt(n: Long): String = intFormat.format(n)
fun fmtInt(n: Int): String = intFormat.format(n)

const val CM_PER_INCH = 2.54f
const val KG_PER_LB = 0.45359237f

fun formatDistance(metres: Double, imperial: Boolean): String =
    if (imperial) String.format(Locale.getDefault(), "%.2f mi", metres / 1609.344)
    else String.format(Locale.getDefault(), "%.2f km", metres / 1000.0)

fun formatCalories(kcal: Double): String = "${fmtInt(kcal.roundToInt())} kcal"

fun formatStride(s: UserSettings): String {
    val m = s.strideMetres
    val value = if (s.imperial) "${(m * 100 / CM_PER_INCH).roundToInt()} in" else "${(m * 100).roundToInt()} cm"
    val how = when {
        s.strideCm != null -> "measured"
        s.heightCm != null -> "estimated from height"
        else -> "average"
    }
    return "$value ($how)"
}

/** Parses a number typed with either a dot or a comma. */
fun parseNumber(text: String): Float? = text.trim().replace(',', '.').toFloatOrNull()
