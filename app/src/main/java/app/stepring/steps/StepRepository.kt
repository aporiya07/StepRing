package app.stepring.steps

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.stepring.check.CountingPath
import app.stepring.data.DailyTotal
import app.stepring.data.StepDao
import app.stepring.data.UserSettings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StepRepository(context: Context, private val dao: StepDao) {

    private val app = context.applicationContext
    val healthConnect by lazy { HealthConnectSource(app) }
    val recordingApi by lazy { RecordingApiSource(app) }
    val ownService by lazy { OwnServiceSource(dao) }
    private val prefs = app.getSharedPreferences("sync", Context.MODE_PRIVATE)

    fun source(path: CountingPath): StepSource? = when (path) {
        CountingPath.HEALTH_CONNECT -> healthConnect
        CountingPath.RECORDING_API -> recordingApi
        CountingPath.OWN_SERVICE -> ownService
        CountingPath.NONE -> null
    }

    /** Steps for one local day so far, straight from the source. */
    suspend fun readDay(path: CountingPath, date: LocalDate): Long? {
        val src = source(path) ?: return null
        val zone = ZoneId.systemDefault()
        val start = date.atStartOfDay(zone).toInstant()
        val end = minOf(date.plusDays(1).atStartOfDay(zone).toInstant(), Instant.now())
        if (!end.isAfter(start)) return 0L
        return src.steps(start, end)
    }

    /**
     * Reads a day from the source and saves it. A saved total never goes down:
     * once a source has aged data out (Recording API after 10 days) it may
     * answer 0, and that must not wipe a day we already copied.
     */
    suspend fun syncDay(path: CountingPath, date: LocalDate, settings: UserSettings): DailyTotal? {
        val steps = readDay(path, date) ?: return dao.daily(date.toString())
        return saveDay(path, date, steps, settings)
    }

    suspend fun saveDay(path: CountingPath, date: LocalDate, steps: Long, settings: UserSettings): DailyTotal {
        val existing = dao.daily(date.toString())
        if (existing != null && existing.steps >= steps) return existing
        val row = DailyTotal(
            date = date.toString(),
            steps = steps,
            distanceM = settings.distanceMetres(steps),
            caloriesKcal = settings.caloriesKcal(steps),
            source = path.name,
            updatedAt = System.currentTimeMillis(),
        )
        dao.upsertDaily(row)
        return row
    }

    /** Today and yesterday every run; the source's whole history once per path. */
    suspend fun syncRecent(path: CountingPath, settings: UserSettings) {
        val src = source(path) ?: return
        val today = LocalDate.now()
        val backfillKey = "backfilled_${path.name}"
        val days = if (prefs.getBoolean(backfillKey, false)) 2 else src.historyDays
        var anyRead = false
        for (i in 0 until days) {
            val d = today.minusDays(i.toLong())
            val steps = readDay(path, d) ?: continue
            anyRead = true
            saveDay(path, d, steps, settings)
        }
        if (anyRead) prefs.edit().putBoolean(backfillKey, true).apply()
    }

    suspend fun savedDay(date: LocalDate): DailyTotal? = dao.daily(date.toString())

    suspend fun earliestSavedDate(): LocalDate? = dao.earliestDate()?.let { LocalDate.parse(it) }

    suspend fun pruneReadings() {
        dao.deleteReadingsBefore(System.currentTimeMillis() - 3L * 24 * 60 * 60 * 1000)
    }

    /**
     * Live TYPE_STEP_COUNTER values while the screen is open. Emits the raw
     * "steps since reboot" counter; the caller turns it into a delta.
     */
    fun liveCounter(): Flow<Long> = callbackFlow {
        val sm = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        if (sensor == null) {
            close()
            return@callbackFlow
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                trySend(event.values[0].toLong())
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sm.unregisterListener(listener) }
    }
}
