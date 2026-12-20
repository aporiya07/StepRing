package app.stepring.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.stepring.check.CountingPath
import app.stepring.check.HcStatus

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
    content()
}

/** Change any welcome answer, plus the permissions and the "About this phone" page. */
@Composable
fun SettingsScreen(vm: StepViewModel) {
    val phone by vm.phone.collectAsState()
    val settings by vm.settings.collectAsState()
    val s = settings ?: return
    val form = remember(s.welcomeDone) { ProfileFormState(s, phone.regionImperial) }
    var saved by remember { mutableStateOf(false) }

    BackHandler { vm.navigate(Screen.MAIN) }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        TopBar("Settings") { vm.navigate(Screen.MAIN) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Section("Daily goal") { GoalFields(form) }
            Section("About you") { AboutYouFields(form) }

            Spacer(Modifier.height(12.dp))
            Button(
                enabled = form.profileValid && form.goalValid,
                onClick = {
                    vm.saveProfile(form.heightToSave(), form.weightToSave(), form.strideToSave(), form.imperial, form.goalValue() ?: s.goal)
                    saved = true
                },
            ) { Text("Save") }
            if (saved) Text("Saved.", color = Teal, modifier = Modifier.padding(top = 4.dp))

            Section("Permissions") { PermissionsPanel(vm, oneAtATime = false) }

            Section("This phone") {
                Surface(shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.navigate(Screen.ABOUT) }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("About this phone", fontWeight = FontWeight.SemiBold)
                            Text("Counting with ${phone.path.label}", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }

            Section("Privacy") {
                Text(
                    "Everything stays on this phone. No account, no server. The app only reads steps; it never writes or edits them.",
                    color = Muted, style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

/** The phone check, in plain words. */
@Composable
fun AboutPhoneScreen(vm: StepViewModel) {
    val context = LocalContext.current
    val phone by vm.phone.collectAsState()
    val hcGranted by vm.hcGranted.collectAsState()
    val hcBg by vm.hcBackgroundGranted.collectAsState()

    BackHandler { vm.navigate(Screen.SETTINGS) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("About this phone") { vm.navigate(Screen.SETTINGS) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceVariant) {
                Text(phone.plainSummary(), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
            Spacer(Modifier.height(16.dp))

            val hcText = when (phone.healthConnect) {
                HcStatus.AVAILABLE -> "Present and up to date"
                HcStatus.UPDATE_REQUIRED -> "Needs an update"
                HcStatus.UNAVAILABLE -> "Not available"
            }
            val rows = listOf(
                "Android version" to "Android ${phone.androidRelease} (API ${phone.sdkInt})",
                "SDK extension level" to (phone.extensionLevel?.toString() ?: "Not reported") +
                    if (phone.hcPhoneStepsSupported) " (phone steps supported)" else " (phone steps need 20+ on Android 14+)",
                "Health Connect" to hcText,
                "Health Connect steps permission" to if (phone.path != CountingPath.HEALTH_CONNECT) "Not used" else if (hcGranted) "Allowed" else "Not allowed",
                "Background reads" to when {
                    !phone.backgroundReadsAvailable -> "Not available on this phone"
                    hcBg -> "Available and allowed"
                    else -> "Available, not allowed"
                },
                "Step counter sensor" to if (phone.hasStepSensor) "Yes" else "No",
                "Google Play services" to if (phone.playServicesOk) "New enough for the Recording API" else "Missing or too old",
                "Phone" to "${phone.manufacturer} ${phone.model}",
                "Battery optimisation" to if (phone.ignoringBatteryOptimisations) "Off for this app" else "On (background refresh may run late)",
                "Notifications" to if (phone.notificationsAllowed) "Allowed" else "Not allowed",
                "Physical activity" to if (phone.activityAllowed) "Allowed" else "Not allowed",
                "Counting path" to phone.path.label,
            )
            Surface(shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    rows.forEachIndexed { i, (k, v) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(k, modifier = Modifier.weight(1f), color = Muted, style = MaterialTheme.typography.bodyMedium)
                            Text(v, modifier = Modifier.weight(1.2f), style = MaterialTheme.typography.bodyMedium)
                        }
                        if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (phone.healthConnect == HcStatus.UPDATE_REQUIRED) {
                    Button(onClick = { openHealthConnectInStore(context) }) { Text("Update Health Connect") }
                }
                if (!phone.ignoringBatteryOptimisations) {
                    Text(
                        "With battery optimisation on, Android may run the background refresh late. Steps are still counted; saved totals just catch up later.",
                        color = Muted, style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { openBatterySettings(context) }) { Text("Battery settings") }
                }
                phone.makerBatteryTip?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                if (phone.path == CountingPath.OWN_SERVICE) {
                    Text(
                        "This phone has neither Health Connect phone steps nor a recent Google Play services, so the app counts with its own service. Android requires the small notification while it runs.",
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                }
                OutlinedButton(onClick = { vm.recheck() }) { Text("Check again") }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}
