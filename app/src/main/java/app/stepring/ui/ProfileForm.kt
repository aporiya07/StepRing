package app.stepring.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.stepring.data.UserSettings
import kotlin.math.roundToInt

/**
 * Editable copy of the user's inputs. Holds text as typed and converts to
 * metric only when read. Shared by the welcome form and settings.
 */
class ProfileFormState(initial: UserSettings, imperialDefault: Boolean) {
    var imperial by mutableStateOf(if (initial.welcomeDone) initial.imperial else imperialDefault)
        private set

    var heightCm by mutableStateOf(initial.heightCm?.let { it.roundToInt().toString() } ?: "")
    var heightFt by mutableStateOf("")
    var heightIn by mutableStateOf("")
    var weight by mutableStateOf("")
    var stride by mutableStateOf("")
    var goal by mutableStateOf(initial.goal.toString())

    init {
        initial.heightCm?.let { setImperialHeight(it) }
        weight = initial.weightKg?.let { kg -> (if (imperial) kg / KG_PER_LB else kg).roundToInt().toString() } ?: ""
        stride = initial.strideCm?.let { cm -> (if (imperial) cm / CM_PER_INCH else cm).roundToInt().toString() } ?: ""
    }

    private fun setImperialHeight(cm: Float) {
        val totalIn = (cm / CM_PER_INCH).roundToInt()
        heightFt = (totalIn / 12).toString()
        heightIn = (totalIn % 12).toString()
    }

    fun switchUnits(toImperial: Boolean) {
        if (toImperial == imperial) return
        val h = heightValueCm()
        val w = weightValueKg()
        val s = strideValueCm()
        imperial = toImperial
        h?.let { heightCm = it.roundToInt().toString(); setImperialHeight(it) }
        weight = w?.let { (if (imperial) it / KG_PER_LB else it).roundToInt().toString() } ?: weight
        stride = s?.let { (if (imperial) it / CM_PER_INCH else it).roundToInt().toString() } ?: stride
    }

    fun heightValueCm(): Float? = if (imperial) {
        val ft = parseNumber(heightFt)
        val inch = parseNumber(heightIn) ?: 0f
        ft?.let { (it * 12 + inch) * CM_PER_INCH }
    } else parseNumber(heightCm)

    fun weightValueKg(): Float? = parseNumber(weight)?.let { if (imperial) it * KG_PER_LB else it }
    fun strideValueCm(): Float? = parseNumber(stride)?.let { if (imperial) it * CM_PER_INCH else it }
    fun goalValue(): Int? = goal.filter { it.isDigit() }.toIntOrNull()

    val heightHint: String?
        get() = rangeHint(heightValueCm(), UserSettings.HEIGHT_RANGE, if (imperial) "3 ft 3 in to 8 ft 2 in" else "100 to 250 cm")
    val weightHint: String?
        get() = rangeHint(weightValueKg(), UserSettings.WEIGHT_RANGE, if (imperial) "55 to 550 lb" else "25 to 250 kg")
    val strideHint: String?
        get() = rangeHint(strideValueCm(), UserSettings.STRIDE_RANGE, if (imperial) "12 to 47 in" else "30 to 120 cm")
    val goalHint: String?
        get() {
            val g = goalValue() ?: return "Enter a goal between 1,000 and 50,000"
            return if (g in UserSettings.GOAL_RANGE) null else "Pick a goal between 1,000 and 50,000"
        }

    private fun rangeHint(v: Float?, range: ClosedFloatingPointRange<Float>, words: String): String? =
        if (v == null || v in range) null else "Usually $words"

    val profileValid: Boolean get() = heightHint == null && weightHint == null && strideHint == null
    val goalValid: Boolean get() = goalHint == null

    /** Values to save. Blank fields are skipped; out-of-range ones are not saved. */
    fun heightToSave() = heightValueCm()?.takeIf { it in UserSettings.HEIGHT_RANGE }
    fun weightToSave() = weightValueKg()?.takeIf { it in UserSettings.WEIGHT_RANGE }
    fun strideToSave() = strideValueCm()?.takeIf { it in UserSettings.STRIDE_RANGE }
}

@Composable
fun UnitsPicker(state: ProfileFormState) {
    Text("Units", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(6.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = !state.imperial,
            onClick = { state.switchUnits(false) },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
        ) { Text("km, cm, kg") }
        SegmentedButton(
            selected = state.imperial,
            onClick = { state.switchUnits(true) },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
        ) { Text("miles, ft, lb") }
    }
}

@Composable
fun AboutYouFields(state: ProfileFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        UnitsPicker(state)

        if (state.imperial) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(state.heightFt, { state.heightFt = it }, "Height, ft", null, Modifier.weight(1f))
                NumberField(state.heightIn, { state.heightIn = it }, "in", null, Modifier.weight(1f))
            }
            state.heightHint?.let { HintText(it) }
        } else {
            NumberField(state.heightCm, { state.heightCm = it }, "Height, cm", state.heightHint)
        }
        Text("Used to estimate your stride. You can skip it.", style = MaterialTheme.typography.bodySmall, color = Muted)

        NumberField(
            state.weight, { state.weight = it },
            if (state.imperial) "Weight, lb" else "Weight, kg", state.weightHint,
        )
        Text("Used for calories. Skip it and calories stay hidden.", style = MaterialTheme.typography.bodySmall, color = Muted)

        NumberField(
            state.stride, { state.stride = it },
            if (state.imperial) "Stride, in (optional)" else "Stride, cm (optional)", state.strideHint,
        )
        MeasureStrideHelper(state)
    }
}

@Composable
private fun MeasureStrideHelper(state: ProfileFormState) {
    var expanded by remember { mutableStateOf(false) }
    var walked by remember { mutableStateOf("") }
    if (!expanded) {
        TextButton(onClick = { expanded = true }) { Text("Measure it") }
        return
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Walk 10 normal steps, then measure the distance from start to finish.")
            NumberField(walked, { walked = it }, if (state.imperial) "Distance for 10 steps, ft" else "Distance for 10 steps, m", null)
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    val d = parseNumber(walked)
                    if (d != null && d > 0) {
                        // ft -> in, or m -> cm, then divide by 10 steps
                        val perStep = if (state.imperial) d * 12f / 10f else d * 100f / 10f
                        state.stride = perStep.roundToInt().toString()
                        expanded = false
                    }
                }) { Text("Use it") }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = { expanded = false }) { Text("Cancel") }
            }
        }
    }
}

@Composable
fun GoalFields(state: ProfileFormState) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(6_000, 8_000, 10_000).forEach { g ->
                FilterChip(
                    selected = state.goalValue() == g,
                    onClick = { state.goal = g.toString() },
                    label = { Text(fmtInt(g)) },
                )
            }
        }
        NumberField(state.goal, { state.goal = it }, "Steps a day", state.goalHint, decimal = false)
    }
}

@Composable
fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    hint: String?,
    modifier: Modifier = Modifier.fillMaxWidth(),
    decimal: Boolean = true,
) {
    Column(modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = { new -> onChange(new.filter { it.isDigit() || (decimal && (it == '.' || it == ',')) }.take(6)) },
            label = { Text(label) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        hint?.let { HintText(it) }
    }
}

@Composable
fun HintText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = Warn, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
}
