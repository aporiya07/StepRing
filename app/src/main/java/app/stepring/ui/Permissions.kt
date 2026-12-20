package app.stepring.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import app.stepring.check.CountingPath
import app.stepring.check.PhoneCheck
import app.stepring.steps.HealthConnectSource

private data class PermRow(
    val title: String,
    val why: String,
    val granted: Boolean,
    val asked: Boolean,
    val refusedEffect: String,
    val optional: Boolean,
    val request: () -> Unit,
    val openSettings: () -> Unit,
)

/**
 * The permissions the current counting path needs, each with one line on why.
 * In the welcome form they are asked one at a time ([oneAtATime]); refused
 * ones get an explanation and a settings button instead of being asked again.
 */
@Composable
fun PermissionsPanel(vm: StepViewModel, oneAtATime: Boolean) {
    val context = LocalContext.current
    val phone by vm.phone.collectAsState()
    val settings by vm.settings.collectAsState()
    val hcGranted by vm.hcGranted.collectAsState()

    val activityLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.markAsked(activity = true)
        vm.onPermissionsChanged()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.markAsked(notifications = true)
        vm.onPermissionsChanged()
    }
    val hcLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        vm.markAsked(healthConnect = true)
        vm.onPermissionsChanged()
    }
    val s = settings ?: return

    val rows = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(
            PermRow(
                title = "Physical activity",
                why = "To read your phone's step sensor.",
                granted = phone.activityAllowed,
                asked = s.askedActivity,
                refusedEffect = "Without it the ring can't move while you walk.",
                optional = false,
                request = { activityLauncher.launch(Manifest.permission.ACTIVITY_RECOGNITION) },
                openSettings = { openAppSettings(context) },
            )
        )
        if (phone.path == CountingPath.HEALTH_CONNECT) add(
            PermRow(
                title = "Health Connect steps",
                why = "To read the steps your phone records all day. Allowing it also switches that counting on.",
                granted = hcGranted,
                asked = s.askedHealthConnect,
                refusedEffect = "Without it, steps taken while the app is closed won't be counted.",
                optional = false,
                request = {
                    val perms = buildSet {
                        add(HealthConnectSource.READ_STEPS)
                        if (phone.backgroundReadsAvailable) add(HealthConnectSource.READ_IN_BACKGROUND)
                    }
                    hcLauncher.launch(perms)
                },
                openSettings = { openHealthConnectSettings(context) },
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(
            PermRow(
                title = "Notifications",
                why = if (phone.path == CountingPath.OWN_SERVICE)
                    "To show the small 'counting your steps' notice, and later the goal alert."
                else "For the goal alert. Optional.",
                granted = phone.notificationsAllowed,
                asked = s.askedNotifications,
                refusedEffect = "No goal alert.",
                optional = true,
                request = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                openSettings = { openAppSettings(context) },
            )
        )
    }

    val nextIndex = rows.indexOfFirst { !it.granted && !it.asked }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (rows.isEmpty()) {
            Text("Nothing to allow on this phone.")
        }
        rows.forEachIndexed { i, row ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.large, tonalElevation = 1.dp) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(row.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (row.granted) Text("Allowed", color = Teal, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(row.why, style = MaterialTheme.typography.bodyMedium, color = Muted)
                    when {
                        row.granted -> Unit
                        !row.asked -> {
                            val enabled = !oneAtATime || i == nextIndex
                            Button(onClick = row.request, enabled = enabled) { Text("Allow") }
                        }
                        else -> {
                            Text(
                                "Not allowed. ${row.refusedEffect}" + if (row.optional) " You can turn it on any time." else "",
                                color = Warn, style = MaterialTheme.typography.bodySmall,
                            )
                            Row {
                                OutlinedButton(onClick = row.openSettings) { Text("Open settings") }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(onClick = row.request) { Text("Ask again") }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

fun openHealthConnectSettings(context: Context) {
    val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
        "android.health.connect.action.HEALTH_HOME_SETTINGS"
    else "androidx.health.ACTION_HEALTH_CONNECT_SETTINGS"
    try {
        context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        openAppSettings(context)
    }
}

fun openHealthConnectInStore(context: Context) {
    val uri = "market://details?id=${PhoneCheck.HC_PROVIDER}&url=healthconnect%3A%2F%2Fonboarding"
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                setPackage("com.android.vending")
                putExtra("overlay", true)
                putExtra("callerId", context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (e: ActivityNotFoundException) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=${PhoneCheck.HC_PROVIDER}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

fun openBatterySettings(context: Context) {
    try {
        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        openAppSettings(context)
    }
}
