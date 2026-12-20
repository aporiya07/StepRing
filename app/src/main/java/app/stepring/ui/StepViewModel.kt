package app.stepring.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.stepring.StepRingApp
import app.stepring.check.CountingPath
import app.stepring.check.PhoneCheck
import app.stepring.check.PhoneInfo
import app.stepring.data.UserSettings
import app.stepring.steps.StepCounterService
import app.stepring.widget.StepWidgets
import app.stepring.work.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

enum class Screen { WELCOME, MAIN, SETTINGS, ABOUT }

data class DayView(
    val date: LocalDate,
    val steps: Long?,          // null: nothing recorded for that day
    val isToday: Boolean,
    val canGoBack: Boolean,
    val canGoForward: Boolean,
)

class StepViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as StepRingApp
    private val repo = app.repository

    val settings: StateFlow<UserSettings?> =
        app.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _phone = MutableStateFlow(PhoneCheck.run(application))
    val phone: StateFlow<PhoneInfo> = _phone.asStateFlow()

    private val _screen = MutableStateFlow<Screen?>(null)
    val screen: StateFlow<Screen?> = _screen.asStateFlow()

    private val _hcGranted = MutableStateFlow(false)
    val hcGranted: StateFlow<Boolean> = _hcGranted.asStateFlow()

    private val _hcBackgroundGranted = MutableStateFlow(false)
    val hcBackgroundGranted: StateFlow<Boolean> = _hcBackgroundGranted.asStateFlow()

    private val _day = MutableStateFlow(DayView(LocalDate.now(), 0, true, true, false))
    val day: StateFlow<DayView> = _day.asStateFlow()

    // Live counting state: source total at the last re-baseline plus sensor movement since.
    private var liveDate: LocalDate = LocalDate.now()
    private var baseSteps = 0L
    private var baseCounter: Long? = null
    private var latestCounter: Long? = null
    private var shownToday = 0L
    private var liveJob: Job? = null
    private var lastWidgetUpdate = 0L

    init {
        viewModelScope.launch {
            val s = app.settings.current()
            _screen.value = if (s.welcomeDone) Screen.MAIN else Screen.WELCOME
            refreshPermissions()
            if (s.welcomeDone) startCounting()
            refreshDayBounds()
        }
    }

    fun navigate(to: Screen) { _screen.value = to }

    /** Re-run the phone check (every launch and on return to the app). */
    fun recheck() {
        viewModelScope.launch {
            val info = withContext(Dispatchers.Default) { PhoneCheck.run(app) }
            val oldPath = _phone.value.path
            _phone.value = info
            refreshPermissions()
            if (settings.value?.welcomeDone == true && info.path != oldPath) startCounting()
        }
    }

    suspend fun refreshPermissions() {
        if (_phone.value.path == CountingPath.HEALTH_CONNECT) {
            _hcGranted.value = repo.healthConnect.hasReadPermission()
            _hcBackgroundGranted.value = repo.healthConnect.hasBackgroundPermission()
        } else {
            _hcGranted.value = false
            _hcBackgroundGranted.value = false
        }
    }

    fun onPermissionsChanged() {
        _phone.update { PhoneCheck.run(app) }
        viewModelScope.launch {
            refreshPermissions()
            if (settings.value?.welcomeDone == true) startCounting()
        }
    }

    fun markAsked(activity: Boolean = false, healthConnect: Boolean = false, notifications: Boolean = false) {
        viewModelScope.launch { app.settings.markAsked(activity, healthConnect, notifications) }
    }

    fun saveProfile(heightCm: Float?, weightKg: Float?, strideCm: Float?, imperial: Boolean, goal: Int) {
        viewModelScope.launch {
            app.settings.saveProfile(heightCm, weightKg, strideCm, imperial, goal)
            // Goal, units and weight change what the widget shows.
            StepWidgets.updateAll(app)
        }
    }

    fun finishWelcome() {
        viewModelScope.launch {
            app.settings.setWelcomeDone()
            _screen.value = Screen.MAIN
            startCounting()
        }
    }

    /** Sets up the chosen counting path and kicks off a sync. */
    private suspend fun startCounting() {
        val path = _phone.value.path
        app.settings.setLastPath(path.name)
        when (path) {
            CountingPath.RECORDING_API -> {
                StepCounterService.stop(app)
                repo.recordingApi.subscribe()
            }
            CountingPath.OWN_SERVICE -> {
                if (_phone.value.activityAllowed) StepCounterService.start(app)
            }
            else -> StepCounterService.stop(app)
        }
        SyncWorker.runOnce(app)
        restartLive()
    }

    // ---- Live view -------------------------------------------------------

    fun onScreenVisible() {
        recheck()
        restartLive()
    }

    fun onScreenHidden() {
        liveJob?.cancel()
        liveJob = null
    }

    private fun restartLive() {
        liveJob?.cancel()
        baseCounter = null
        latestCounter = null
        liveJob = viewModelScope.launch {
            launch {
                repo.liveCounter().collect { value ->
                    latestCounter = value
                    if (baseCounter == null) baseCounter = value
                    publishToday()
                }
            }
            while (isActive) {
                refreshFromSource()
                delay(60_000)
            }
        }
    }

    /** Re-read the source total once a minute and re-anchor the live sensor delta to it. */
    private suspend fun refreshFromSource() {
        val today = LocalDate.now()
        if (today != liveDate) {
            // Crossed midnight while open: start the new day from zero.
            liveDate = today
            shownToday = 0
            baseSteps = 0
            baseCounter = latestCounter
            if (_day.value.isToday || _day.value.date == today.minusDays(1)) showDay(today)
        }
        val s = settings.value ?: app.settings.current()
        val path = _phone.value.path
        val fromSource = repo.readDay(path, today)
        if (fromSource != null) {
            baseSteps = fromSource
            baseCounter = latestCounter
            repo.saveDay(path, today, maxOf(fromSource, shownToday), s)
            refreshWidgetsThrottled()
        } else if (baseSteps == 0L) {
            baseSteps = repo.savedDay(today)?.steps ?: 0L
        }
        publishToday()
    }

    /** The widget shows the saved total; redraw it at most about once a minute while the app is open. */
    private suspend fun refreshWidgetsThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastWidgetUpdate < 55_000) return
        lastWidgetUpdate = now
        StepWidgets.updateAll(app)
    }

    private fun publishToday() {
        val live = run {
            val b = baseCounter
            val l = latestCounter
            if (b != null && l != null && l >= b) l - b else 0L
        }
        // Never let the number on screen go backwards between re-anchors.
        shownToday = maxOf(shownToday, baseSteps + live)
        if (_day.value.isToday) _day.update { it.copy(steps = shownToday) }
    }

    // ---- Day switcher (read-only history) ---------------------------------

    fun previousDay() = showDay(_day.value.date.minusDays(1))
    fun nextDay() = showDay(_day.value.date.plusDays(1))

    private fun showDay(date: LocalDate) {
        val today = LocalDate.now()
        if (date.isAfter(today)) return
        viewModelScope.launch {
            val path = _phone.value.path
            val historyDays = repo.source(path)?.historyDays ?: 0
            val earliest = listOfNotNull(
                repo.earliestSavedDate(),
                today.minusDays((historyDays - 1).coerceAtLeast(0).toLong()),
            ).minOrNull() ?: today
            if (date.isBefore(earliest)) return@launch
            val isToday = date == today
            val steps = if (isToday) shownToday else {
                val s = settings.value ?: app.settings.current()
                repo.syncDay(path, date, s)?.steps
            }
            _day.value = DayView(
                date = date,
                steps = steps,
                isToday = isToday,
                canGoBack = date.isAfter(earliest),
                canGoForward = !isToday,
            )
        }
    }

    fun refreshDayBounds() = showDay(_day.value.date)
}
