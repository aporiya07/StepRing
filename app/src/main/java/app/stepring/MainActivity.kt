package app.stepring

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import app.stepring.ui.AboutPhoneScreen
import app.stepring.ui.MainScreen
import app.stepring.ui.Screen
import app.stepring.ui.SettingsScreen
import app.stepring.ui.StepRingTheme
import app.stepring.ui.StepViewModel
import app.stepring.ui.WelcomeScreen

class MainActivity : ComponentActivity() {

    private val vm: StepViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Live sensor only while the app is on screen; re-check the phone on every return.
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) = vm.onScreenVisible()
            override fun onStop(owner: LifecycleOwner) = vm.onScreenHidden()
        })

        setContent {
            StepRingTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val screen by vm.screen.collectAsState()
                    when (screen) {
                        Screen.WELCOME -> WelcomeScreen(vm)
                        Screen.MAIN -> MainScreen(vm)
                        Screen.SETTINGS -> SettingsScreen(vm)
                        Screen.ABOUT -> AboutPhoneScreen(vm)
                        null -> Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}
