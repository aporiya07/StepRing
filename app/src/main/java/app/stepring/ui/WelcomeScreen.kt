package app.stepring.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.stepring.check.CountingPath

private enum class Page { WELCOME, PHONE, ABOUT_YOU, GOAL, PERMISSIONS }

/** Runs once, takes under a minute. Steps are never one of the answers. */
@Composable
fun WelcomeScreen(vm: StepViewModel) {
    val context = LocalContext.current
    val phone by vm.phone.collectAsState()
    val settings by vm.settings.collectAsState()
    val s = settings ?: return

    val form = remember { ProfileFormState(s, phone.regionImperial) }

    // The phone page only appears when something needs the user's action.
    val pages = buildList {
        add(Page.WELCOME)
        if (phone.actionNeeded != null || phone.path == CountingPath.NONE || phone.path == CountingPath.OWN_SERVICE) add(Page.PHONE)
        add(Page.ABOUT_YOU); add(Page.GOAL); add(Page.PERMISSIONS)
    }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = pages[index.coerceIn(pages.indices)]

    BackHandler(enabled = index > 0) { index-- }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 24.dp)) {
        Spacer(Modifier.height(12.dp))
        LinearProgressIndicator(
            progress = { (index + 1f) / pages.size },
            modifier = Modifier.fillMaxWidth(),
        )
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (page) {
                Page.WELCOME -> {
                    Spacer(Modifier.height(24.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        StepsRing(steps = 5_600, goal = 8_000, modifier = Modifier.size(200.dp), strokeWidth = 16.dp)
                    }
                    Text("Step Ring", fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Text("Counts your steps from your phone's movement, all day.", style = MaterialTheme.typography.titleMedium)
                    Text("Nothing to type in. Only steps your phone feels are counted.", color = Muted)
                }

                Page.PHONE -> {
                    Title("Your phone")
                    Text(phone.plainSummary(), style = MaterialTheme.typography.bodyLarge)
                    phone.actionNeeded?.let {
                        Text(it, color = Warn)
                        Button(onClick = { openHealthConnectInStore(context) }) { Text("Update Health Connect") }
                        TextButton(onClick = { vm.recheck() }) { Text("I've updated it, check again") }
                    }
                }

                Page.ABOUT_YOU -> {
                    Title("About you")
                    Text("These turn your steps into distance and calories. All optional, all changeable later.", color = Muted)
                    AboutYouFields(form)
                }

                Page.GOAL -> {
                    Title("Daily goal")
                    GoalFields(form)
                }

                Page.PERMISSIONS -> {
                    Title("Permissions")
                    Text("Each one is asked once. Your answers stay on this phone.", color = Muted)
                    PermissionsPanel(vm, oneAtATime = true)
                }
            }
        }

        val blockedByPhone = page == Page.PHONE && phone.path == CountingPath.NONE
        val canContinue = when (page) {
            Page.ABOUT_YOU -> form.profileValid
            Page.GOAL -> form.goalValid
            else -> !blockedByPhone
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (index > 0) OutlinedButton(onClick = { index-- }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            if (page == Page.ABOUT_YOU) {
                TextButton(onClick = {
                    form.heightCm = ""; form.heightFt = ""; form.heightIn = ""; form.weight = ""; form.stride = ""
                    index++
                }) { Text("Skip") }
            }
            Button(
                enabled = canContinue,
                onClick = {
                    when (page) {
                        Page.GOAL, Page.ABOUT_YOU -> {
                            vm.saveProfile(form.heightToSave(), form.weightToSave(), form.strideToSave(), form.imperial, form.goalValue() ?: s.goal)
                            index++
                        }
                        Page.PERMISSIONS -> {
                            vm.saveProfile(form.heightToSave(), form.weightToSave(), form.strideToSave(), form.imperial, form.goalValue() ?: s.goal)
                            vm.finishWelcome()
                        }
                        else -> index++
                    }
                },
            ) {
                Text(
                    when (page) {
                        Page.WELCOME -> "Start"
                        Page.PERMISSIONS -> "Done"
                        else -> "Next"
                    }
                )
            }
        }
        if (blockedByPhone) {
            Text(
                "This phone has no step sensor, so it can't count steps. The app doesn't offer typing steps in instead.",
                style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.padding(bottom = 12.dp),
            )
        }
    }
}

@Composable
fun Title(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
}
